package org.telegram.ui;

import java.util.ArrayList;
import java.util.Collections;

/** Search only localized labels and paths, never the current values of settings. */
final class SettingsSearchIndex {
    static final class Result {
        final String title;
        final String path;
        final boolean section;
        final Runnable reveal;
        private int rank;

        Result(String title, String path, boolean section, Runnable reveal) {
            this.title = title;
            this.path = path;
            this.section = section;
            this.reveal = reveal;
        }
    }

    private final ArrayList<Result> index = new ArrayList<>();
    private final ArrayList<Result> matches = new ArrayList<>();

    void add(String title, String path, boolean section, Runnable reveal) {
        index.add(new Result(title, path, section, reveal));
    }

    // Mod settings have one level of controls, unlike the nested studio. A category
    // query should list the controls in that category, not an empty heading.
    void addSetting(String title, String tab, String group, Runnable reveal) {
        add(title, tab.equalsIgnoreCase(group) ? tab : tab + " · " + group, true, reveal);
    }

    void search(String text) {
        StudioSearchQuery query = new StudioSearchQuery(text);
        matches.clear();
        for (Result result : index) {
            result.rank = query.rank(result.title, result.path, result.section);
            if (result.rank >= 0) matches.add(result);
        }
        Collections.sort(matches, (left, right) -> Integer.compare(left.rank, right.rank));
    }

    int size() {
        return matches.size();
    }

    Result get(int position) {
        return matches.get(position);
    }

    void submit() {
        if (matches.size() == 1) matches.get(0).reveal.run();
    }
}
