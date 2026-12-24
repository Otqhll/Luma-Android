package org.telegram.messenger.forkgram;

import org.junit.Test;

import java.util.EnumSet;
import java.util.HashSet;
import java.util.Set;

import static org.junit.Assert.*;

public class ModResetSelectionTest {
    @Test
    public void reviewSnapshotIsIndependentOfLateCheckboxUpdates() {
        ModResetSelection picker = new ModResetSelection();
        picker.groups.add(ModResetGroup.CHAT);
        picker.toggleSlot(0);
        picker.dock = true;
        ModResetSelection review = picker.snapshot();
        picker.groups.clear();
        picker.groups.add(ModResetGroup.WALLPAPER);
        picker.toggleSlot(0);
        picker.toggleSlot(1);
        picker.dock = false;
        picker.masking = true;

        assertEquals(EnumSet.of(ModResetGroup.CHAT), review.groups);
        assertTrue(review.slot(0));
        assertFalse(review.slot(1));
        assertTrue(review.dock);
        assertFalse(review.masking);
        ModResetSelection second = picker.snapshot();
        picker.masking = false;
        assertTrue(second.masking);
    }

    @Test
    public void selectAllPreservesEveryProfileAndPrivacy() {
        ModResetSelection selection = new ModResetSelection();
        EnumSet<ModResetGroup> available = EnumSet.allOf(ModResetGroup.class);
        selection.selectSettings(available, true, true);
        assertTrue(selection.allSettings(available, true));
        assertTrue(selection.dock);
        Set<String> removed = new HashSet<>();
        ModResetGroup.remove(selection.groups, removed::add);
        selection.removeSlots(removed::add);
        assertTrue(removed.contains("fork_ui_mode"));
        assertFalse(removed.contains("personal_hide_sponsored"));
        assertFalse(removed.contains("luma_ghost"));
        assertTrue(removed.contains("personal_gift_animations"));
        assertTrue(removed.contains("personal_gift_reveal"));
        assertTrue(removed.contains("personal_channel_wallpaper"));
        assertFalse(removed.contains("hideSensitiveData"));
        assertFalse(removed.contains("pushConnection"));
        for (int i = 0; i < 3; i++) assertFalse(ModResetSelection.hasSlot(i, removed::contains));
        selection.selectSettings(available, true, false);
        assertTrue(selection.isEmpty());
    }

    @Test
    public void slotDeletionIsExplicitAndIncludesOnlyItsOwnDataAndLabel() {
        ModResetSelection selection = new ModResetSelection();
        selection.toggleSlot(-1);
        selection.toggleSlot(3);
        assertTrue(selection.isEmpty());
        selection.toggleSlot(1);
        selection.selectSettings(EnumSet.of(ModResetGroup.CHAT), false, true);
        selection.selectSettings(EnumSet.of(ModResetGroup.CHAT), false, false);
        assertFalse(selection.isEmpty());
        Set<String> removed = new HashSet<>();
        selection.removeSlots(removed::add);
        assertEquals(Set.of("fork_ui_user_slot_1", "fork_ui_slot_name_1"), removed);
        selection.toggleSlot(1);
        assertTrue(selection.isEmpty());
    }

    @Test
    public void maskingResetRequiresIndependentSelection() {
        ModResetSelection selection = new ModResetSelection();
        EnumSet<ModResetGroup> available = EnumSet.allOf(ModResetGroup.class);
        selection.selectSettings(available, true, true);
        assertFalse(selection.masking);
        selection.masking = true;
        selection.selectSettings(available, true, false);
        assertTrue(selection.masking);
        assertFalse(selection.isEmpty());
        selection.masking = false;
        assertTrue(selection.isEmpty());
    }

    @Test
    public void partialSelectionAndOrphanedNames() {
        ModResetSelection selection = new ModResetSelection();
        EnumSet<ModResetGroup> available = EnumSet.of(ModResetGroup.MUSIC, ModResetGroup.GIFTS);
        selection.selectSettings(available, false, true);
        assertFalse(selection.dock);
        assertTrue(selection.allSettings(available, false));
        selection.groups.remove(ModResetGroup.GIFTS);
        assertFalse(selection.allSettings(available, false));
        assertTrue(ModResetSelection.hasSlot(2, "fork_ui_slot_name_2"::equals));
        assertFalse(ModResetSelection.hasSlot(2, "fork_ui_slot_name_1"::equals));
    }

    @Test
    public void nullAvailableAndNullCallbacksAndOutOfBoundsSlotsAreGuarded() {
        ModResetSelection selection = new ModResetSelection();
        assertTrue(selection.allSettings(null, false));
        assertFalse(selection.allSettings(null, true));

        selection.selectSettings(null, true, true);
        assertTrue(selection.dock);
        assertTrue(selection.groups.isEmpty());
        assertTrue(selection.allSettings(null, true));

        selection.selectSettings(null, true, false);
        assertFalse(selection.dock);
        assertTrue(selection.isEmpty());

        assertFalse(selection.slot(-1));
        assertFalse(selection.slot(ModResetSelection.SLOT_COUNT));
        assertFalse(ModResetSelection.hasSlot(-1, k -> true));
        assertFalse(ModResetSelection.hasSlot(ModResetSelection.SLOT_COUNT, k -> true));
        assertFalse(ModResetSelection.hasSlot(0, null));

        selection.toggleSlot(0);
        selection.removeSlots(null);
        assertTrue(selection.slot(0));
    }
}
