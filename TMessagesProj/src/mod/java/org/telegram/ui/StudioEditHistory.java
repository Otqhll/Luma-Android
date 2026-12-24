package org.telegram.ui;

import java.util.ArrayList;

/** In-memory snapshots of the current editing session. Never includes slot names or media. */
final class StudioEditHistory {
    private static final int MAX_CHANGES = 20;
    private final ArrayList<String> profiles = new ArrayList<>();
    private int cursor = -1;
    private boolean restoring;

    interface Restore {
        boolean apply(String profile);
    }

    boolean canUndo() {
        return cursor > 0;
    }

    boolean canRedo() {
        return cursor + 1 < profiles.size();
    }

    boolean record(String profile) {
        if (restoring || profile == null || profile.length() <= 4) return false;
        if (cursor >= 0 && profile.equals(profiles.get(cursor))) return false;
        profiles.subList(cursor + 1, profiles.size()).clear();
        profiles.add(profile);
        if (profiles.size() > MAX_CHANGES + 1) profiles.remove(0);
        cursor = profiles.size() - 1;
        return true;
    }

    boolean move(boolean redo, Restore restore) {
        if (restore == null || restoring || !(redo ? canRedo() : canUndo())) return false;
        int target = cursor + (redo ? 1 : -1);
        // Import posts synchronous style notifications. They must not become new edits.
        restoring = true;
        try {
            if (!restore.apply(profiles.get(target))) return false;
            cursor = target;
            return true;
        } finally {
            restoring = false;
        }
    }
}
