package org.telegram.ui;

import java.text.BreakIterator;
import java.util.ArrayList;
import java.util.BitSet;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;

final class MessageTextTools {
    private MessageTextTools() {}

    /** Extract an already-recognized, visibly written URL using Telegram's UTF-16 entity offsets. */
    static String visibleLink(String text, int offset, int length) {
        if (text == null || offset < 0 || offset >= text.length()
                || length <= 0 || length > text.length() - offset) return null;
        int end = offset + length;
        if (Character.isLowSurrogate(text.charAt(offset)) || Character.isHighSurrogate(text.charAt(end - 1))) {
            return null;
        }
        for (int i = offset; i < end; ) {
            int cp = text.codePointAt(i);
            if (Character.isWhitespace(cp) || Character.isSpaceChar(cp) || Character.isISOControl(cp)
                    || Character.getType(cp) == Character.FORMAT || Character.getType(cp) == Character.SURROGATE) {
                return null;
            }
            i += Character.charCount(cp);
        }
        return text.substring(offset, end);
    }

    // QWERTY and ЙЦУКЕН keys in physical order, including the letter keys on punctuation.
    private static final String EN = "`qwertyuiop[]asdfghjkl;'zxcvbnm,." + "~QWERTYUIOP{}ASDFGHJKL:\"ZXCVBNM<>";
    private static final String RU = "ёйцукенгшщзхъфывапролджэячсмитьбю" + "ЁЙЦУКЕНГШЩЗХЪФЫВАПРОЛДЖЭЯЧСМИТЬБЮ";

    private static final Pattern MULTI_HORIZONTAL_SPACE = Pattern.compile("[ \t]+");
    private static final Pattern EDGE_SPACE_PER_LINE = Pattern.compile("(?m)^ | $");

    static String keyboard(String text, boolean toRussian) {
        if (text == null) return null;
        String from = toRussian ? EN : RU;
        String to = toRussian ? RU : EN;
        StringBuilder result = new StringBuilder(text);
        for (int i = 0; i < text.length(); i++) {
            int key = from.indexOf(text.charAt(i));
            if (key >= 0) result.setCharAt(i, to.charAt(key));
        }
        return result.toString();
    }

    static String cleanSpaces(String text) {
        if (text == null) return null;
        return EDGE_SPACE_PER_LINE.matcher(MULTI_HORIZONTAL_SPACE.matcher(text).replaceAll(" ")).replaceAll("");
    }

    enum DraftOperation {
        TO_RU, TO_EN, UPPER, LOWER, SPACES, JOIN_LINES, BLANK_LINES;

        String apply(String text, Locale locale) {
            if (text == null) return null;
            Locale effectiveLocale = locale == null ? Locale.ROOT : locale;
            return switch (this) {
                case TO_RU -> keyboard(text, true);
                case TO_EN -> keyboard(text, false);
                case UPPER -> text.toUpperCase(effectiveLocale);
                case LOWER -> text.toLowerCase(effectiveLocale);
                case SPACES -> cleanSpaces(text);
                case JOIN_LINES -> joinWrappedLines(text);
                case BLANK_LINES -> collapseBlankLines(text);
            };
        }

        Replacement inSelection(String text, TextSelection selection, Locale locale) {
            if (text == null) return Replacement.rejected(ReplacementStatus.INVALID_TEXT);
            if (selection == null) return Replacement.rejected(ReplacementStatus.UNSAFE_SELECTION);
            if (text.length() > DRAFT_REPLACEMENT_LIMIT) return Replacement.rejected(ReplacementStatus.TOO_LONG);
            if (!isWellFormed(text)) return Replacement.rejected(ReplacementStatus.INVALID_TEXT);
            int start = Math.min(selection.start(), selection.end());
            int end = Math.max(selection.start(), selection.end());
            if (start < 0 || start == end || end > text.length()
                    || Character.isLowSurrogate(text.charAt(start))
                    || Character.isHighSurrogate(text.charAt(end - 1))) {
                return Replacement.rejected(ReplacementStatus.UNSAFE_SELECTION);
            }
            Locale effectiveLocale = locale == null ? Locale.ROOT : locale;
            String fragment = text.substring(start, end);
            String changed;
            if (this == SPACES) {
                // A selection edge isn't necessarily a line edge. Keep one separator between words.
                boolean left = start > 0 && touchesWord(text.codePointBefore(start));
                boolean right = end < text.length() && touchesWord(text.codePointAt(end));
                String cleaned = cleanSpaces((left ? "x" : "") + fragment + (right ? "x" : ""));
                changed = cleaned.substring(left ? 1 : 0, cleaned.length() - (right ? 1 : 0));
            } else if (this == JOIN_LINES) {
                // A selection may end partway through the next list marker.
                changed = joinWrappedLines(fragment, text, start);
            } else {
                changed = apply(fragment, effectiveLocale);
            }
            // Reuse literal replacement's grapheme checks and directed selection mapping.
            return replaceInSelection(text, fragment, changed, selection, true);
        }

