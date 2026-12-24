package org.telegram.messenger.forkgram;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;

/** Policy for an already reviewed set of local sorter candidates. */
final class SorterFolderPlan {
    private SorterFolderPlan() {}

    static ArrayList<Long> mergeWithinLimit(List<Long> existing, List<Long> added, int max) {
        if (max < 1 || added == null || added.isEmpty()) return null;
        LinkedHashSet<Long> result = new LinkedHashSet<>();
        if (existing != null) {
            for (Long id : existing) {
                if (id != null) result.add(id);
            }
        }
        int addedCount = 0;
        for (Long id : added) {
            if (id != null) {
                result.add(id);
                addedCount++;
            }
        }
        if (addedCount == 0) return null;
        return result.size() <= max ? new ArrayList<>(result) : null;
    }

    static String stamp(String name, int color, int flags, List<Long> included, List<Long> excluded, boolean pinned) {
        String namePart = name == null ? "null:" : name.length() + ":" + name;
        return namePart + ":" + color + ":" + flags + ":" + pinned
                + ":" + sorted(included) + ":" + sorted(excluded);
    }

    private static List<Long> sorted(List<Long> input) {
        if (input == null || input.isEmpty()) return Collections.emptyList();
        ArrayList<Long> copy = new ArrayList<>(input.size());
        for (Long id : input) {
            if (id != null) copy.add(id);
        }
        Collections.sort(copy);
        return copy;
    }
}
