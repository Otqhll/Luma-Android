package org.telegram.messenger.forkgram;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.List;
import java.util.Locale;

/** Pure-Java safe cache analyzer that never touches Telegram databases or account files. */
public final class LumaCacheAnalyzer {
    public enum Category { VIDEO, PHOTO, AUDIO, STICKERS, DOCUMENT, OTHER }

    public record FileEntry(File file, String name, Category category, long bytes) {}

    public record CategorySummary(Category category, long bytes, int fileCount) {}

    public record ScanResult(
            long totalBytes,
            int totalFiles,
            EnumMap<Category, CategorySummary> categories,
            List<FileEntry> largestFiles
    ) {}

    private static final int MAX_DEPTH = 4;
    private static final int MAX_FILES = 25000;
    private static final int MAX_LARGEST = 25;

    private LumaCacheAnalyzer() {}

    public static Category classifyFile(String fileName, String dirHint) {
        String name = fileName == null ? "" : fileName.toLowerCase(Locale.ROOT);
        String dir = dirHint == null ? "" : dirHint.toLowerCase(Locale.ROOT);
        if (endsWithAny(name, ".mp4", ".mov", ".mkv", ".webm", ".3gp", ".avi")) return Category.VIDEO;
        if (endsWithAny(name, ".jpg", ".jpeg", ".png", ".webp", ".heic", ".heif", ".bmp")) return Category.PHOTO;
        if (endsWithAny(name, ".ogg", ".opus", ".mp3", ".m4a", ".aac", ".flac", ".wav")) return Category.AUDIO;
        if (endsWithAny(name, ".tgs", ".gif", ".lottie")) return Category.STICKERS;
        if (endsWithAny(name, ".pdf", ".zip", ".rar", ".7z", ".apk", ".doc", ".docx", ".xls", ".xlsx", ".txt", ".csv")) {
            return Category.DOCUMENT;
        }
        if (dir.contains("video")) return Category.VIDEO;
        if (dir.contains("image") || dir.contains("photo")) return Category.PHOTO;
        if (dir.contains("audio") || dir.contains("voice")) return Category.AUDIO;
        if (dir.contains("sticker")) return Category.STICKERS;
        if (dir.contains("doc")) return Category.DOCUMENT;
        return Category.OTHER;
    }

    /** Rejects database, auth and account metadata filenames regardless of location. */
    public static boolean isProtectedFileName(String name) {
        if (name == null || name.isEmpty()) return true;
        String lower = name.toLowerCase(Locale.ROOT);
        return lower.equals(".nomedia")
                || lower.endsWith(".db")
                || lower.endsWith(".db-journal")
                || lower.endsWith(".db-wal")
                || lower.endsWith(".db-shm")
                || lower.endsWith(".sqlite")
                || lower.startsWith("tgnet")
                || lower.startsWith("userconf")
                || lower.startsWith("cache4")
                || lower.contains("shared_prefs");
    }

    public static ScanResult scanRoots(Collection<File> roots) {
        long[] bytes = new long[Category.values().length];
        int[] counts = new int[Category.values().length];
        ArrayList<FileEntry> top = new ArrayList<>();
        int[] visited = {0};
        long totalBytes = 0L;
        int totalFiles = 0;

        if (roots != null) {
            for (File root : roots) {
                if (root == null || !root.isDirectory()) continue;
                try {
                    String rootCanonical = root.getCanonicalPath();
                    walk(root, rootCanonical, 0, bytes, counts, top, visited);
                } catch (IOException ignored) {
                    // Skip unreadable directories cleanly.
                }
            }
        }
        EnumMap<Category, CategorySummary> map = new EnumMap<>(Category.class);
        for (Category c : Category.values()) {
            long b = bytes[c.ordinal()];
            int cnt = counts[c.ordinal()];
            totalBytes += b;
            totalFiles += cnt;
            map.put(c, new CategorySummary(c, b, cnt));
        }
        top.sort(Comparator.comparingLong(FileEntry::bytes).reversed());
        if (top.size() > MAX_LARGEST) top.subList(MAX_LARGEST, top.size()).clear();
        return new ScanResult(totalBytes, totalFiles, map, top);
    }

