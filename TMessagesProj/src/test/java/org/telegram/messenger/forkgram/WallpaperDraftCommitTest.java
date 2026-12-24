package org.telegram.messenger.forkgram;

import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public final class WallpaperDraftCommitTest {
    @Rule public final TemporaryFolder temp = new TemporaryFolder();

    private static final byte[] PREVIOUS = {4, 1, 0, 7};
    private static final byte[] NEW = {5, 6, 8, 2, 1};

    @Test
    public void completeDraftReplacesPreviousMedia() throws IOException {
        File saved = write(temp.newFile("saved"), PREVIOUS);
        File draft = write(temp.newFile("draft"), NEW);
        assertTrue(WallpaperDraftCommit.replace(draft, saved));
        assertArrayEquals(NEW, Files.readAllBytes(saved.toPath()));
        assertFalse(draft.exists());
    }

    @Test
    public void missingEmptyAndNonFileDraftsLeavePreviousMediaIntact() throws IOException {
        File saved = write(temp.newFile("saved"), PREVIOUS);
        File missing = new File(temp.getRoot(), "missing");
        File empty = temp.newFile("empty");
        File directory = temp.newFolder("directory");

        for (File invalid : new File[]{missing, empty, directory}) {
            assertFalse(WallpaperDraftCommit.replace(invalid, saved));
            assertArrayEquals(PREVIOUS, Files.readAllBytes(saved.toPath()));
        }
    }

    @Test
    public void failedRenamePreservesBothDraftAndDestination() throws IOException {
        File saved = temp.newFolder("saved");
        File sentinel = write(new File(saved, "other-data"), PREVIOUS);
        File draft = write(temp.newFile("draft"), NEW);

        assertFalse(WallpaperDraftCommit.replace(draft, saved));
        assertArrayEquals(NEW, Files.readAllBytes(draft.toPath()));
        assertArrayEquals(PREVIOUS, Files.readAllBytes(sentinel.toPath()));
    }

    @Test
    public void failedReplacementDoesNotPreDeleteARegularSavedFile() throws IOException {
        File saved = write(temp.newFile("saved"), PREVIOUS);
        File draft = write(temp.newFile("draft"), NEW);
        File failedMove = new File(draft.getAbsolutePath()) {
            @Override
            public File getAbsoluteFile() {
                return this;
            }

            @Override
            public boolean renameTo(File destination) {
                return false;
            }
        };

        assertFalse(WallpaperDraftCommit.replace(failedMove, saved));
        assertArrayEquals(PREVIOUS, Files.readAllBytes(saved.toPath()));
        assertArrayEquals(NEW, Files.readAllBytes(draft.toPath()));
    }

    @Test
    public void doesNotMoveDraftOutOfItsStagingDirectoryOrOntoItself() throws IOException {
        File saved = write(temp.newFile("saved"), PREVIOUS);
        File draft = write(new File(temp.newFolder("other"), "draft"), NEW);

        assertFalse(WallpaperDraftCommit.replace(draft, saved));
        assertFalse(WallpaperDraftCommit.replace(saved, saved));
        assertArrayEquals(PREVIOUS, Files.readAllBytes(saved.toPath()));
        assertArrayEquals(NEW, Files.readAllBytes(draft.toPath()));
    }

    @Test
    public void nullArgumentsAreRejectedAndDotDotSegmentsStillResolveSameDirectory() throws IOException {
        File saved = write(temp.newFile("saved"), PREVIOUS);
        assertFalse(WallpaperDraftCommit.replace(null, saved));
        assertFalse(WallpaperDraftCommit.replace(saved, null));
        assertFalse(WallpaperDraftCommit.replace(null, null));

        File sub = temp.newFolder("sub");
        File aliasedSame = new File(sub, "../saved");
        assertFalse(WallpaperDraftCommit.replace(aliasedSame, saved));
        assertArrayEquals(PREVIOUS, Files.readAllBytes(saved.toPath()));

        File draft = write(temp.newFile("draft"), NEW);
        File aliasedDraft = new File(sub, "../draft");
        assertTrue(WallpaperDraftCommit.replace(aliasedDraft, saved));
        assertArrayEquals(NEW, Files.readAllBytes(saved.toPath()));
        assertFalse(draft.exists());
    }

    private static File write(File path, byte[] bytes) throws IOException {
        Files.write(path.toPath(), bytes);
        return path;
    }
}
