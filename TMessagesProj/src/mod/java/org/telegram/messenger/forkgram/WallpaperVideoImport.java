package org.telegram.messenger.forkgram;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.Enumeration;
import java.util.Locale;
import java.util.zip.CRC32;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/** The same video limit applies to a picked file and a loop embedded in a wallpaper APK. */
final class WallpaperVideoImport {
    static final long MAX_BYTES = 120L * 1024L * 1024L;

    private WallpaperVideoImport() {}

    static ZipEntry select(Enumeration<? extends ZipEntry> entries) throws IOException {
        if (entries == null) return null;
        ZipEntry best = null;
        boolean oversized = false;
        while (entries.hasMoreElements()) {
            ZipEntry entry = entries.nextElement();
            if (entry == null) continue;
            long size = entry.getSize();
            String rawName = entry.getName();
            if (entry.isDirectory() || rawName == null || size <= 60_000L) continue;
            String name = rawName.toLowerCase(Locale.US);
            if (!(name.endsWith(".mp4") || name.endsWith(".webm") || name.endsWith(".mkv")
                    || name.endsWith(".m4v") || name.endsWith(".mov"))) continue;
            if (size > MAX_BYTES) {
                oversized = true;
            } else if (best == null || size > best.getSize()) {
                best = entry;
            }
        }
        // An oversized loop must not turn a video import into an APK installation prompt.
        if (best == null && oversized) throw new IOException("Wallpaper video exceeds limit");
        return best;
    }

    static void extract(ZipFile zip, ZipEntry entry, File draft) throws IOException {
        if (zip == null || entry == null || draft == null) {
            throw new IOException("Missing wallpaper video input");
        }
        long remaining = entry.getSize();
        if (remaining <= 0 || remaining > MAX_BYTES) {
            throw new IOException("Invalid wallpaper video size");
        }
        if (entry.getCrc() < 0) {
            throw new IOException("Missing wallpaper video checksum");
        }
        File target = draft.getAbsoluteFile();
        File parent = target.getParentFile();
        if (parent == null || target.isDirectory() || (!parent.isDirectory() && !parent.mkdirs() && !parent.isDirectory())) {
            throw new IOException("Cannot replace wallpaper draft");
        }

        // Stage beside the draft so a failed copy never truncates the previous selection.
        File part = File.createTempFile("lw_video_", ".part", parent);
        try {
            CRC32 crc = new CRC32();
            try (InputStream in = zip.getInputStream(entry)) {
                if (in == null) throw new IOException("Missing wallpaper video");
                try (FileOutputStream out = new FileOutputStream(part)) {
                    byte[] buffer = new byte[32768];
                    int count;
                    while ((count = in.read(buffer)) != -1) {
                        if (count == 0 || count > remaining) {
                            throw new IOException("Wallpaper video exceeds declared size");
                        }
                        remaining -= count;
                        crc.update(buffer, 0, count);
                        out.write(buffer, 0, count);
                    }
                }
            }
            if (remaining != 0 || crc.getValue() != entry.getCrc()) {
                throw new IOException("Incomplete or corrupt wallpaper video");
            }
            if (!part.renameTo(target)) {
                throw new IOException("Cannot replace wallpaper draft");
            }
        } finally {
            if (part.exists()) part.delete();
        }
    }
}
