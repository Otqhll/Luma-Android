package org.telegram.lumaassistant;

import android.app.ActivityManager;
import android.content.Context;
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
    public static final int MAX_PROMPT_CHARS = 2048;
    private static final int MAX_PROMPT_TOKENS = 960;
    private static final int MAX_CONTEXT_TOKENS = 1280;
    private static final long GENERATION_TIMEOUT_MS = 90_000L;
    private static final long MIN_TOTAL_BYTES = 5L * 1024 * 1024 * 1024;
    private static final long MIN_AVAILABLE_BYTES = 1800L * 1024 * 1024;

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
        UNSUPPORTED_DEVICE,
        MISSING_MODEL,
        INVALID_PROMPT,
        BUSY,
        TIMEOUT,
        INFERENCE_FAILED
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

    /** Static device compatibility; does not reject a temporary lack of free RAM. */
    public static boolean isSupportedDevice(Context context) {
        return supportsRuntime() && hasSupportedMemory(memory(context));
    }

    private static boolean supportsRuntime() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P || !Process.is64Bit()) return false;
        boolean arm64 = false;
        for (String abi : Build.SUPPORTED_64_BIT_ABIS) {
            if ("arm64-v8a".equals(abi)) {
                arm64 = true;
                break;
            }
        }
        return arm64;
    }

    private static boolean hasSupportedMemory(ActivityManager.MemoryInfo info) {
        return info != null && info.totalMem >= MIN_TOTAL_BYTES;
    }

    private static ActivityManager.MemoryInfo memory(Context context) {
        ActivityManager manager = context.getSystemService(ActivityManager.class);
        if (manager == null) return null;
        ActivityManager.MemoryInfo info = new ActivityManager.MemoryInfo();
        manager.getMemoryInfo(info);
        return info;
    }

    /** Call on main. The file argument identifies the installed model; no arbitrary paths get loaded. */
    public synchronized Task generate(File model, String prompt, Listener listener) {
        Task task = new Task(main, Objects.requireNonNull(listener));
        if (closed) {
            task.cancel();
            return task;
        }
        if (!validPrompt(prompt)) {
            post(task, null, Reason.INVALID_PROMPT);
            return task;
        }
        if (!store.modelFile().equals(model)) {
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
        main.postDelayed(watchdog, GENERATION_TIMEOUT_MS);
        WORKER.execute(() -> run(task, prompt));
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

    private void run(Task task, String prompt) {
        Result result;
        try {
            result = infer(task, prompt);
        } catch (ModelStore.Failure error) {
            result = new Result(null, error.problem == ModelStore.Problem.BUSY ? Reason.BUSY : Reason.MISSING_MODEL);
        } catch (IOException error) {
            result = new Result(null, Reason.MISSING_MODEL);
        } catch (RuntimeException | LinkageError | OutOfMemoryError error) {
            // No diagnostic contains the prompt, output or model path.
            result = new Result(null, Reason.INFERENCE_FAILED);
        } finally {
            ACTIVE.compareAndSet(task, null);
        }
        if (!task.cancelled()) post(task, result.text, result.error);
    }

    private record Result(String text, Reason error) {}

    private Result infer(Task task, String prompt) throws IOException {
        if (task.cancelled()) return new Result(null, Reason.INFERENCE_FAILED);
        if (!supportsRuntime()) return new Result(null, Reason.UNSUPPORTED_DEVICE);
        ActivityManager.MemoryInfo info = memory(appContext);
        if (!hasSupportedMemory(info) || info.lowMemory || info.availMem < MIN_AVAILABLE_BYTES) {
            return new Result(null, Reason.UNSUPPORTED_DEVICE);
        }
        // ModelStore checks byte length + publisher SHA-256, then holds a read lease until JNI closes.
        try (ModelStore.ModelUse use = store.openVerifiedModel(task::cancelled)) {
            if (task.cancelled()) return new Result(null, Reason.INFERENCE_FAILED);
            LlmInference.LlmInferenceOptions options = LlmInference.LlmInferenceOptions.builder()
                    .setModelPath(use.file().getAbsolutePath())
                    .setPreferredBackend(LlmInference.Backend.CPU)
                    .setMaxTokens(MAX_CONTEXT_TOKENS)
                    .build();
            try (LlmInference inference = LlmInference.createFromOptions(appContext, options)) {
                if (task.cancelled()) return new Result(null, Reason.INFERENCE_FAILED);
                LlmInferenceSession.LlmInferenceSessionOptions sessionOptions =
                        LlmInferenceSession.LlmInferenceSessionOptions.builder()
                                .setGraphOptions(GraphOptions.builder().build())
                                .setTopK(20)
                                .setTopP(0.9f)
                                .setTemperature(0.6f)
                                .build();
                try (LlmInferenceSession session = LlmInferenceSession.createFromOptions(inference, sessionOptions)) {
                    if (session.sizeInTokens(prompt) > MAX_PROMPT_TOKENS) return new Result(null, Reason.INVALID_PROMPT);
                    if (task.cancelled()) return new Result(null, Reason.INFERENCE_FAILED);
                    session.addQueryChunk(prompt);
                    if (task.cancelled()) return new Result(null, Reason.INFERENCE_FAILED);
                    String text = await(session, task);
                    if (!validOutput(text)) return new Result(null, Reason.INFERENCE_FAILED);
                    return new Result(text.trim(), null);
                }
            }
        }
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
                    return null;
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
