package org.telegram.messenger.forkgram;

import java.util.List;
import java.util.Map;

/** An explicit, ordinary Unicode emoji selected in the local list. No normalization or bulk fallback. */
public final class SingleRecentEmoji {
    private SingleRecentEmoji() {}

    public static boolean remove(Map<String, Integer> counts, List<String> displayed, String key, int expectedCount) {
        if (counts == null || displayed == null || key == null || key.isEmpty()
                || key.startsWith("animated_") || expectedCount <= 0) return false;
        Integer live = counts.get(key);
        if (live == null || live != expectedCount || !displayed.contains(key)) return false;
        counts.remove(key);
        // Keep the relative order and counts of every other item, including hidden animated emoji.
        for (int i = displayed.size() - 1; i >= 0; i--) if (key.equals(displayed.get(i))) displayed.remove(i);
        return true;
    }
}
