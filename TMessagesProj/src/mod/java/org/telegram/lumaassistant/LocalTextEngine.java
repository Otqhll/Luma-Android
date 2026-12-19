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
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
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
    private static final ExecutorService WORKER = Executors.newSingleThreadExecutor(runnable -> {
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
        private Runnable watchdog;

        private Task(Listener listener) {
            this.listener = new AtomicReference<>(listener);
        }

        public void cancel() {
            cancelled.set(true);
            listener.set(null);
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
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P || !Process.is64Bit()) return false;
        boolean arm64 = false;
        for (String abi : Build.SUPPORTED_64_BIT_ABIS) {
            if ("arm64-v8a".equals(abi)) {
                arm64 = true;
                break;
            }
        }
        if (!arm64) return false;
        ActivityManager.MemoryInfo memory = memory(context);
        return memory != null && memory.totalMem >= MIN_TOTAL_BYTES;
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
        Task task = new Task(Objects.requireNonNull(listener));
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
        task.watchdog = () -> timeOut(task);
        main.postDelayed(task.watchdog, GENERATION_TIMEOUT_MS);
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
        ActivityManager.MemoryInfo info = memory(appContext);
        if (!isSupportedDevice(appContext) || info == null || info.lowMemory || info.availMem < MIN_AVAILABLE_BYTES) {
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

    // Poll native completion rather than cancelling the Future: the runtime must release its
    // own graph lock before its session, model and verified read lease can be safely closed.
    private static String await(LlmInferenceSession session, Task task) {
        ListenableFuture<String> future = session.generateResponseAsync();
        boolean cancellationRequested = false;
        boolean interrupted = false;
        try {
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
                    return future.get(120, TimeUnit.MILLISECONDS);
                } catch (TimeoutException ignored) {
                    // Check whether the UI requested cancellation before waiting again.
                } catch (InterruptedException error) {
                    interrupted = true;
                    task.cancel();
                } catch (ExecutionException error) {
                    return null;
                }
            }
        } finally {
            if (interrupted) Thread.currentThread().interrupt();
        }
    }

    private static boolean validOutput(String output) {
        return output != null && !output.trim().isEmpty();
    }

    private void timeOut(Task task) {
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

    private void removeWatchdog(Task task) {
        if (task.watchdog != null) {
            main.removeCallbacks(task.watchdog);
            task.watchdog = null;
        }
    }

    private void post(Task task, String text, Reason error) {
        main.post(() -> {
            removeWatchdog(task);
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
            removeWatchdog(ownTask);
            ownTask = null;
        }
    }
}
