package org.telegram.ui;

import java.text.Normalizer;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

final class StudioSearchQuery {
    // Includes the separator used in our own breadcrumbs. Keep keyboard punctuation
    // such as ',' and '<' intact so existing wrong-layout queries continue to work.
    private static final Pattern SEPARATORS = Pattern.compile("[\\s\\p{Z}\\p{Pd}\\u2212\\u00b7\\u200b]+");
    private static final Pattern DIRECTIONAL_MARKS = Pattern.compile("[\u061c\u200e\u200f\u202a-\u202e\u2066-\u2069\ufeff]");
    private static final Pattern LATIN_ACCENTS = Pattern.compile("(?<=[a-z])\\p{M}+");
    private static final Pattern QWERTY = Pattern.compile("(?=.*[a-z])[a-z`\\[\\];',.~{}:\"<>]{3,}");
    private static final Pattern CYRILLIC = Pattern.compile("[а-яё]{3,}");
    private static final Pattern LATIN_WORD = Pattern.compile("[a-z]{3,}");
    private static final Pattern SUGGESTIBLE = Pattern.compile("[a-z]{5,32}|[а-я]{5,32}");
    private static final Pattern WORD_BREAK = Pattern.compile("[^\\p{L}\\p{M}\\p{N}_]+");
    private static final Pattern RUSSIAN_WORD = Pattern.compile("(?<![\\p{L}\\p{M}\\p{N}_])[а-я]+(?![\\p{L}\\p{M}\\p{N}_])");
    // Indexed by the lower-case Russian alphabet after fold() has already mapped ё to е.
    private static final String[] ROMAN = {
            "a", "b", "v", "g", "d", "e", "zh", "z", "i", "y", "k", "l", "m", "n", "o", "p",
            "r", "s", "t", "u", "f", "kh", "ts", "ch", "sh", "shch", "", "y", "", "e", "yu", "ya"
    };

    private static final int MAX_QUERY_LENGTH = 256;
    private static final int NO_MATCH = -1;
    private static final int LAYOUT_OFFSET = 4;
    private static final int ALIAS_OFFSET = 8;
    private static final int PUNCTUATION_OFFSET = 16;
    private static final int TRANSLIT_OFFSET = 32;
    private static final String SENTENCE_STOPS = ".,;:!?\"'¡¿、。،؛؟";

    private final String query;
    private final String[] words;
    private final String[] alternatives;
    private final String[] latinPrefixes;
    private final boolean tooLong;
    private final StudioSearchQuery unpunctuated;

    /** Normalized once when building the in-memory search index, not for each keystroke. */
    static final class Target {
        final String label;
        final String context;
        final boolean section;
        final String[] aliases;
        final String latinLabel;
        final String latinPath;
        final String latinAliases;
        private String[] labelWords;

        String[] labelWords() {
            if (labelWords == null) labelWords = WORD_BREAK.split(label);
            return labelWords;
        }

        Target(String title, String path, boolean section, String aliases) {
            label = fold(inputText(title));
            context = fold(inputText(path));
            this.section = section;
            String keys = fold(inputText(aliases));
            this.aliases = keys.isEmpty() ? new String[0] : keys.split(" ");
            latinLabel = latinWords(label);
            latinPath = latinWords(context);
            latinAliases = latinWords(keys);
        }
    }

    // Index whole Russian words only. Delimiters let us test prefixes without allocating on a keystroke.
    private static String latinWords(String text) {
        Matcher words = RUSSIAN_WORD.matcher(text);
        if (!words.find()) return null;
        StringBuilder result = new StringBuilder(text.length() + 2).append(' ');
        do {
            for (int i = words.start(); i < words.end(); i++) {
                result.append(ROMAN[text.charAt(i) - 'а']);
            }
            result.append(' ');
        } while (words.find());
        return result.toString();
    }

    StudioSearchQuery(CharSequence input) {
        this(input, true);
    }