        private static boolean touchesWord(int point) {
            return point != 0x85 && !Character.isWhitespace(point) && !Character.isSpaceChar(point);
        }
    }

    /** Reduce three or more line breaks to two; leave ordinary paragraphs and indentation untouched. */
    static String collapseBlankLines(String text) {
        if (text == null) return null;
        StringBuilder compact = null;
        int copied = 0, breaks = 0, first = 0, afterFirst = 0;
        for (int start = 0; start < text.length(); ) {
            DraftLine line = draftLine(text, start);
            if (line.end() == text.length()) break;
            char separator = text.charAt(line.end());
            start = afterBreak(text, line.end());
            if (!ordinaryBreak(separator)) {
                breaks = 0;
            } else if (breaks == 0 || line.trimmedStart() != line.end()) {
                // Only horizontal whitespace counts as blank. Keep direction marks and other controls.
                breaks = 1;
                first = line.end();
                afterFirst = start;
            } else if (++breaks >= 3) {
                if (breaks == 3) {
                    if (compact == null) compact = new StringBuilder(text.length());
                    // Reuse the first separator as a unit: joining a lone CR and LF would lose a break.
                    compact.append(text, copied, afterFirst).append(text, first, afterFirst);
                }
                copied = start;
            }
        }
        return compact == null ? text : compact.append(text, copied, text.length()).toString();
    }

    private static int afterBreak(String text, int end) {
        return text.charAt(end) == '\r' && end + 1 < text.length() && text.charAt(end + 1) == '\n' ? end + 2 : end + 1;
    }

    private static boolean ordinaryBreak(char separator) {
        return separator == '\r' || separator == '\n' || separator == '\u2028';
    }

    static String joinWrappedLines(String text) {
        if (text == null) return null;
        return joinWrappedLines(text, text, 0);
    }

    private static String joinWrappedLines(String text, String source, int offset) {
        StringBuilder joined = null;
        int copied = 0;
        DraftLine line = draftLine(text, 0);
        while (line.end() < text.length()) {
            char separator = text.charAt(line.end());
            int nextStart = afterBreak(text, line.end());
            DraftLine next = draftLine(text, nextStart);
            if (line.hasText() && next.hasText() && ordinaryBreak(separator)
                    && !startsListItem(source, offset + next.trimmedStart())) {
                if (joined == null) joined = new StringBuilder(text.length());
                joined.append(text, copied, line.trimmedEnd()).append(' ');
                copied = next.trimmedStart();
            }
            line = next;
        }
        return joined == null ? text : joined.append(text, copied, text.length()).toString();
    }

    /** Keep explicit bullets and short numbered items, not negative numbers, prices or years. */
    private static boolean startsListItem(String text, int start) {
        int at = start;
        char first = text.charAt(at);
        if (first == '-' || first == '*' || first == '•') {
            at++;
        } else {
            int digits = 0;
            while (at < text.length()) {
                int point = text.codePointAt(at);
                if (!Character.isDigit(point)) break;
                if (++digits > 3) return false;
                at += Character.charCount(point);
            }
            if (digits == 0 || at == text.length() || (text.charAt(at) != '.' && text.charAt(at) != ')')) return false;
            at++;
        }
        return at < text.length() && horizontalSpace(text.codePointAt(at));
    }

    private static boolean horizontalSpace(int point) {
        return point == '\t' || Character.getType(point) == Character.SPACE_SEPARATOR;
    }

    private record DraftLine(int end, int trimmedStart, int trimmedEnd, boolean hasText) {}

