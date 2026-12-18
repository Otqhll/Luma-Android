package org.telegram.messenger.forkgram;

import java.util.HashSet;
import java.util.Set;

/** Compare complete, server-confirmed store snapshots, not inventories, caches or resale listings. */
final class GiftReleaseLedger {
    // Refuse to forget old IDs to make space. A full history should fail silent, not re-alert.
    static final int LIMIT = 16384;
    final Set<String> history;
    final boolean baseline;
    int newCount;
    boolean changed, full;
    private boolean hasCatalogType;

    GiftReleaseLedger(Set<String> prior) {
        baseline = prior == null;
        history = prior == null ? new HashSet<>() : new HashSet<>(prior);
        full = history.size() >= LIMIT;
    }

    /** Offer even unavailable regular types so a later restock/premium unlock cannot look new. */
    void offer(long type, boolean markedNew, boolean purchasable) {
        if (type == 0) return;
        hasCatalogType = true;
        if (full || !history.add(Long.toString(type))) return;
        changed = true;
        full = history.size() >= LIMIT;
        if (!baseline && markedNew && purchasable) newCount++;
    }

    boolean hasCatalogType() { return hasCatalogType; }

    boolean shouldSave() { return hasCatalogType && changed; }

    /** Only Telegram's explicit wait codes; do not extract arbitrary numbers from RPC failures. */
    static long waitMillis(String error) {
        if (error == null) return 0L;
        final String prefix = error.startsWith("FLOOD_PREMIUM_WAIT_") ? "FLOOD_PREMIUM_WAIT_" : "FLOOD_WAIT_";
        if (!error.startsWith(prefix) || error.length() == prefix.length()) return 0L;
        long seconds = 0;
        for (int i = prefix.length(); i < error.length(); i++) {
            char c = error.charAt(i);
            if (c < '0' || c > '9') return 0L;
            seconds = Math.min(Integer.MAX_VALUE, seconds * 10 + c - '0');
        }
        return seconds * 1000L;
    }

    /** Slot identity is necessary even if two independently configured slots use the same numeric user id. */
    static boolean sameConsent(int requestSlot, long requestUser, int requestEpoch, int slot, long user, int epoch) {
        return requestSlot == slot && requestUser != 0 && requestUser == user && requestEpoch == epoch;
    }

    static boolean available(boolean auction, boolean soldOut, boolean limited, int remains,
                             boolean perUser, int userRemains, boolean premiumOnly,
                             boolean premium, int lockedUntil, int now, long stars) {
        return !auction && !soldOut && (!limited || remains > 0) && (!perUser || userRemains > 0)
                && (!premiumOnly || premium) && lockedUntil <= now && stars > 0;
    }
}