    private StudioSearchQuery(CharSequence input, boolean allowPunctuationFallback) {
        tooLong = input != null && input.length() > MAX_QUERY_LENGTH;
        // EditText can supply a large pasted span. Reject it before creating an immutable copy.
        String text = input == null || tooLong ? "" : inputText(input.toString());
        query = fold(text);
        words = text.isEmpty() ? new String[0] : text.split(" ");
        String plain = allowPunctuationFallback ? stripWordEdges(text, words) : null;
        unpunctuated = plain != null ? new StudioSearchQuery(plain, false) : null;
        alternatives = new String[words.length];
        String[] prefixes = null;
        // Convert once per word, not per result. Keep short fragments and mixed scripts literal.
        for (int i = 0; i < words.length; i++) {
            String word = words[i];
            if (QWERTY.matcher(word).matches()) {
                alternatives[i] = fold(MessageTextTools.keyboard(word, true).toLowerCase(Locale.ROOT));
            } else if (CYRILLIC.matcher(word).matches()) {
                alternatives[i] = MessageTextTools.keyboard(word, false);
            }
            words[i] = fold(word);
            if (LATIN_WORD.matcher(words[i]).matches()) {
                if (prefixes == null) prefixes = new String[words.length];
                // Three-letter fragments must match a whole word such as «фон», not every prefix.
                prefixes[i] = " " + words[i] + (words[i].length() == 3 ? " " : "");
            }
        }
        latinPrefixes = prefixes;
    }

    private static String stripWordEdges(String text, String[] words) {
        StringBuilder plain = null;
        for (int i = 0; i < words.length; i++) {
            String word = words[i];
            int start = 0;
            int end = word.length();
            while (start < end && isEdgePunctuation(word.codePointAt(start))) {
                start += Character.charCount(word.codePointAt(start));
            }
            while (end > start && isEdgePunctuation(word.codePointBefore(end))) {
                end -= Character.charCount(word.codePointBefore(end));
            }
            if (plain == null && (start != 0 || end != word.length())) {
                plain = new StringBuilder(text.length());
                for (int j = 0; j < i; j++) {
                    if (j != 0) plain.append(' ');
                    plain.append(words[j]);
                }
            }
            if (plain != null && start != end) {
                if (plain.length() != 0) plain.append(' ');
                plain.append(word, start, end);
            }
        }
        // A pasted fragment of punctuation is not a request to show the default list.
        return plain == null || plain.length() == 0 ? null : plain.toString();
    }

    private static boolean isEdgePunctuation(int point) {
        switch (Character.getType(point)) {
            case Character.START_PUNCTUATION:
            case Character.END_PUNCTUATION:
            case Character.INITIAL_QUOTE_PUNCTUATION:
            case Character.FINAL_QUOTE_PUNCTUATION:
                return true;
            default:
                return SENTENCE_STOPS.indexOf(point) >= 0;
        }
    }

    private static String inputText(String text) {
        if (text == null || text.isEmpty()) return "";
        // Android can wrap pasted text with invisible BiDi marks. Ignore only those marks
        // in the search copy; joiners and combining marks can be part of an actual word.
        String visible = DIRECTIONAL_MARKS.matcher(text).replaceAll("");
        String lowercase = Normalizer.normalize(visible, Normalizer.Form.NFKC).toLowerCase(Locale.ROOT);
        return SEPARATORS.matcher(lowercase).replaceAll(" ").trim();
    }

    private static String fold(String text) {
        // If a translated label contains Latin accents, both café and cafe work.
        // Leave accents in other scripts alone; in particular, й must remain distinct from и.
        String decomposed = Normalizer.normalize(text, Normalizer.Form.NFD);
        String unaccentedLatin = LATIN_ACCENTS.matcher(decomposed).replaceAll("");
        return Normalizer.normalize(unaccentedLatin, Normalizer.Form.NFC).replace('ё', 'е');
    }

    boolean isEmpty() {
        return !tooLong && query.isEmpty();
    }

    boolean isTooLong() {
        return tooLong;
    }

    // Only try a simple typo after the *entire* normal result set is empty.
    // No approximate matches on short fragments, mixed scripts, digits or paths.
    boolean maySuggest() {
        return !tooLong && SUGGESTIBLE.matcher(query).matches();
    }

    String similarWord(String[] words) {
        for (String word : words) {
            if (word.length() >= 5 && Math.abs(query.length() - word.length()) <= 1 && oneEdit(word)
                    && SUGGESTIBLE.matcher(word).matches()) return word;
        }
        return null;
    }

    // One insertion, deletion, substitution or adjacent transposition. Both
    // words must use the same alphabet, so indices count complete letters.
    private boolean oneEdit(String word) {
        if ((query.charAt(0) >= 'а') != (word.charAt(0) >= 'а')) return false;
        int n = Math.min(query.length(), word.length());
        int i = 0;
        while (i < n && query.charAt(i) == word.charAt(i)) i++;
        if (word.length() > n) return query.regionMatches(i, word, i + 1, n - i);
        if (query.length() > n) return query.regionMatches(i + 1, word, i, n - i);
        if (i == n) return false;
        return query.regionMatches(i + 1, word, i + 1, n - i - 1)
                || i + 1 < n && query.charAt(i) == word.charAt(i + 1) && query.charAt(i + 1) == word.charAt(i)
                && query.regionMatches(i + 2, word, i + 2, n - i - 2);
    }