    private static DraftLine draftLine(String text, int start) {
        int end = start, trimmedStart = start, trimmedEnd = start;
        boolean hasText = false;
        while (end < text.length()) {
            int point = text.codePointAt(end);
            // Recognize all Unicode hard line boundaries, but join only ordinary wrapped lines.
            if (point == '\r' || point == '\n' || point == '\u2028' || point == '\u2029'
                    || point == 0x85 || point == 0x0b || point == 0x0c) break;
            end += Character.charCount(point);
            if (horizontalSpace(point)) {
                if (trimmedEnd == start) trimmedStart = end;
            } else {
                trimmedEnd = end;
                if (visibleInDraft(point)) hasText = true;
            }
        }
        return new DraftLine(end, trimmedStart, trimmedEnd, hasText);
    }

    // A local preview budget, not Telegram's message limit. Use UTF-16 lengths for memory bounds.
    static final int DRAFT_REPLACEMENT_LIMIT = 16_384;
    private static final int PREVIEW_HIGHLIGHT_LIMIT = 64;

    enum ReplacementStatus { READY, EMPTY_QUERY, NO_MATCH, NO_CHANGE, EMPTY_RESULT, TOO_LONG, INVALID_TEXT, UNSAFE_SELECTION }

    record TextSelection(int start, int end) {
        static TextSelection capture(CharSequence text, int start, int end) {
            if (text == null) return new TextSelection(0, 0);
            if (start < 0 || end < 0) return new TextSelection(text.length(), text.length());
            return new TextSelection(boundary(text, start), boundary(text, end));
        }

        private static int boundary(CharSequence text, int position) {
            int offset = Math.min(position, text.length());
            if (offset > 0 && offset < text.length() && Character.isHighSurrogate(text.charAt(offset - 1))
                    && Character.isLowSurrogate(text.charAt(offset))) offset--;
            return offset;
        }
    }

    record Replacement(ReplacementStatus status, String text, int count, TextSelection selection, List<TextSelection> insertedRanges) {
        private static Replacement rejected(ReplacementStatus status) {
            return new Replacement(status, null, 0, null, Collections.emptyList());
        }
    }

    /** Literal, case-sensitive replacement of non-overlapping matches in the original text. */
    static Replacement replaceLiteral(String source, String query, String replacement) {
        if (source == null) return Replacement.rejected(ReplacementStatus.INVALID_TEXT);
        return replaceLiteral(source, query, replacement, new TextSelection(source.length(), source.length()));
    }

    static Replacement replaceLiteral(String source, String query, String replacement, TextSelection selection) {
        return replaceLiteral(source, query, replacement, selection, false);
    }

    static Replacement replaceLiteral(String source, String query, String replacement, TextSelection selection, boolean firstOnly) {
        return replaceLiteral(source, query, replacement, selection, firstOnly, false);
    }

    static Replacement replaceInSelection(String source, String query, String replacement, TextSelection selection, boolean firstOnly) {
        return replaceLiteral(source, query, replacement, selection, firstOnly, true);
    }

    static boolean canLimitToSelection(String text, TextSelection selection) {
        if (text == null || selection == null || selection.start() == selection.end()
                || text.length() > DRAFT_REPLACEMENT_LIMIT || !isWellFormed(text)) return false;
        return isSafeSelection(selection, characterEdges(text));
    }

    static String selectedFragment(String text, TextSelection selection) {
        if (!canLimitToSelection(text, selection)) return null;
        int start = Math.min(selection.start(), selection.end());
        int end = Math.max(selection.start(), selection.end());
        return end - start == text.length() ? null : text.substring(start, end);
    }

    private static boolean isSafeSelection(TextSelection selection, BitSet edges) {
        int a = selection.start(), b = selection.end();
        return a >= 0 && b >= 0 && a != b && edges.get(a) && edges.get(b);
    }

    private static BitSet characterEdges(String text) {
        BreakIterator chars = BreakIterator.getCharacterInstance(Locale.ROOT);
        chars.setText(text);
        BitSet edges = new BitSet(text.length() + 1);
        for (int p = chars.first(); p != BreakIterator.DONE; p = chars.next()) edges.set(p);
        // Older Android versions may split newer emoji. Protect joins, modifiers, tags and flag pairs too.
        int previous = -1, flags = 0;
        for (int p = 0; p < text.length(); ) {
            int point = text.codePointAt(p);
            boolean regional = point >= 0x1f1e6 && point <= 0x1f1ff;
            if (p > 0 && (point == 0x200d || previous == 0x200d || (regional && (flags & 1) != 0)
                    || (point >= 0x1f3fb && point <= 0x1f3ff) || (point >= 0xe0020 && point <= 0xe007f)
                    || point == 0x20e3 || point == 0xfe0f || point == 0xfe0e)) edges.clear(p);
            flags = regional ? flags + 1 : 0;
            previous = point;
            p += Character.charCount(point);
        }
        return edges;
    }

