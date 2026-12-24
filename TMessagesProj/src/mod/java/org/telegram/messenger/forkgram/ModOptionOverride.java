package org.telegram.messenger.forkgram;

import java.util.Objects;

/**
 * An in-process compare-and-set receipt for a user-facing, optional boolean.
 * No value is stored for "default"; receipts cannot outlive this process.
 */
public final class ModOptionOverride {
    interface Store {
        Boolean read(); // null if absent or not a recognized Boolean
        default boolean hasValue() { return read() != null; }
        void write(Boolean value);
    }

    private final Store store;
    private long revision;

    ModOptionOverride(Store store) {
        this.store = Objects.requireNonNull(store, "store");
    }

    synchronized void set(boolean value) {
        revision++;
        store.write(value);
    }

    synchronized void invalidate() { revision++; }

    synchronized Saved saved() {
        Boolean value = store.read();
        return value == null ? null : new Saved(value, revision);
    }

    public final class Saved {
        public final boolean value;
        private final long when;

        private Saved(boolean value, long when) {
            this.value = value;
            this.when = when;
        }

        /** Remove only the reviewed override. A second window can invalidate this confirmation. */
        public Undo reset() {
            synchronized (ModOptionOverride.this) {
                if (when != revision || !Objects.equals(store.read(), value)) return null;
                long after = ++revision;
                store.write(null);
                return new Undo(value, after);
            }
        }
    }

    public final class Undo {
        private final boolean original;
        private final long when;
        private Undo(boolean original, long when) { this.original = original; this.when = when; }

        public boolean restore() {
            synchronized (ModOptionOverride.this) {
                if (when != revision || store.hasValue()) return false;
                revision++;
                store.write(original);
                return true;
            }
        }
    }
}
