package org.telegram.messenger.forkgram;

/** Single-line local names. Keep joiners, direction marks and accents within visible words. */
final class LocalStyleLabel {
    private LocalStyleLabel() {}

    static String clean(String value) {
        if (value == null || value.isEmpty()) return "";
        StringBuilder line = null;
        boolean visible = false;
        for (int i = 0; i < value.length();) {
            int cp = value.codePointAt(i);
            int next = i + Character.charCount(cp);
            int type = Character.getType(cp);
            if (type == Character.CONTROL || type == Character.SURROGATE
                    || type == Character.LINE_SEPARATOR || type == Character.PARAGRAPH_SEPARATOR) {
                if (line == null) line = new StringBuilder(value.length()).append(value, 0, i);
                line.append(' ');
                if (cp == '\r' && next < value.length() && value.charAt(next) == '\n') next++;
            } else {
                if (line != null) line.appendCodePoint(cp);
                if (!visible && type != Character.FORMAT && !Character.isSpaceChar(cp) && !isFiller(cp)) {
                    visible = true;
                }
            }
            i = next;
        }
        if (!visible) return "";
        String cleaned = line == null ? value : line.toString();
        int start = 0;
        int end = cleaned.length();
        while (start < end && isEdgeSpace(cleaned.charAt(start))) start++;
        while (end > start && isEdgeSpace(cleaned.charAt(end - 1))) end--;
        return cleaned.substring(start, end);
    }

    private static boolean isEdgeSpace(char c) {
        return c <= ' ' || Character.isSpaceChar(c);
    }

    private static boolean isFiller(int cp) {
        // Blank cells, Hangul fillers, combining grapheme joiner and standalone variation selectors.
        return cp == 0x2800 || cp == 0x115f || cp == 0x1160 || cp == 0x3164 || cp == 0xffa0
                || cp == 0x034f || (cp >= 0x180b && cp <= 0x180f)
                || (cp >= 0xfe00 && cp <= 0xfe0f) || (cp >= 0xe0100 && cp <= 0xe01ef);
    }
}
