package org.telegram.messenger.forkgram;

import java.io.File;

/** Promotes an already staged draft in the same private directory as the saved media. */
final class WallpaperDraftCommit {
    private WallpaperDraftCommit() {}

    static boolean replace(File draft, File saved) {
        File source = draft.getAbsoluteFile();
        File target = saved.getAbsoluteFile();
        File parent = source.getParentFile();
        if (parent == null || !parent.equals(target.getParentFile()) || source.equals(target)) {
            return false;
        }
        // Android's same-directory rename replaces the target without deleting it first.
        return source.isFile() && source.length() > 0 && source.renameTo(target);
    }
}
