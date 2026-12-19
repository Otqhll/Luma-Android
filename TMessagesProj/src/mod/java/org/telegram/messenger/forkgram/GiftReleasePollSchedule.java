package org.telegram.messenger.forkgram;

/** Monotonic, opt-in catalog check timing; server waits are never shortened. */
final class GiftReleasePollSchedule {
    static final long INTERVAL = 60_000L;
    private static final long BASELINE_REFRESH_INTERVAL = 15 * INTERVAL;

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

    /** Full vectors replace only a normally due hash request, at a coarser cadence than polls. */
    static boolean baselineRefreshDue(long nowWall, long lastAttemptWall) {
        return nowWall > 0 && (lastAttemptWall <= 0 || nowWall < lastAttemptWall
                || nowWall - lastAttemptWall >= BASELINE_REFRESH_INTERVAL);
    }

    static boolean isReconciled(boolean hasBaseline, Integer reconciledHash, int catalogHash) {
        return hasBaseline && reconciledHash != null && reconciledHash == catalogHash;
    }

    static long retryDelay(int failures) {
        int shift = Math.min(3, Math.max(0, failures - 1));
        return Math.min(15 * INTERVAL, (2 * INTERVAL) << shift);
    }
}