    private static Replacement replaceLiteral(String source, String query, String replacement, TextSelection selection,
                                              boolean firstOnly, boolean selectionOnly) {
        if (source == null || query == null || replacement == null) return Replacement.rejected(ReplacementStatus.INVALID_TEXT);
        if (selection == null) return Replacement.rejected(ReplacementStatus.UNSAFE_SELECTION);
        if (query.isEmpty()) return Replacement.rejected(ReplacementStatus.EMPTY_QUERY);
        if (source.length() > DRAFT_REPLACEMENT_LIMIT || query.length() > DRAFT_REPLACEMENT_LIMIT
                || replacement.length() > DRAFT_REPLACEMENT_LIMIT) return Replacement.rejected(ReplacementStatus.TOO_LONG);
        if (!isWellFormed(source) || !isWellFormed(query) || !isWellFormed(replacement)) {
            return Replacement.rejected(ReplacementStatus.INVALID_TEXT);
        }
        BitSet sourceEdges = selectionOnly ? characterEdges(source) : null;
        if (selectionOnly && !isSafeSelection(selection, sourceEdges)) return Replacement.rejected(ReplacementStatus.UNSAFE_SELECTION);
        int low = Math.min(selection.start(), selection.end());
        int high = Math.max(selection.start(), selection.end());
        int from = selectionOnly ? low : 0, to = selectionOnly ? high : source.length();
        if (query.length() > to - from) return Replacement.rejected(ReplacementStatus.NO_MATCH);
        if (query.equals(replacement)) return Replacement.rejected(ReplacementStatus.NO_CHANGE);

        // Prefix matching bounds the scan even for long, repetitive inputs with near matches.
        int[] prefix = new int[query.length()];
        for (int i = 1, matched = 0; i < query.length(); i++) {
            char next = query.charAt(i);
            while (matched > 0 && query.charAt(matched) != next) matched = prefix[matched - 1];
            if (query.charAt(matched) == next) matched++;
            prefix[i] = matched;
        }

        StringBuilder output = null;
        int previous = 0, count = 0, length = source.length();
        boolean backwards = selection.start() > selection.end();
        BitSet outputEdges = selectionOnly ? new BitSet() : null;
        BitSet inserted = new BitSet();
        int mappedLow = -1, mappedHigh = -1;
        for (int i = from, matched = 0; i < to; i++) {
            char next = source.charAt(i);
            while (matched > 0 && query.charAt(matched) != next) matched = prefix[matched - 1];
            if (query.charAt(matched) == next) matched++;
            if (matched == query.length()) {
                int matchEnd = i + 1;
                int matchStart = matchEnd - query.length();
                int delta = length - source.length();
                if (selectionOnly) {
                    if (!sourceEdges.get(matchStart) || !sourceEdges.get(matchEnd)) {
                        return Replacement.rejected(ReplacementStatus.UNSAFE_SELECTION);
                    }
                    outputEdges.set(matchStart + delta);
                    outputEdges.set(matchStart + delta + replacement.length());
                }
                if (mappedLow < 0 && low <= matchEnd) {
                    mappedLow = mapReplacementOffset(low, matchStart, matchEnd, delta, replacement.length(), low == high);
                }
                if (mappedHigh < 0 && high <= matchEnd) {
                    mappedHigh = mapReplacementOffset(high, matchStart, matchEnd, delta, replacement.length(), true);
                }
                length += replacement.length() - query.length();
                if (length > DRAFT_REPLACEMENT_LIMIT) return Replacement.rejected(ReplacementStatus.TOO_LONG);
                inserted.set(matchStart + delta, matchStart + delta + replacement.length());
                if (output == null) output = new StringBuilder(length);
                output.append(source, previous, matchStart).append(replacement);
                previous = matchEnd;
                matched = 0; // Do not overlap existing matches or scan material just inserted.
                count++;
                if (firstOnly) break;
            }
        }
        if (output == null) return Replacement.rejected(ReplacementStatus.NO_MATCH);

        String result = output.append(source, previous, source.length()).toString();
        if (isBlankDraft(result)) return Replacement.rejected(ReplacementStatus.EMPTY_RESULT);
        BitSet edges = selectionOnly || !inserted.isEmpty() ? characterEdges(result) : null;
        if (selectionOnly) {
            // A joiner or combining mark must not change a character outside the replaced range.
            outputEdges.andNot(edges);
            if (!outputEdges.isEmpty()) return Replacement.rejected(ReplacementStatus.UNSAFE_SELECTION);
        }
        int delta = length - source.length();
        if (mappedLow < 0) mappedLow = low + delta;
        if (mappedHigh < 0) mappedHigh = high + delta;
        TextSelection mapped = backwards ? new TextSelection(mappedHigh, mappedLow) : new TextSelection(mappedLow, mappedHigh);
        return new Replacement(ReplacementStatus.READY, result, count, mapped, previewRanges(inserted, edges));
    }

