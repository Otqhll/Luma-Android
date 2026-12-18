package org.telegram.ui;

import java.util.Arrays;

/** Per-reader, non-overlapping literal matches. Never keep a copy of the message or search text. */
final class ReaderMatches {
    static final int MAX_QUERY = 256;

    private int[] offsets = new int[16];
    private int count;
    private int selected;
    private boolean tooLong;

    void find(String message, CharSequence query) {
        count = selected = 0;
        int units = query.length();
        tooLong = units > 2 * MAX_QUERY || units > MAX_QUERY && Character.codePointCount(query, 0, units) > MAX_QUERY;
        if (units == 0 || tooLong || units > message.length()) return;

        // A whole-string case conversion can change offsets. Fold code points one at
        // a time and use a prefix table to keep repeated-literal searches linear.
        int[] pattern = new int[Math.min(units, MAX_QUERY)];
        int[] prefix = new int[pattern.length];
        int length = 0;
        for (int i = 0, matched = 0; i < units; ) {
            int point = Character.codePointAt(query, i);
            if (point >= Character.MIN_SURROGATE && point <= Character.MAX_SURROGATE) return;
            i += Character.charCount(point);
            int key = fold(point);
            pattern[length] = key;
            if (length > 0) {
                while (matched > 0 && key != pattern[matched]) matched = prefix[matched - 1];
                if (key == pattern[matched]) matched++;
                prefix[length] = matched;
            }
            length++;
        }
        for (int i = 0, matched = 0; i < message.length(); ) {
            int point = message.codePointAt(i);
            i += Character.charCount(point);
            int key = fold(point);
            while (matched > 0 && key != pattern[matched]) matched = prefix[matched - 1];
            if (key == pattern[matched]) matched++;
            if (matched == length) {
                if (2 * count == offsets.length) offsets = Arrays.copyOf(offsets, offsets.length * 2);
                offsets[2 * count] = message.offsetByCodePoints(i, -length);
                offsets[2 * count + 1] = i;
                count++;
                matched = 0;
            }
        }
    }

    private static int fold(int point) {
        return Character.toLowerCase(Character.toUpperCase(point));
    }

    boolean tooLong() { return tooLong; }

    void move(boolean forward) {
        if (count > 0) selected = (selected + (forward ? 1 : count - 1)) % count;
    }

    void edge(boolean last) {
        selected = last && count > 0 ? count - 1 : 0;
    }

    int count() { return count; }
    int number() { return count == 0 ? 0 : selected + 1; }
    int start() { return count == 0 ? -1 : offsets[2 * selected]; }
    int end() { return count == 0 ? -1 : offsets[2 * selected + 1]; }
}
