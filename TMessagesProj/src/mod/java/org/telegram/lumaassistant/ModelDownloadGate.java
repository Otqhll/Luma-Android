package org.telegram.lumaassistant;

import java.util.concurrent.atomic.AtomicReference;

/** Stop and a verified model's atomic install have one unambiguous winner. */
final class ModelDownloadGate {
    private enum State { ACTIVE, CANCELED, COMMITTING }

    private final AtomicReference<State> state = new AtomicReference<>(State.ACTIVE);

    boolean cancel() {
        return state.compareAndSet(State.ACTIVE, State.CANCELED);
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
