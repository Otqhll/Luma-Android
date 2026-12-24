package org.telegram.ui;

import java.text.BreakIterator;
import java.text.Normalizer;
import java.util.Arrays;
import java.util.Locale;

/** Per-reader, non-overlapping literal matches. Never keep a copy of the message or search text. */
final class ReaderMatches {
    static final int MAX_QUERY = 256;

    private int[] offsets = new int[16];
    private int count;
    private int selected;
    private boolean tooLong;

    void find(String message, CharSequence query) {
        count = selected = 0;
        if (query == null) {
            tooLong = false;
            return;
        }
        int units = query.length();
        tooLong = units > 2 * MAX_QUERY || units > MAX_QUERY && Character.codePointCount(query, 0, units) > MAX_QUERY;
        if (units == 0 || tooLong || message == null || message.isEmpty()) return;
        if (!Normalizer.isNormalized(query, Normalizer.Form.NFC)) {
            query = Normalizer.normalize(query, Normalizer.Form.NFC);
            units = query.length();
            if (Character.codePointCount(query, 0, units) > MAX_QUERY) {
                tooLong = true;
                return;
            }
        }
        NormalizedMessage normalized = null;
        if (!Normalizer.isNormalized(message, Normalizer.Form.NFC)) {
            normalized = NormalizedMessage.from(message);
            message = normalized.text();
        }
        if (units > message.length()) return;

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
                int from = message.offsetByCodePoints(i, -length);
                int originalFrom = normalized == null ? from : normalized.start()[from];
                int originalTo = normalized == null ? i : normalized.end()[i - 1];
                // Multiple normalized scalars may come from one original text
                // cluster. Do not return two hits on the same visible range.
                if (count == 0 || originalFrom >= offsets[2 * count - 1]) {
                    offsets[2 * count] = originalFrom;
                    offsets[2 * count + 1] = originalTo;
                    count++;
                }
                matched = 0;
            }
        }
    }

    private record NormalizedMessage(String text, int[] start, int[] end) {
        static NormalizedMessage from(String original) {
            BreakIterator clusters = BreakIterator.getCharacterInstance(Locale.ROOT);
            clusters.setText(original);
            StringBuilder output = new StringBuilder(original.length());
            int[] starts = new int[original.length()];
            int[] ends = new int[original.length()];
            for (int from = clusters.first(), to = clusters.next(); to != BreakIterator.DONE;
                    from = to, to = clusters.next()) {
                int offset = output.length();
                boolean unchanged = to - from == 1 && original.charAt(from) < 128;
                if (unchanged) {
                    output.append(original.charAt(from));
                } else {
                    String cluster = original.substring(from, to);
                    String composed = Normalizer.isNormalized(cluster, Normalizer.Form.NFC)
                            ? cluster : Normalizer.normalize(cluster, Normalizer.Form.NFC);
                    output.append(composed);
                    unchanged = cluster.equals(composed);
                }
                if (output.length() > starts.length) {
                    int capacity = Math.max(output.length(), starts.length * 2);
                    starts = Arrays.copyOf(starts, capacity);
                    ends = Arrays.copyOf(ends, capacity);
                }
                if (unchanged) {
                    for (int i = 0, span = to - from; i < span; i++) {
                        starts[offset + i] = from + i;
                        ends[offset + i] = from + i + 1;
                    }
                } else {
                    Arrays.fill(starts, offset, output.length(), from);
                    Arrays.fill(ends, offset, output.length(), to);
                }
            }
            return new NormalizedMessage(output.toString(), starts, ends);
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
