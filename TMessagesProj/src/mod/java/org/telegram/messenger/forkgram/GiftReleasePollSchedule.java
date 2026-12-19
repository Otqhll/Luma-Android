package org.telegram.messenger.forkgram;

/** Monotonic, opt-in catalog check timing; server waits are never shortened. */
final class GiftReleasePollSchedule {
    static final long INTERVAL = 60_000L;

    private GiftReleasePollSchedule() {}

    static long delay(long now, long lastCheck, long serverWaitRemaining, long retryNotBefore) {
        long cadence = lastCheck == 0 ? 0 : INTERVAL - (now - lastCheck);
        long retry = retryNotBefore == 0 ? 0 : retryNotBefore - now;
        return Math.max(Math.max(0, cadence), Math.max(serverWaitRemaining, retry));
    }

    /** Follow native catalog freshness without adding another whole-minute timer when it is still fresh. */
    static long nativeFreshnessDelay(boolean loaded, long nowWall, long verifiedWall) {
        if (!loaded || verifiedWall <= 0) return 0;
        long age = Math.max(0, nowWall - verifiedWall);
        return Math.max(0, INTERVAL - age);
    }

    static long retryDelay(int failures) {
        int shift = Math.min(3, Math.max(0, failures - 1));
        return Math.min(15 * INTERVAL, (2 * INTERVAL) << shift);
    }
}
