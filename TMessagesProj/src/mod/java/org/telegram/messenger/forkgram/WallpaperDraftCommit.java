package org.telegram.messenger.forkgram;

import java.io.File;
import java.io.IOException;

/** Promotes an already staged draft in the same private directory as the saved media. */
final class WallpaperDraftCommit {
    private WallpaperDraftCommit() {}

    static boolean replace(File draft, File saved) {
        if (draft == null || saved == null) return false;
        File source = draft.getAbsoluteFile();
        File target = saved.getAbsoluteFile();
        File parent = source.getParentFile();
        File targetParent = target.getParentFile();
        if (parent == null || targetParent == null || target.isDirectory()) {
            return false;
        }
        try {
            if (!parent.getCanonicalFile().equals(targetParent.getCanonicalFile())
                    || source.getCanonicalFile().equals(target.getCanonicalFile())) {
                return false;
            }
        } catch (IOException ignored) {
            return false;
        }
        // Android's same-directory rename replaces the target without deleting it first.
        return source.isFile() && source.length() > 0 && source.renameTo(target);
    }
}
