package org.telegram.messenger.forkgram;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;

/** Policy for an already reviewed set of local sorter candidates. */
final class SorterFolderPlan {
    private SorterFolderPlan() {}

    static ArrayList<Long> mergeWithinLimit(List<Long> existing, List<Long> added, int max) {
        if (max < 1 || added.isEmpty()) return null;
        LinkedHashSet<Long> result = new LinkedHashSet<>();
        if (existing != null) result.addAll(existing);
        result.addAll(added);
        return result.size() <= max ? new ArrayList<>(result) : null;
    }

    static String stamp(String name, int color, int flags, List<Long> included, List<Long> excluded, boolean pinned) {
        return name.length() + ":" + name + ":" + color + ":" + flags + ":" + pinned
                + ":" + sorted(included) + ":" + sorted(excluded);
    }

    private static List<Long> sorted(List<Long> input) {
        if (input == null || input.isEmpty()) return Collections.emptyList();
        ArrayList<Long> copy = new ArrayList<>(input);
        Collections.sort(copy);
        return copy;
    }
}
