package org.telegram.ui;

import java.text.BreakIterator;
import java.util.Locale;

final class MessageTextTools {
    private MessageTextTools() {}

    // QWERTY and ЙЦУКЕН keys in physical order, including the letter keys on punctuation.
    private static final String EN = "`qwertyuiop[]asdfghjkl;'zxcvbnm,." + "~QWERTYUIOP{}ASDFGHJKL:\"ZXCVBNM<>";
    private static final String RU = "ёйцукенгшщзхъфывапролджэячсмитьбю" + "ЁЙЦУКЕНГШЩЗХЪФЫВАПРОЛДЖЭЯЧСМИТЬБЮ";

    static String keyboard(String text, boolean toRussian) {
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
        return text.replaceAll("[ \t]+", " ").replaceAll("(?m)^ | $", "");
    }

    static String joinWrappedLines(String text) {
        // Join only a single break between two non-blank lines. Leave paragraph
        // separators, blank lines, indentation at paragraph starts and inline spacing intact.
        return text.replaceAll("([^\\s\\p{Z}])[\\p{Zs}\\t]*+(?:\\r\\n?|[\\n\\u2028])"
                + "[\\p{Zs}\\t]*+(?=[^\\s\\p{Z}])", "$1 ");
    }

    static int messageId(CharSequence input) {
        if (input == null || input.length() == 0 || input.length() > 10) return 0;
        long value = 0;
        for (int i = 0; i < input.length(); i++) {
            int digit = Character.digit(input.charAt(i), 10);
            if (digit < 0) return 0;
            value = value * 10 + digit;
        }
        return value <= Integer.MAX_VALUE ? (int) value : 0;
    }

    static int characters(String text) {
        return text.codePointCount(0, text.length());
    }

    static int words(String text) {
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
