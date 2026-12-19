package org.telegram.messenger.forkgram;

/** Monotonic, per-controller throttle for persisting an unchanged catalog's timestamp. */
final class GiftCatalogTouchPolicy {
    private static final long MIN_WRITE_INTERVAL_MS = 10 * 60_000L;
    private boolean initialized;
    private int hash;
    private long touchedAt;

    boolean shouldPersist(int observedHash, long elapsedNow) {
        if (initialized && hash == observedHash && elapsedNow - touchedAt < MIN_WRITE_INTERVAL_MS) return false;
        initialized = true;
        hash = observedHash;
        touchedAt = elapsedNow;
        return true;
    }
}
