package org.telegram.ui;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class WallpaperDraftTest {
    private final WallpaperDraft.Saved initial = new WallpaperDraft.Saved(1, 0, 3, 2, false, true, true);
    private final WallpaperDraft draft = new WallpaperDraft(initial);

    @Test
    public void onlyUnsavedMediaReservesTheSlot() {
        WallpaperDraft.MediaSlot slot = new WallpaperDraft.MediaSlot();
        WallpaperDraft other = new WallpaperDraft(initial);
        assertTrue(slot.acquire(draft));
        draft.blur = 9;
        draft.beginImport();
        assertTrue(slot.acquire(other));
        assertTrue(slot.acquire(draft));
        draft.selectSource(3, true);
        assertFalse(slot.acquire(other));
        assertTrue(slot.acquire(draft));
        draft.selectSource(2, false);
        assertTrue(slot.acquire(other));
    }

    @Test
    public void staleOwnerCannotReleaseAnotherPreview() {
        WallpaperDraft.MediaSlot slot = new WallpaperDraft.MediaSlot();
        WallpaperDraft other = new WallpaperDraft(initial);
        assertTrue(slot.acquire(draft));
        draft.selectSource(1, true);
        assertFalse(slot.release(other));
        assertTrue(slot.release(draft));
        assertTrue(slot.acquire(other));
        other.selectSource(2, true);
        assertFalse(slot.release(draft));
        assertFalse(slot.acquire(draft));
        assertTrue(slot.release(other));
        assertFalse(slot.release(other));
    }

    @Test
    public void backRequiresConfirmationOnlyForChanges() {
        assertFalse(draft.hasChanges());
        draft.transparency = 4;
        assertTrue(draft.hasChanges());
        draft.transparency = initial.transparency;
        assertFalse(draft.hasChanges());
        draft.zoom = true;
        assertTrue(draft.hasChanges());
        draft.zoom = false;
        assertFalse(draft.hasChanges());
    }

    @Test
    public void unrelatedUpdatePreservesEditsAndUpdatesCleanFields() {
        draft.blur = 4;
        draft.folderCarousel = false;
        draft.refresh(new WallpaperDraft.Saved(2, 1, 2, 0, true, true, false));
        assertEquals(2, draft.source);
        assertEquals(4, draft.blur);
        assertEquals(2, draft.transparency);
        assertEquals(0, draft.style);
        assertTrue(draft.zoom);
        assertFalse(draft.folderCarousel);
        assertFalse(draft.autoHideBars);
        assertTrue(draft.hasChanges());
        draft.blur = 1;
        draft.folderCarousel = true;
        assertFalse(draft.hasChanges());
    }

    @Test
    public void newFileOfTheSameTypeStillCountsAsAnEdit() {
        assertTrue(draft.selectSource(initial.source, true));
        assertTrue(draft.hasChanges());
        draft.refresh(new WallpaperDraft.Saved(4, 0, 3, 2, false, true, true));
        assertEquals(initial.source, draft.source);
        assertTrue(draft.hasChanges());
    }

    @Test
    public void choosingTheCurrentSourceCancelsLateImportsWithoutReloadingIt() {
        int first = draft.beginImport();
        int second = draft.beginImport();
        assertFalse(draft.isCurrentImport(first));
        draft.blur = 3;
        assertTrue(draft.isCurrentImport(second));
        assertFalse(draft.selectSource(initial.source, false));
        assertFalse(draft.isCurrentImport(second));
        assertEquals(3, draft.blur);
    }

    @Test
    public void selectingAPresetAfterImportKeepsSlidersAndClearsMedia() {
        assertTrue(draft.selectSource(8, true));
        draft.transparency = 5;
        assertTrue(draft.selectSource(26, false));
        assertFalse(draft.newMedia);
        assertEquals(26, draft.source);
        assertEquals(5, draft.transparency);
        assertTrue(draft.hasChanges());
    }

    @Test
    public void externalChangesAloneDoNotCauseAConfirmation() {
        draft.refresh(new WallpaperDraft.Saved(4, 2, 4, 1, true, false, false));
        assertFalse(draft.hasChanges());
        draft.refresh(initial);
        assertFalse(draft.hasChanges());
    }
}
