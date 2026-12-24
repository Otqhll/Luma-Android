package org.telegram.messenger.forkgram;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.File;
import java.io.FilterInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.util.Arrays;
import java.util.Collections;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import java.util.zip.ZipOutputStream;

public class WallpaperVideoImportTest {
    @Rule public final TemporaryFolder temp = new TemporaryFolder();

    private static final String NAME = "assets/loop.mp4";
    private static final byte[] ORIGINAL = {7, 9, 3};
    private final byte[] video = new byte[70_001];
    private File archive;
    private File draft;

    @Before
    public void stageFixture() throws IOException {
        archive = temp.newFile("wallpaper.zip");
        draft = new File(temp.newFolder("drafts"), "loop.mp4");
        Files.write(draft.toPath(), ORIGINAL);
        video[0] = 3;
        video[video.length - 1] = 5;
        try (ZipOutputStream zip = new ZipOutputStream(Files.newOutputStream(archive.toPath()))) {
            zip.putNextEntry(new ZipEntry(NAME));
            zip.write(video);
            zip.closeEntry();
        }
    }

    private void assertDraft(byte[] bytes) throws IOException {
        assertArrayEquals(bytes, Files.readAllBytes(draft.toPath()));
        assertEquals(1, draft.getParentFile().list().length);
    }

    private static ZipEntry entry(String name, long size) {
        ZipEntry entry = new ZipEntry(name);
        entry.setSize(size);
        return entry;
    }

    private static ZipEntry select(ZipEntry... entries) throws IOException {
        return WallpaperVideoImport.select(Collections.enumeration(Arrays.asList(entries)));
    }

    @Test
    public void preservesNativeFallbackWhenThereIsNoLoop() throws IOException {
        assertNull(select());
        assertNull(select(entry("assets/image.png", WallpaperVideoImport.MAX_BYTES + 1),
                entry("tiny.mp4", 60_000L)));
    }

    @Test
    public void rejectsOversizeOnlyInsteadOfSuggestingInstallation() {
        ZipEntry large = entry("assets/large.webm", WallpaperVideoImport.MAX_BYTES + 1);
        assertThrows(IOException.class, () -> select(large));
    }

    @Test
    public void selectsLargestAllowedVideoRegardlessOfOrder() throws IOException {
        ZipEntry large = entry("assets/large.webm", WallpaperVideoImport.MAX_BYTES + 1);
        ZipEntry best = entry("assets/LOOP.MP4", WallpaperVideoImport.MAX_BYTES);
        ZipEntry smaller = entry("small.mkv", 60_001L);
        assertSame(best, select(large, smaller, best));
        assertSame(best, select(best, smaller, large));
        assertSame(smaller, select(smaller));
    }

    @Test
    public void replacesPreviousDraftOnlyAfterSuccessfulCopy() throws IOException {
        try (ZipFile zip = new ZipFile(archive)) {
            WallpaperVideoImport.extract(zip, zip.getEntry(NAME), draft);
        }
        assertDraft(video);
    }

    @Test
    public void refusesOversizeAndEmptyVideosAndPreservesPreviousDraft() throws IOException {
        try (ZipFile zip = new ZipFile(archive)) {
            for (long size : new long[]{0, WallpaperVideoImport.MAX_BYTES + 1}) {
                ZipEntry entry = zip.getEntry(NAME);
                entry.setSize(size);
                assertThrows(IOException.class, () -> WallpaperVideoImport.extract(zip, entry, draft));
                assertDraft(ORIGINAL);
            }
        }
    }

    @Test
    public void refusesShortAndOverlongCopiesAndRemovesTemporaryFile() throws IOException {
        try (ZipFile zip = new ZipFile(archive)) {
            for (long size : new long[]{video.length - 1, video.length + 1}) {
                ZipEntry entry = zip.getEntry(NAME);
                entry.setSize(size);
                assertThrows(IOException.class, () -> WallpaperVideoImport.extract(zip, entry, draft));
                assertDraft(ORIGINAL);
            }
        }
    }

    @Test
    public void refusesIncorrectChecksumWithoutReplacingDraft() throws IOException {
        try (ZipFile zip = new ZipFile(archive)) {
            ZipEntry entry = zip.getEntry(NAME);
            entry.setCrc(entry.getCrc() ^ 1L);
            assertThrows(IOException.class, () -> WallpaperVideoImport.extract(zip, entry, draft));
        }
        assertDraft(ORIGINAL);
    }

    @Test
    public void interruptedReadKeepsTheOldDraftAndNoPartialCopy() throws IOException {
        try (ZipFile zip = new ZipFile(archive) {
            @Override
            public InputStream getInputStream(ZipEntry entry) throws IOException {
                return new FilterInputStream(super.getInputStream(entry)) {
                    private boolean started;

                    @Override
                    public int read(byte[] buffer, int offset, int length) throws IOException {
                        if (started) throw new IOException("Simulated interrupted read");
                        started = true;
                        return super.read(buffer, offset, Math.min(256, length));
                    }
                };
            }
        }) {
            IOException error = assertThrows(IOException.class,
                    () -> WallpaperVideoImport.extract(zip, zip.getEntry(NAME), draft));
            assertEquals("Simulated interrupted read", error.getMessage());
        }
        assertDraft(ORIGINAL);
    }

    @Test
    public void removesTemporaryFileWhenReplacementFails() throws IOException {
        File occupied = temp.newFolder("occupied");
        try (ZipFile zip = new ZipFile(archive)) {
            assertThrows(IOException.class, () -> WallpaperVideoImport.extract(zip, zip.getEntry(NAME), occupied));
        }
        assertTrue(occupied.isDirectory());
        assertEquals(3, temp.getRoot().list().length);
        assertDraft(ORIGINAL);
    }

    @Test
    public void nullInputsMissingCrcAndZeroByteReadsFailWithoutCorruptingDraft() throws IOException {
        assertNull(WallpaperVideoImport.select(null));
        assertNull(WallpaperVideoImport.select(Collections.enumeration(Collections.singletonList(null))));

        try (ZipFile zip = new ZipFile(archive)) {
            ZipEntry entry = zip.getEntry(NAME);
            assertThrows(IOException.class, () -> WallpaperVideoImport.extract(null, entry, draft));
            assertThrows(IOException.class, () -> WallpaperVideoImport.extract(zip, null, draft));
            assertThrows(IOException.class, () -> WallpaperVideoImport.extract(zip, entry, null));

            ZipEntry missingCrc = new ZipEntry(NAME);
            missingCrc.setSize(video.length);
            assertThrows(IOException.class, () -> WallpaperVideoImport.extract(zip, missingCrc, draft));
        }

        try (ZipFile zeroReadZip = new ZipFile(archive) {
            @Override
            public InputStream getInputStream(ZipEntry entry) throws IOException {
                return new FilterInputStream(super.getInputStream(entry)) {
                    @Override
                    public int read(byte[] buffer, int offset, int length) {
                        return 0;
                    }
                };
            }
        }) {
            assertThrows(IOException.class,
                    () -> WallpaperVideoImport.extract(zeroReadZip, zeroReadZip.getEntry(NAME), draft));
        }
        assertDraft(ORIGINAL);
    }
}
