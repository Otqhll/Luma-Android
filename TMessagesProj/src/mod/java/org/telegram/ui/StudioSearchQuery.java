package org.telegram.ui;

import java.util.Locale;

final class StudioSearchQuery {
    private final String query;
    private final String[] words;

    StudioSearchQuery(String input) {
        query = normalize(input).trim();
        words = query.split("\\s+");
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
        for (String word : words) {
            if (label.contains(word)) {
                inTitle = true;
            } else if (context.contains(word)) {
                needsPath = true;
            } else {
                return -1;
            }
        }
        if (!inTitle) return section ? 3 : -1;
        return needsPath ? 2 : 1;
    }
}
