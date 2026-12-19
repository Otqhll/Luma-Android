package org.telegram.lumaassistant;

import android.app.ActivityManager;
import android.content.Context;
import android.content.ContextWrapper;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.Process;

import com.google.common.util.concurrent.ListenableFuture;
import com.google.mediapipe.tasks.genai.llminference.GraphOptions;
import com.google.mediapipe.tasks.genai.llminference.LlmInference;
import com.google.mediapipe.tasks.genai.llminference.LlmInferenceSession;

import java.io.File;
import java.io.IOException;
import java.util.Objects;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;

/** Runs one explicitly requested, stateless text prompt against the one verified local model. */
public final class LocalTextEngine implements AutoCloseable {
    public static final int MAX_PROMPT_CHARS = ModelSpec.MAX_PROMPT_CHARS;

    private static final AtomicReference<Task> ACTIVE = new AtomicReference<>();
    // No persistent idle thread. ACTIVE protects JNI and bounds this queue to a single
    // handoff submitted after the previous run has released the model and engine.
    private static final ThreadPoolExecutor WORKER = new ThreadPoolExecutor(
            0, 1, 15, TimeUnit.SECONDS, new ArrayBlockingQueue<>(1), runnable -> {
                Thread thread = new Thread(runnable, "Luma local inference");
                thread.setDaemon(true);
                return thread;
            });

    public enum Reason {
        ANDROID_VERSION,
        APP_ABI,
        TOTAL_MEMORY,
        MEMORY_INFO,
        AVAILABLE_MEMORY,
        MODEL_ACCESS,
        RUNTIME_LINK,
        NATIVE_ENGINE,
        NATIVE_SESSION,
        TOKENIZER,
        PREDICTION,
        EMPTY_RESULT,
        RUNTIME_CLEANUP,
        MISSING_MODEL,
        INVALID_PROMPT,
        BUSY,
        TIMEOUT
    }

    /** Results arrive on the Android main looper. No callbacks after cancellation or close. */
    public interface Listener {
        void onResult(String text);
        void onError(Reason reason);
    }

    public static final class Task {
        private final AtomicBoolean cancelled = new AtomicBoolean();
        private final AtomicReference<Listener> listener;
        private final AtomicReference<CountDownLatch> cancelWake = new AtomicReference<>();
        private final AtomicReference<Runnable> watchdog = new AtomicReference<>();
        private final Handler main;
        // Worker-only. Never includes a model path, prompt, native error text or device identifiers.
        private Reason failureStage = Reason.MEMORY_INFO;

        private Task(Handler main, Listener listener) {
            this.main = main;
            this.listener = new AtomicReference<>(listener);
        }

        public void cancel() {
            cancelled.set(true);
            listener.set(null);
            removeWatchdog();
            CountDownLatch wake = cancelWake.get();
            if (wake != null) wake.countDown();
        }

        private void removeWatchdog() {
            Runnable posted = watchdog.getAndSet(null);
            if (posted != null) main.removeCallbacks(posted);
        }

        private boolean cancelled() {
            return cancelled.get();
        }

        private void deliver(String text, Reason error) {
            Listener result = listener.getAndSet(null);
            if (result == null || cancelled()) return;
            if (error == null) result.onResult(text);
            else result.onError(error);
        }
    }

    private final Context appContext;
    private final ModelStore store;
    private final Handler main = new Handler(Looper.getMainLooper());
    private boolean closed;
    private Task ownTask;

    public LocalTextEngine(Context context) {
        appContext = Objects.requireNonNull(context.getApplicationContext());
        store = new ModelStore(appContext.getNoBackupFilesDir());
    }

    /** Stable diagnostics: no device identifiers, model path, prompt, or exception text. */
    public static Reason deviceIssue(Context context, ModelSpec spec) {
        return deviceIssue(context, spec, false);
    }

    private static Reason deviceIssue(Context context, ModelSpec spec, boolean starting) {
        int sdk = Build.VERSION.SDK_INT;
        if (sdk < Build.VERSION_CODES.P) return Reason.ANDROID_VERSION;
        boolean arm64 = false;
        for (String abi : Build.SUPPORTED_64_BIT_ABIS) {
            if ("arm64-v8a".equals(abi)) {
                arm64 = true;
                break;
            }
        }
        boolean app64 = Process.is64Bit();
        if (!app64 || !arm64) return Reason.APP_ABI;
        ActivityManager.MemoryInfo info = memory(context);
        return memoryIssue(info != null, info == null ? 0 : info.totalMem,
                info != null && info.lowMemory, info == null ? 0 : info.availMem, starting, spec);
    }

