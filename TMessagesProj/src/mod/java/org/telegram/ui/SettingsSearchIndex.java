package org.telegram.ui;

import java.util.ArrayList;
import java.util.Collections;

/** Search only localized labels and paths, never the current values of settings. */
final class SettingsSearchIndex {
    /** Scoped to the current settings view. Only view IDs survive closing the search field. */
    static final class Recents {
        private static final int LIMIT = 3;
        private final ArrayList<Integer> ids = new ArrayList<>(LIMIT);
        private final String label;

        Recents(String label) {
            this.label = label;
        }

        private void remember(int id) {
            ids.remove(Integer.valueOf(id));
            if (ids.size() == LIMIT) ids.remove(LIMIT - 1);
            ids.add(0, id);
        }
    }

    static final class Result {
        final String title;
        final String path;
        final String displayNote;
        final String suggestion;
        final int id;
        private final StudioSearchQuery.Target target;
        private final Runnable reveal;
        private int rank;
        private Result shortcut;

        Result(int id, String title, String path, boolean section, String aliases, String displayNote, Runnable reveal) {
            this.title = title;
            this.path = path;
            this.displayNote = displayNote;
            suggestion = null;
            this.id = id;
            target = new StudioSearchQuery.Target(title, path, section, aliases);
            this.reveal = reveal;
        }

        // A correction must have a fresh binding. A queued tap on an older
        // suggestion must not open even a same-id row under a new query.
        private Result(Result source, String suggestion, int rank) {
            title = source.title;
            path = source.path;
            displayNote = source.displayNote;
            id = source.id;
            target = source.target;
            reveal = source.reveal;
            this.suggestion = suggestion;
            this.rank = rank;
        }
    }

    private final ArrayList<Result> index = new ArrayList<>();
    private final ArrayList<Result> matches = new ArrayList<>();
    private final Recents recents;
    private boolean hasQuery;
    private boolean queryTooLong;

    SettingsSearchIndex() {
        this(null);
    }

    SettingsSearchIndex(Recents recents) {
        this.recents = recents;
    }

    void add(String title, String path, boolean section, Runnable reveal) {
        add(title, path, section, "", reveal);
    }

    void add(String title, String path, boolean section, String aliases, Runnable reveal) {
        add(title, path, section, aliases, "", reveal);
    }

    // A visibility change in another window invalidates rows and delayed selections, not the user's query or recents.
    void clearEntries() {
        index.clear();
        matches.clear();
    }

    void add(String title, String path, boolean section, String aliases, String displayNote, Runnable reveal) {
        index.add(new Result(index.size(), title, path, section, aliases, displayNote, reveal));
    }

    // Mod settings have one level of controls, unlike the nested studio. A category
    // query should list the controls in that category, not an empty heading.
    void addSetting(String title, String tab, String group, Runnable reveal) {
        addSetting(title, tab, group, "", reveal);
    }

    void addSetting(String title, String tab, String group, String aliases, Runnable reveal) {
        addSetting(0, title, tab, group, aliases, reveal);
    }

    void addSetting(int viewId, String title, String tab, String group, String aliases, Runnable reveal) {
        String safeTab = tab == null ? "" : tab;
        String safeGroup = group == null ? "" : group;
        String path = safeGroup.isEmpty() || safeTab.equalsIgnoreCase(safeGroup)
                ? safeTab
                : (safeTab.isEmpty() ? safeGroup : safeTab + " · " + safeGroup);
        if (recents == null || viewId <= 0 || reveal == null) {
            add(title, path, true, aliases, reveal);
            return;
        }
        Runnable visit = () -> {
            recents.remember(viewId);
            reveal.run();
        };
        Result row = new Result(index.size(), title, path, true, aliases, "", visit);
        int slot = recents.ids.indexOf(viewId);
        if (slot >= 0) {
            // A distinct binding also invalidates a delayed tap if the recent badge disappears.
            row.shortcut = new Result(row.id, title, path, true, aliases, recents.label, visit);
            row.shortcut.rank = slot;
        }
        index.add(row);
    }

    void search(CharSequence text) {
        StudioSearchQuery query = new StudioSearchQuery(text);
        hasQuery = !query.isEmpty();
        queryTooLong = query.isTooLong();
        matches.clear();
        for (Result result : index) {
            if (!hasQuery && result.shortcut != null) {
                matches.add(result.shortcut);
                continue;
            }
            result.rank = query.rank(result.target);
            if (result.rank < 0) continue;
            if (!hasQuery && recents != null) result.rank += Recents.LIMIT;
            matches.add(result);
        }
        if (matches.isEmpty() && query.maySuggest()) {
            for (Result row : index) {
                String word = query.similarWord(row.target.labelWords());
                if (word != null) {
                    matches.add(new Result(row, word, row.target.label.equals(word) ? 0 : 1));
                } else {
                    word = query.similarWord(row.target.aliases);
                    if (word != null) matches.add(new Result(row, word, 2));
                }
            }
        }
        Collections.sort(matches, (left, right) -> Integer.compare(left.rank, right.rank));
    }

    boolean isQueryTooLong() {
        return queryTooLong;
    }

    int size() {
        return matches.size();
    }

    Result get(int position) {
        return matches.get(position);
    }

    boolean submit() {
        return hasQuery && matches.size() == 1 && matches.get(0).suggestion == null && select(0, matches.get(0));
    }

    boolean select(int position, Result bound) {
        // A key or accessibility action can reach a row before a pending data rebind.
        if (position < 0 || position >= size() || bound == null || get(position) != bound || bound.reveal == null) {
            return false;
        }
        bound.reveal.run();
        return true;
    }
}
