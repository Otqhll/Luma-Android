package org.telegram.lumaassistant;

import java.util.concurrent.atomic.AtomicReference;

/** Stop and a verified model's atomic install have one unambiguous winner. */
final class ModelDownloadGate {
    private enum State { ACTIVE, CANCELED, COMMITTING }

    private final AtomicReference<State> state = new AtomicReference<>(State.ACTIVE);
    private final AtomicReference<Runnable> abortAction = new AtomicReference<>();

    boolean cancel() {
        if (!state.compareAndSet(State.ACTIVE, State.CANCELED)) return false;
        abort();
        return true;
    }

    /** The caller supplies a nonblocking action to stop the active transport. */
    void setAbortAction(Runnable action) {
        abortAction.set(action);
        // Covers cancellation that won while the connection was being opened.
        if (isCanceled()) abort();
    }

    void clearAbortAction() {
        abortAction.set(null);
    }

    private void abort() {
        Runnable action = abortAction.getAndSet(null);
        if (action != null) action.run();
    }

    boolean beginCommit() {
        return state.compareAndSet(State.ACTIVE, State.COMMITTING);
    }

    boolean isActive() {
        return state.get() == State.ACTIVE;
    }

    boolean isCanceled() {
        return state.get() == State.CANCELED;
    }

    boolean isCommitting() {
        return state.get() == State.COMMITTING;
    }
}
