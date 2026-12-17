package org.telegram.ui;

import java.util.Locale;
import java.util.regex.Pattern;

final class StudioSearchQuery {
    private static final Pattern SPACES = Pattern.compile("[\\s\\p{Z}]+");
    private static final Pattern QWERTY = Pattern.compile("[a-z`\\[\\];',.~{}:\"<>]{3,}");
    private static final Pattern CYRILLIC = Pattern.compile("[а-яё]{3,}");
    private static final int OTHER_LAYOUT_PENALTY = 4;

    private final String query;
    private final String[] words;
    private final String[] alternatives;

    StudioSearchQuery(String input) {
        String text = SPACES.matcher(input.toLowerCase(Locale.ROOT)).replaceAll(" ").trim();
        query = normalize(text);
        words = text.split(" ");
        alternatives = new String[words.length];
        // Convert once per word, not per result. Keep short fragments and mixed scripts literal.
        for (int i = 0; i < words.length; i++) {
            String word = words[i];
            if (QWERTY.matcher(word).matches()) {
                alternatives[i] = normalize(MessageTextTools.keyboard(word, true));
            } else if (CYRILLIC.matcher(word).matches()) {
                alternatives[i] = MessageTextTools.keyboard(word, false);
            }
            words[i] = normalize(word);
        }
    }

    private static String normalize(String text) {
        return text.toLowerCase(Locale.ROOT).replace('ё', 'е');
    }

    // Lower ranks come first. Matching only a category should show its sections once,
    // instead of listing every control in them.
    int rank(String title, String path, boolean section) {
        if (query.isEmpty()) return section ? 0 : -1;
        String label = normalize(title);
        if (label.equals(query)) return 0;
        String context = normalize(path);
        boolean inTitle = false;
        boolean needsPath = false;
        int penalty = 0;
        for (int i = 0; i < words.length; i++) {
            if (label.contains(words[i])) {
                inTitle = true;
            } else if (context.contains(words[i])) {
                needsPath = true;
            } else if (alternatives[i] != null && label.contains(alternatives[i])) {
                inTitle = true;
                penalty = OTHER_LAYOUT_PENALTY;
            } else if (alternatives[i] != null && context.contains(alternatives[i])) {
                needsPath = true;
                penalty = OTHER_LAYOUT_PENALTY;
            } else {
                return -1;
            }
        }
        // Every literal match precedes guesses based on the other keyboard layout.
        if (!inTitle) return section ? penalty + 3 : -1;
        if (words.length == 1 && label.equals(alternatives[0])) return penalty;
        return penalty + (needsPath ? 2 : 1);
    }
}