    private static Reason memoryIssue(boolean hasInfo, long total, boolean low, long available, boolean starting,
                                      ModelSpec spec) {
        return switch (LocalDeviceCheck.memory(hasInfo, total, low, available, starting, spec)) {
            case UNKNOWN -> Reason.MEMORY_INFO;
            case TOTAL -> Reason.TOTAL_MEMORY;
            case AVAILABLE -> Reason.AVAILABLE_MEMORY;
            case READY -> null;
        };
    }

    private static ActivityManager.MemoryInfo memory(Context context) {
        ActivityManager manager = context.getSystemService(ActivityManager.class);
        if (manager == null) return null;
        ActivityManager.MemoryInfo info = new ActivityManager.MemoryInfo();
        manager.getMemoryInfo(info);
        return info;
    }

    /** Call on main. The immutable catalog selection identifies the expected installed model. */
    public synchronized Task generate(ModelSpec spec, String prompt, Listener listener) {
        Task task = new Task(main, Objects.requireNonNull(listener));
        if (closed) {
            task.cancel();
            return task;
        }
        if (!validPrompt(prompt) || spec != null && prompt.length() > spec.promptChars) {
            post(task, null, Reason.INVALID_PROMPT);
            return task;
        }
        if (spec == null || store.installedCandidate() != spec) {
            post(task, null, Reason.MISSING_MODEL);
            return task;
        }
        if (!ACTIVE.compareAndSet(null, task)) {
            post(task, null, Reason.BUSY);
            return task;
        }
        ownTask = task;
        Runnable watchdog = () -> timeOut(task);
        task.watchdog.set(watchdog);
        main.postDelayed(watchdog, TimeUnit.SECONDS.toMillis(spec.watchdogSeconds));
        WORKER.execute(() -> run(task, spec, prompt));
        return task;
    }

    static boolean validPrompt(String prompt) {
        if (prompt == null || prompt.length() > MAX_PROMPT_CHARS) return false;
        boolean nonBlank = false;
        for (int i = 0; i < prompt.length(); ) {
            int cp = prompt.codePointAt(i);
            if (cp == 0 || Character.getType(cp) == Character.SURROGATE) return false;
            if (!Character.isWhitespace(cp) && !Character.isSpaceChar(cp)) nonBlank = true;
            i += Character.charCount(cp);
        }
        return nonBlank;
    }

    private void run(Task task, ModelSpec spec, String prompt) {
        Result result;
        try {
            result = infer(task, spec, prompt);
        } catch (ModelStore.Failure error) {
            result = new Result(null, switch (error.problem) {
                case BUSY -> Reason.BUSY;
                case INTEGRITY -> Reason.MISSING_MODEL;
                default -> Reason.MODEL_ACCESS;
            });
        } catch (IOException error) {
            result = new Result(null, Reason.MODEL_ACCESS);
        } catch (LinkageError error) {
            result = new Result(null, Reason.RUNTIME_LINK);
        } catch (OutOfMemoryError error) {
            result = new Result(null, Reason.AVAILABLE_MEMORY);
        } catch (RuntimeException error) {
            result = new Result(null, task.failureStage);
        } finally {
            ACTIVE.compareAndSet(task, null);
        }
        if (result != null && !task.cancelled()) post(task, result.text, result.error);
    }

    private record Result(String text, Reason error) {}

