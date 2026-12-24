package org.telegram.messenger.forkgram;

import org.junit.Assume;
import org.junit.Test;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.util.Arrays;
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
        assertTrue(LumaCacheAnalyzer.isProtectedFileName(".luma"));
        assertTrue(LumaCacheAnalyzer.isProtectedFileName(".luma_undo.json"));
        assertTrue(LumaCacheAnalyzer.isProtectedFileName("index.lock"));
        assertTrue(LumaCacheAnalyzer.isProtectedFileName("exo.lck"));
        assertTrue(LumaCacheAnalyzer.isProtectedFileName("store.sqlite3"));
        assertTrue(LumaCacheAnalyzer.isProtectedFileName("store.sqlite-wal"));
        assertTrue(LumaCacheAnalyzer.isProtectedFileName("."));
        assertTrue(LumaCacheAnalyzer.isProtectedFileName(".."));
        assertTrue(LumaCacheAnalyzer.isProtectedFileName("   "));
        assertTrue(LumaCacheAnalyzer.isProtectedFileName(null));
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

    @Test
    public void deduplicatesNestedAndOverlappingRootsWithoutPrefixCollision() throws IOException {
        File parent = Files.createTempDirectory("luma-nested-test").toFile();
        File root = new File(parent, "cache");
        File sub = new File(root, "sub");
        File sibling = new File(parent, "cache_extra");
        assertTrue(sub.mkdirs());
        assertTrue(sibling.mkdirs());
        try {
            File rootClip = new File(root, "root.mp4");
            File subClip = new File(sub, "sub.mp4");
            File siblingClip = new File(sibling, "extra.mp4");
            Files.write(rootClip.toPath(), new byte[1000]);
            Files.write(subClip.toPath(), new byte[2000]);
            Files.write(siblingClip.toPath(), new byte[3000]);

            List<File> childFirst = Arrays.asList(sub, null, new File(root, "."), root, sibling);
            LumaCacheAnalyzer.ScanResult result = LumaCacheAnalyzer.scanRoots(childFirst);
            assertEquals(6000L, result.totalBytes());
            assertEquals(3, result.totalFiles());
            assertEquals(3, result.largestFiles().size());
            assertEquals(6000L, result.categories().get(LumaCacheAnalyzer.Category.VIDEO).bytes());
            assertEquals(3, result.categories().get(LumaCacheAnalyzer.Category.VIDEO).fileCount());

            List<File> parentFirst = List.of(root, sub, sibling);
            long freed = LumaCacheAnalyzer.deleteCategory(LumaCacheAnalyzer.Category.VIDEO, parentFirst);
            assertEquals(6000L, freed);
            assertFalse(rootClip.exists());
            assertFalse(subClip.exists());
            assertFalse(siblingClip.exists());
        } finally {
            deleteTree(parent);
        }
    }

    @Test
    public void zeroByteFilesAndProtectedMetadataStayUntouchedByCategoryClean() throws IOException {
        File root = Files.createTempDirectory("luma-zero-test").toFile();
        try {
            File emptyVideo = new File(root, "empty.mp4");
            File realVideo = new File(root, "real.mp4");
            File lumaMeta = new File(root, ".luma_state.mp4");
            File lockFile = new File(root, "video.lock");
            Files.write(emptyVideo.toPath(), new byte[0]);
            Files.write(realVideo.toPath(), new byte[2048]);
            Files.write(lumaMeta.toPath(), new byte[512]);
            Files.write(lockFile.toPath(), new byte[256]);

            LumaCacheAnalyzer.ScanResult result = LumaCacheAnalyzer.scanRoots(List.of(root));
            assertEquals(2048L, result.totalBytes());
            assertEquals(1, result.totalFiles());

            long freed = LumaCacheAnalyzer.deleteCategory(LumaCacheAnalyzer.Category.VIDEO, List.of(root));
            assertEquals(2048L, freed);
            assertFalse(realVideo.exists());
            assertTrue(emptyVideo.exists());
            assertTrue(lumaMeta.exists());
            assertTrue(lockFile.exists());

            assertFalse(LumaCacheAnalyzer.deleteSafely(lumaMeta, List.of(root)));
            assertFalse(LumaCacheAnalyzer.deleteSafely(lockFile, List.of(root)));
            assertTrue(LumaCacheAnalyzer.deleteSafely(emptyVideo, List.of(root)));
            assertFalse(emptyVideo.exists());
        } finally {
            deleteTree(root);
        }
    }

    @Test
    public void blocksAccountDirectoriesEvenWhenTargetedDirectly() throws IOException {
        File root = Files.createTempDirectory("luma-account-guard").toFile();
        File accountRoot = new File(root, "account0");
        File nestedAccount = new File(root, "nested/Account2");
        assertTrue(accountRoot.mkdirs());
        assertTrue(nestedAccount.mkdirs());
        try {
            File directAccountFile = new File(accountRoot, "secret.mp4");
            File nestedAccountFile = new File(nestedAccount, "secret2.mp4");
            File regularAccountNamedFile = new File(root, "account_banner.jpg");
            Files.write(directAccountFile.toPath(), new byte[1024]);
            Files.write(nestedAccountFile.toPath(), new byte[1024]);
            Files.write(regularAccountNamedFile.toPath(), new byte[512]);

            assertFalse(LumaCacheAnalyzer.deleteSafely(directAccountFile, List.of(root)));
            assertFalse(LumaCacheAnalyzer.deleteSafely(nestedAccountFile, List.of(root)));
            assertFalse(LumaCacheAnalyzer.deleteSafely(directAccountFile, List.of(accountRoot)));
            assertFalse(LumaCacheAnalyzer.deleteSafely(root, List.of(root)));

            LumaCacheAnalyzer.ScanResult accountOnly = LumaCacheAnalyzer.scanRoots(List.of(accountRoot));
            assertEquals(0L, accountOnly.totalBytes());
            assertEquals(0, accountOnly.totalFiles());
            assertEquals(0L, LumaCacheAnalyzer.deleteCategory(LumaCacheAnalyzer.Category.VIDEO, List.of(accountRoot)));

            assertTrue(directAccountFile.exists());
            assertTrue(nestedAccountFile.exists());
            assertTrue(LumaCacheAnalyzer.deleteSafely(regularAccountNamedFile, List.of(root)));
            assertFalse(regularAccountNamedFile.exists());
        } finally {
            deleteTree(root);
        }
    }

    @Test
    public void rejectsSymlinkRootsAndSymlinkSubdirectories() throws IOException {
        File root = Files.createTempDirectory("luma-symlink-root").toFile();
        File outside = Files.createTempDirectory("luma-symlink-outside").toFile();
        File linkHost = Files.createTempDirectory("luma-symlink-host").toFile();
        try {
            File outsideClip = new File(outside, "outside.mp4");
            File insideSub = new File(root, "real_sub");
            assertTrue(insideSub.mkdirs());
            File insideClip = new File(insideSub, "inside.mp4");
            Files.write(outsideClip.toPath(), new byte[4096]);
            Files.write(insideClip.toPath(), new byte[1024]);

            File symlinkRoot = new File(linkHost, "linked_root");
            File symlinkSub = new File(root, "linked_sub");
            try {
                Files.createSymbolicLink(symlinkRoot.toPath(), outside.toPath());
                Files.createSymbolicLink(symlinkSub.toPath(), insideSub.toPath());
            } catch (IOException | UnsupportedOperationException | SecurityException e) {
                Assume.assumeNoException("Filesystem does not support symlinks", e);
                return;
            }

            LumaCacheAnalyzer.ScanResult scan = LumaCacheAnalyzer.scanRoots(List.of(symlinkRoot));
            assertEquals(0L, scan.totalBytes());
            assertEquals(0, scan.totalFiles());

            assertEquals(0L, LumaCacheAnalyzer.deleteCategory(LumaCacheAnalyzer.Category.VIDEO, List.of(symlinkRoot)));
            assertFalse(LumaCacheAnalyzer.deleteSafely(outsideClip, List.of(symlinkRoot)));
            assertFalse(LumaCacheAnalyzer.deleteSafely(new File(symlinkSub, "inside.mp4"), List.of(root)));
            assertTrue(outsideClip.exists());
            assertTrue(insideClip.exists());
        } finally {
            deleteTree(linkHost);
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
