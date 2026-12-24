package org.telegram.messenger.forkgram;

import java.io.File;
import java.io.IOException;
import java.util.Iterator;
import java.util.LinkedHashSet;
import java.util.Set;

/** Count and remove the same files, without following links or touching drafts. */
public final class TemporaryCache {
    private final Set<File> folders = new LinkedHashSet<>();

    public TemporaryCache(File... candidates) {
        if (candidates == null) return;
        for (File folder : candidates) {
            if (folder == null || !folder.isAbsolute() || folder.getParentFile() == null) continue;
            try {
                File root = new File(folder.getParentFile().getCanonicalFile(), folder.getName());
                if (root.isDirectory() && root.equals(root.getCanonicalFile())) {
                    // Telegram's media cache usually points to one of the Android caches.
                    addUniqueRoot(root);
                }
            } catch (IOException | SecurityException ignored) {
                // Storage may have been unmounted.
            }
        }
    }

    private void addUniqueRoot(File root) {
        Iterator<File> it = folders.iterator();
        while (it.hasNext()) {
            File existing = it.next();
            if (isSameOrAncestor(existing, root)) return;
            if (isSameOrAncestor(root, existing)) it.remove();
        }
        folders.add(root);
    }

    private static boolean isSameOrAncestor(File ancestor, File candidate) {
        String a = ancestor.getPath();
        String b = candidate.getPath();
        if (a.equals(b)) return true;
        return a.endsWith(File.separator) ? b.startsWith(a) : b.startsWith(a + File.separator);
    }

    public long size() {
        return visit(false);
    }

    public long clear() {
        return visit(true);
    }

    private long visit(boolean clear) {
        long bytes = 0;
        for (File folder : folders) {
            bytes += visit(folder, clear);
        }
        return bytes;
    }

    private long visit(File folder, boolean clear) {
        long bytes = 0;
        try {
            if (!folder.equals(folder.getCanonicalFile())) return 0;
            File[] files = folder.listFiles();
            if (files == null) return 0;
            for (File file : files) {
                String name = file.getName();
                if ("drafts".equals(name) || ".nomedia".equals(name)) continue;
                if (file.isDirectory()) {
                    bytes += visit(file, clear);
                } else if (file.isFile() && file.equals(file.getCanonicalFile())) {
                    long length = file.length();
                    if (!clear || file.delete()) bytes += length;
                }
            }
        } catch (IOException | SecurityException ignored) {
            // Only report the files we could actually inspect or remove.
        }
        return bytes;
    }
}