    private Result infer(Task task, ModelSpec spec, String prompt) throws IOException {
        if (task.cancelled()) return null;
        Reason device = deviceIssue(appContext, spec, true);
        if (device != null) return new Result(null, device);
        // ModelStore checks byte length + publisher SHA-256, then holds a read lease until JNI closes.
        task.failureStage = Reason.MODEL_ACCESS;
        try (ModelStore.ModelUse use = store.openVerifiedModel(spec, task::cancelled)) {
            if (task.cancelled()) return null;
            task.failureStage = Reason.NATIVE_ENGINE;
            LlmInference.LlmInferenceOptions options = LlmInference.LlmInferenceOptions.builder()
                    .setModelPath(use.file().getAbsolutePath())
                    .setPreferredBackend(LlmInference.Backend.CPU)
                    .setMaxTokens(spec.contextTokens)
                    .build();
            try (LlmInference inference = LlmInference.createFromOptions(runtimeContext(spec), options)) {
                if (task.cancelled()) return null;
                task.failureStage = Reason.NATIVE_SESSION;
                LlmInferenceSession.LlmInferenceSessionOptions sessionOptions =
                        LlmInferenceSession.LlmInferenceSessionOptions.builder()
                                .setGraphOptions(GraphOptions.builder().build())
                                .setTopK(20)
                                .setTopP(0.9f)
                                .setTemperature(0.6f)
                                .build();
                try (LlmInferenceSession session = LlmInferenceSession.createFromOptions(inference, sessionOptions)) {
                    task.failureStage = Reason.TOKENIZER;
                    int promptTokens = session.sizeInTokens(prompt);
                    if (promptTokens < 0) return new Result(null, Reason.TOKENIZER);
                    if (promptTokens > spec.promptTokens) return new Result(null, Reason.INVALID_PROMPT);
                    if (task.cancelled()) return null;
                    task.failureStage = Reason.PREDICTION;
                    session.addQueryChunk(prompt);
                    if (task.cancelled()) return null;
                    String text = await(session, task);
                    task.failureStage = Reason.RUNTIME_CLEANUP;
                    if (!validOutput(text)) return new Result(null, Reason.EMPTY_RESULT);
                    return new Result(text.trim(), null);
                }
            }
        }
    }

    private Context runtimeContext(ModelSpec spec) {
        if (spec == ModelSpec.LITE) return appContext;
        // The legacy model slot is reused. Do not mix path-derived MediaPipe cache entries across profiles.
        File cache = new File(new File(appContext.getCacheDir(), "luma-assistant"), spec.cacheKey);
        if (!cache.isDirectory() && !cache.mkdirs() && !cache.isDirectory()) throw new IllegalStateException();
        return new ContextWrapper(appContext) {
            @Override public File getCacheDir() {
                return cache;
            }
        };
    }

    // Wake on completion or cancellation, then wait for the SDK's own completion signal.
    // Never cancel its Future: doing so could unlock our model lease before JNI finishes.
    private static String await(LlmInferenceSession session, Task task) {
        ListenableFuture<String> future = session.generateResponseAsync();
        CountDownLatch wake = new CountDownLatch(1);
        task.cancelWake.set(wake);
        if (task.cancelled()) wake.countDown();
        future.addListener(wake::countDown, Runnable::run);
        boolean interrupted = false;
        boolean cancellationRequested = false;
        try {
            try {
                wake.await();
            } catch (InterruptedException error) {
                interrupted = true;
                task.cancel();
            }
            while (true) {
                if (task.cancelled() && !cancellationRequested) {
                    cancellationRequested = true;
                    if (!future.isDone()) {
                        try {
                            session.cancelGenerateResponseAsync();
                        } catch (RuntimeException ignored) {
                            // If native cancellation is unavailable, still wait for safe cleanup.
                        }
                    }
                }
                try {
                    return future.get();
                } catch (InterruptedException error) {
                    interrupted = true;
                    task.cancel();
                } catch (ExecutionException error) {
                    if (error.getCause() instanceof LinkageError) throw new LinkageError();
                    if (error.getCause() instanceof OutOfMemoryError) throw new OutOfMemoryError();
                    throw new IllegalStateException();
                }
            }
        } finally {
            task.cancelWake.compareAndSet(wake, null);
            if (interrupted) Thread.currentThread().interrupt();
        }
    }

    private static boolean validOutput(String output) {
        return output != null && !output.trim().isEmpty();
    }

    private void timeOut(Task task) {
        task.removeWatchdog();
        synchronized (this) {
            if (closed || ownTask != task || task.cancelled()) return;
            ownTask = null;
        }
        try {
            task.deliver(null, Reason.TIMEOUT);
        } finally {
            // Keep the worker's lease until JNI actually unwinds; never run two native engines in parallel.
            task.cancel();
        }
    }

    private void post(Task task, String text, Reason error) {
        task.removeWatchdog();
        main.post(() -> {
            synchronized (LocalTextEngine.this) {
                if (ownTask == task) ownTask = null;
                if (closed) {
                    task.cancel();
                    return;
                }
            }
            task.deliver(text, error);
        });
    }

    /** Close on main; canceled native work still holds its model lease until it finishes. */
    @Override
    public synchronized void close() {
        closed = true;
        if (ownTask != null) {
            ownTask.cancel();
            ownTask = null;
        }
    }
}
