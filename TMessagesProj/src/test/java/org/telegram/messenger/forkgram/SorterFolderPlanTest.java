package org.telegram.messenger.forkgram;

import static org.junit.Assert.*;
import java.util.ArrayList;
import java.util.List;
import org.junit.Test;

public class SorterFolderPlanTest {
    @Test public void rejectsFullPlanRatherThanSilentlyOmittingSelectedChats() {
        ArrayList<Long> old = new ArrayList<>(List.of(-10L, -11L));
        assertNull(SorterFolderPlan.mergeWithinLimit(old, List.of(-12L, -13L), 3));
        assertEquals(List.of(-10L, -11L), old);
        assertEquals(List.of(-10L, -11L, -12L),
                SorterFolderPlan.mergeWithinLimit(old, List.of(-11L, -12L, -12L), 3));
    }

    @Test public void folderNameIsNotAnOwnershipFingerprint() {
        String known = SorterFolderPlan.stamp("Rare Channels", 4, 0, List.of(-2L, -3L), List.of(), false);
        assertEquals(known, SorterFolderPlan.stamp("Rare Channels", 4, 0, List.of(-3L, -2L), null, false));
        assertNotEquals(known, SorterFolderPlan.stamp("Rare Channels", 4, 0, List.of(-4L), null, false));
        assertNotEquals(known, SorterFolderPlan.stamp("Rare Channels", 4, 0, List.of(-2L, -3L), null, true));
    }
}