    private static void walk(File dir, String rootCanonical, int depth, long[] bytes, int[] counts,
                             ArrayList<FileEntry> top, int[] visited) {
        if (depth > MAX_DEPTH || visited[0] >= MAX_FILES) return;
        File[] children = dir.listFiles();
        if (children == null) return;
        String dirName = dir.getName();
        for (File child : children) {
            if (visited[0] >= MAX_FILES) return;
            try {
                if (Files.isSymbolicLink(child.toPath())) continue;
                String canonical = child.getCanonicalPath();
                if (!isInside(canonical, rootCanonical)) continue;
            } catch (IOException ignored) {
                continue;
            }
            if (child.isDirectory()) {
                if (child.getName().toLowerCase(Locale.ROOT).startsWith("account")) continue;
                walk(child, rootCanonical, depth + 1, bytes, counts, top, visited);
            } else if (child.isFile()) {
                if (isProtectedFileName(child.getName())) continue;
                long size = Math.max(0L, child.length());
                if (size == 0L) continue;
                Category cat = classifyFile(child.getName(), dirName);
                bytes[cat.ordinal()] += size;
                counts[cat.ordinal()]++;
                visited[0]++;
                insertTop(top, new FileEntry(child, child.getName(), cat, size));
            }
        }
    }

    private static void insertTop(ArrayList<FileEntry> top, FileEntry entry) {
        if (top.size() < MAX_LARGEST * 2) {
            top.add(entry);
            return;
        }
        int minIdx = 0;
        long minBytes = top.get(0).bytes;
        for (int i = 1; i < top.size(); i++) {
            long b = top.get(i).bytes;
            if (b < minBytes) {
                minBytes = b;
                minIdx = i;
            }
        }
        if (entry.bytes > minBytes) top.set(minIdx, entry);
    }

    /** Deletes a single file only if it resolves strictly inside one of the allowed cache roots. */
    public static boolean deleteSafely(File target, Collection<File> allowedRoots) {
        if (target == null || !target.isFile() || isProtectedFileName(target.getName())) return false;
        if (allowedRoots == null || allowedRoots.isEmpty()) return false;
        try {
            if (Files.isSymbolicLink(target.toPath())) return false;
            String canonicalTarget = target.getCanonicalPath();
            boolean allowed = false;
            for (File root : allowedRoots) {
                if (root == null) continue;
                if (isInside(canonicalTarget, root.getCanonicalPath())) {
                    allowed = true;
                    break;
                }
            }
            return allowed && target.delete();
        } catch (IOException | SecurityException ignored) {
            return false;
        }
    }

    /** Deletes all non-protected files belonging to a category inside allowed cache roots, returning freed bytes. */
    public static long deleteCategory(Category category, Collection<File> allowedRoots) {
        if (category == null || allowedRoots == null) return 0L;
        long freed = 0L;
        int[] visited = {0};
        for (File root : allowedRoots) {
            if (root == null || !root.isDirectory()) continue;
            try {
                freed += deleteCategoryWalk(root, root.getCanonicalPath(), 0, category, allowedRoots, visited);
            } catch (IOException ignored) {
                // Skip unreadable roots.
            }
        }
        return freed;
    }

    private static long deleteCategoryWalk(File dir, String rootCanonical, int depth, Category targetCategory,
                                           Collection<File> allowedRoots, int[] visited) {
        if (depth > MAX_DEPTH || visited[0] >= MAX_FILES) return 0L;
        File[] children = dir.listFiles();
        if (children == null) return 0L;
        long freed = 0L;
        String dirName = dir.getName();
        for (File child : children) {
            if (visited[0] >= MAX_FILES) break;
            try {
                if (Files.isSymbolicLink(child.toPath())) continue;
                if (!isInside(child.getCanonicalPath(), rootCanonical)) continue;
            } catch (IOException ignored) {
                continue;
            }
            if (child.isDirectory()) {
                if (child.getName().toLowerCase(Locale.ROOT).startsWith("account")) continue;
                freed += deleteCategoryWalk(child, rootCanonical, depth + 1, targetCategory, allowedRoots, visited);
            } else if (child.isFile() && !isProtectedFileName(child.getName())) {
                visited[0]++;
                if (classifyFile(child.getName(), dirName) == targetCategory) {
                    long len = Math.max(0L, child.length());
                    if (deleteSafely(child, allowedRoots)) freed += len;
                }
            }
        }
        return freed;
    }

    public static String formatBytes(long bytes) {
        if (bytes <= 0L) return "0 B";
        if (bytes < 1024L) return bytes + " B";
        double kb = bytes / 1024.0;
        if (kb < 1024.0) return String.format(Locale.US, "%.0f KB", kb);
        double mb = kb / 1024.0;
        if (mb < 1024.0) return String.format(Locale.US, "%.1f MB", mb);
        return String.format(Locale.US, "%.2f GB", mb / 1024.0);
    }

    private static boolean isInside(String childCanonical, String rootCanonical) {
        String prefix = rootCanonical.endsWith(File.separator) ? rootCanonical : rootCanonical + File.separator;
        return childCanonical.startsWith(prefix);
    }

    private static boolean endsWithAny(String name, String... suffixes) {
        for (String s : suffixes) {
            if (name.endsWith(s)) return true;
        }
        return false;
    }
}