    private static List<TextSelection> previewRanges(BitSet inserted, BitSet edges) {
        if (inserted.isEmpty()) return Collections.emptyList();
        ArrayList<TextSelection> ranges = new ArrayList<>();
        for (int start = inserted.nextSetBit(0); start >= 0; ) {
            int end = inserted.nextClearBit(start);
            // Merge adjacent runs. Prefer the plain result over partial or unbounded styling.
            if (ranges.size() == PREVIEW_HIGHLIGHT_LIMIT || !edges.get(start) || !edges.get(end)) return Collections.emptyList();
            ranges.add(new TextSelection(start, end));
            start = inserted.nextSetBit(end);
        }
        return Collections.unmodifiableList(ranges);
    }

    private static int mapReplacementOffset(int offset, int start, int end, int delta, int replacementLength, boolean forward) {
        if (offset <= start) return offset + delta;
        // A selected fragment of a match includes the replacement. A caret inside it goes after it.
        return start + delta + (offset == end || forward ? replacementLength : 0);
    }

    private static boolean isWellFormed(String text) {
        for (int i = 0; i < text.length(); i++) {
            char unit = text.charAt(i);
            if (Character.isHighSurrogate(unit)) {
                if (++i == text.length() || !Character.isLowSurrogate(text.charAt(i))) return false;
            } else if (Character.isLowSurrogate(unit)) {
                return false;
            }
        }
        return true;
    }

    static boolean isBlankDraft(String text) {
        if (text == null) return true;
        for (int i = 0; i < text.length(); ) {
            int point = text.codePointAt(i);
            if (visibleInDraft(point)) return false;
            i += Character.charCount(point);
        }
        return true;
    }

    private static boolean visibleInDraft(int point) {
        // Removing the base of an emoji can leave a lone variation selector (e.g. U+FE0F).
        // Such marks do not make a draft or an otherwise blank paragraph visible.
        if (point == 0x034f || (point >= 0x180b && point <= 0x180f)
                || (point >= 0xfe00 && point <= 0xfe0f) || (point >= 0xe0100 && point <= 0xe01ef)) return false;
        return !Character.isWhitespace(point) && !Character.isSpaceChar(point)
                && !Character.isISOControl(point) && Character.getType(point) != Character.FORMAT;
    }

    static int messageId(CharSequence input) {
        if (input == null || input.length() == 0 || input.length() > 20) return 0;
        long value = 0;
        int digits = 0;
        for (int i = 0; i < input.length(); ) {
            int point = Character.codePointAt(input, i);
            int digit = Character.digit(point, 10);
            if (digit < 0 || ++digits > 10) return 0;
            value = value * 10 + digit;
            i += Character.charCount(point);
        }
        return value <= Integer.MAX_VALUE ? (int) value : 0;
    }

    static int characters(String text) {
        return text == null ? 0 : text.codePointCount(0, text.length());
    }

    static int words(String text) {
        if (text == null || text.isEmpty()) return 0;
        BreakIterator iterator = BreakIterator.getWordInstance(Locale.getDefault());
        iterator.setText(text);
        int count = 0;
        int from = iterator.first();
        for (int to = iterator.next(); to != BreakIterator.DONE; from = to, to = iterator.next()) {
            for (int i = from; i < to; ) {
                int point = text.codePointAt(i);
                if (Character.isLetterOrDigit(point)) {
                    count++;
                    break;
                }
                i += Character.charCount(point);
            }
        }
        return count;
    }
}
