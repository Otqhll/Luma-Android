package org.telegram.messenger.forkgram;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

/** Bounded, numeric-only index. The surrounding preference namespace belongs to one account. */
public final class ChatBookmarkIndex {
    static final int LIMIT = 256;
    private final Map<Long, Integer> bookmarks = new HashMap<>();

    public ChatBookmarkIndex(Set<String> entries) {
        if (entries == null || entries.size() > LIMIT) return;
        Set<Long> duplicates = new HashSet<>();
        for (String entry : entries) {
            if (entry == null || entry.length() > 31) continue;
            int separator = entry.indexOf(':');
            if (separator <= 0 || separator >= entry.length() - 1) continue;
            try {
                long dialog = Long.parseLong(entry.substring(0, separator));
                int message = Integer.parseInt(entry.substring(separator + 1));
                if (dialog == 0 || message <= 0 || duplicates.contains(dialog)) continue;
                if (bookmarks.putIfAbsent(dialog, message) != null) {
                    duplicates.add(dialog);
                    bookmarks.remove(dialog);
                }
            } catch (NumberFormatException ignored) {
                // Invalid local data cannot replace a different marker.
            }
        }
    }

    public int get(long dialog) {
        return bookmarks.getOrDefault(dialog, 0);
    }

    public boolean put(long dialog, int message) {
        if (dialog == 0 || message <= 0 || bookmarks.size() >= LIMIT && !bookmarks.containsKey(dialog)) return false;
        bookmarks.put(dialog, message);
        return true;
    }

    public boolean remove(long dialog, int expectedMessage) {
        if (expectedMessage <= 0 || get(dialog) != expectedMessage) return false;
        bookmarks.remove(dialog);
        return true;
    }

    public Set<String> entries() {
        Set<String> entries = new HashSet<>(bookmarks.size());
        for (Map.Entry<Long, Integer> item : bookmarks.entrySet()) {
            entries.add(item.getKey() + ":" + item.getValue());
        }
        return entries;
    }
}
