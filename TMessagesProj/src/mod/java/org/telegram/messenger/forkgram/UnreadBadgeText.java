package org.telegram.messenger.forkgram;

/** Formats only badge visuals. Callers keep the original message count for accessibility and state. */
public final class UnreadBadgeText {
    private static final int COMPACT_LIMIT = 99;

    private UnreadBadgeText() {}

    public static String format(int count, boolean compact) {
        int safeCount = Math.max(0, count);
        return compact && safeCount > COMPACT_LIMIT
                ? String.format("%d+", COMPACT_LIMIT) : String.format("%d", safeCount);
    }
}
