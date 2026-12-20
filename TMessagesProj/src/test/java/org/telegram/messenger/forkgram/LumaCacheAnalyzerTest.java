package org.telegram.messenger.forkgram;

import org.junit.Test;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.util.List;

import static org.junit.Assert.*;

public class LumaCacheAnalyzerTest {
    @Test
    public void classifiesCommonMediaTypesAndProtectsDatabases() {
        assertEquals(LumaCacheAnalyzer.Category.VIDEO, LumaCacheAnalyzer.classifyFile("clip.MP4", ""));
        assertEquals(LumaCacheAnalyzer.Category.PHOTO, LumaCacheAnalyzer.classifyFile("pic.webp", ""));
        assertEquals(LumaCacheAnalyzer.Category.AUDIO, LumaCacheAnalyzer.classifyFile("voice.ogg", ""));
        assertEquals(LumaCacheAnalyzer.Category.STICKERS, LumaCacheAnalyzer.classifyFile("pack.tgs", ""));
        assertEquals(LumaCacheAnalyzer.Category.DOCUMENT, LumaCacheAnalyzer.classifyFile("report.pdf", ""));
        assertEquals(LumaCacheAnalyzer.Category.VIDEO, LumaCacheAnalyzer.classifyFile("blob", "Telegram Video"));

        assertTrue(LumaCacheAnalyzer.isProtectedFileName("cache4.db"));
        assertTrue(LumaCacheAnalyzer.isProtectedFileName("cache4.db-wal"));
        assertTrue(LumaCacheAnalyzer.isProtectedFileName("tgnet.dat"));
        assertTrue(LumaCacheAnalyzer.isProtectedFileName("userconfing.xml"));
        assertTrue(LumaCacheAnalyzer.isProtectedFileName(".nomedia"));
        assertFalse(LumaCacheAnalyzer.isProtectedFileName("video_123.mp4"));

        assertEquals("0 B", LumaCacheAnalyzer.formatBytes(0));
        assertEquals("512 B", LumaCacheAnalyzer.formatBytes(512));
        assertEquals("2 KB", LumaCacheAnalyzer.formatBytes(2048));
        assertEquals("1.5 MB", LumaCacheAnalyzer.formatBytes(1572864));
        assertEquals("2.00 GB", LumaCacheAnalyzer.formatBytes(2L * 1024 * 1024 * 1024));
    }

    @Test
    public void scansAndDeletesOnlyInsideAllowedRoots() throws IOException {
        File root = Files.createTempDirectory("luma-cache-test").toFile();
        File outside = Files.createTempDirectory("luma-outside-test").toFile();
        try {
            File video = new File(root, "movie.mp4");
            File db = new File(root, "cache4.db");
            File photo = new File(root, "shot.jpg");
            File accountDir = new File(root, "account1");
            assertTrue(accountDir.mkdir());
            File accountFile = new File(accountDir, "big.mp4");
            File externalFile = new File(outside, "keep.mp4");

            Files.write(video.toPath(), new byte[4096]);
            Files.write(db.toPath(), new byte[8192]);
            Files.write(photo.toPath(), new byte[1024]);
            Files.write(accountFile.toPath(), new byte[16384]);
            Files.write(externalFile.toPath(), new byte[2048]);

            LumaCacheAnalyzer.ScanResult result = LumaCacheAnalyzer.scanRoots(List.of(root));
            assertEquals(5120L, result.totalBytes());
            assertEquals(2, result.totalFiles());
            assertEquals("movie.mp4", result.largestFiles().get(0).name());

            assertFalse(LumaCacheAnalyzer.deleteSafely(db, List.of(root)));
            assertFalse(LumaCacheAnalyzer.deleteSafely(externalFile, List.of(root)));
            assertTrue(db.exists());
            assertTrue(externalFile.exists());

            long freed = LumaCacheAnalyzer.deleteCategory(LumaCacheAnalyzer.Category.VIDEO, List.of(root));
            assertEquals(4096L, freed);
            assertFalse(video.exists());
            assertTrue(photo.exists());
            assertTrue(db.exists());
            assertTrue(accountFile.exists());
        } finally {
            deleteTree(root);
            deleteTree(outside);
        }
    }

    private static void deleteTree(File f) {
        if (f.isDirectory()) {
            File[] children = f.listFiles();
            if (children != null) for (File c : children) deleteTree(c);
        }
        f.delete();
    }
}