    int rank(String title, String path, boolean section) {
        return rank(title, path, section, "");
    }

    int rank(String title, String path, boolean section, String aliases) {
        return rank(new Target(title, path, section, aliases));
    }

    int rank(Target target) {
        int direct = rankOriginal(target);
        if (direct != NO_MATCH) return direct;
        // Don't erase punctuation that may be literal or a Russian letter typed on QWERTY.
        if (unpunctuated != null) {
            int plain = unpunctuated.rankOriginal(target);
            if (plain != NO_MATCH) return PUNCTUATION_OFFSET + plain;
        }
        // A Latin spelling is a fallback, never a reason to reorder existing hits.
        return (unpunctuated != null ? unpunctuated : this).rankTransliterated(target);
    }

    private int rankTransliterated(Target target) {
        if (latinPrefixes == null || target.latinLabel == null && target.latinPath == null && target.latinAliases == null) {
            return NO_MATCH;
        }
        boolean inTitle = false;
        boolean needsPath = false;
        boolean usedAlias = false;
        for (int i = 0; i < words.length; i++) {
            String word = words[i];
            String prefix = latinPrefixes[i];
            if (target.label.contains(word) || includes(target.latinLabel, prefix)) {
                inTitle = true;
            } else if (target.context.contains(word) || includes(target.latinPath, prefix)) {
                needsPath = true;
            } else if (isAlias(target, word) || includes(target.latinAliases, prefix)) {
                usedAlias = true;
            } else {
                return NO_MATCH;
            }
        }
        if (usedAlias) return TRANSLIT_OFFSET + ALIAS_OFFSET;
        if (!inTitle) return target.section ? TRANSLIT_OFFSET + 3 : NO_MATCH;
        return TRANSLIT_OFFSET + (needsPath ? 2 : 1);
    }

    private static boolean includes(String index, String prefix) {
        return index != null && prefix != null && index.contains(prefix);
    }

    private int rankOriginal(Target target) {
        if (tooLong) return NO_MATCH;
        if (query.isEmpty()) return target.section ? 0 : NO_MATCH;
        if (query.equals(target.label)) return 0;

        int rank = rankLabels(target, false);
        if (rank != NO_MATCH) return rank;
        // A literal title or path wins over the other keyboard layout and curated keywords.
        rank = rankLabels(target, true);
        if (rank != NO_MATCH) {
            boolean exactAlternative = words.length == 1 && target.label.equals(alternatives[0]);
            return LAYOUT_OFFSET + (exactAlternative ? 0 : rank);
        }
        if (target.aliases.length == 0) return NO_MATCH;
        if (matchesAliases(target, false)) return ALIAS_OFFSET;
        return matchesAliases(target, true) ? ALIAS_OFFSET + LAYOUT_OFFSET : NO_MATCH;
    }

    private int rankLabels(Target target, boolean allowOtherLayout) {
        boolean inTitle = false;
        boolean needsPath = false;
        for (int i = 0; i < words.length; i++) {
            String word = words[i];
            String alternate = allowOtherLayout ? alternatives[i] : null;
            if (target.label.contains(word) || alternate != null && target.label.contains(alternate)) {
                inTitle = true;
            } else if (target.context.contains(word) || alternate != null && target.context.contains(alternate)) {
                needsPath = true;
            } else {
                return NO_MATCH;
            }
        }
        // Matching only a category should show its sections once, rather than every control.
        if (!inTitle) return target.section ? 3 : NO_MATCH;
        return needsPath ? 2 : 1;
    }

    private boolean matchesAliases(Target target, boolean allowOtherLayout) {
        boolean usedAlias = false;
        for (int i = 0; i < words.length; i++) {
            String word = words[i];
            String alternate = allowOtherLayout ? alternatives[i] : null;
            if (target.label.contains(word) || target.context.contains(word)
                    || alternate != null && (target.label.contains(alternate) || target.context.contains(alternate))) {
                continue;
            }
            if (isAlias(target, word) || alternate != null && isAlias(target, alternate)) {
                usedAlias = true;
            } else {
                return false;
            }
        }
        return usedAlias;
    }

    private static boolean isAlias(Target target, String word) {
        // Prefixes are helpful while typing, but short fragments should not flood the list.
        for (String alias : target.aliases) {
            if (word.length() >= 3 && alias.startsWith(word) || word.length() == 2 && alias.equals(word)) return true;
        }
        return false;
    }
}
