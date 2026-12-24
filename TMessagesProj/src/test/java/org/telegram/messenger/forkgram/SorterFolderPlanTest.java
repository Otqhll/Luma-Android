package org.telegram.messenger.forkgram;

import static org.junit.Assert.*;
import java.util.ArrayList;
import java.util.Arrays;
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

    @Test public void mergeHandlesNullInputsAndInvalidLimitsSafely() {
        assertNull(SorterFolderPlan.mergeWithinLimit(List.of(-1L), null, 5));
        assertNull(SorterFolderPlan.mergeWithinLimit(List.of(-1L), List.of(), 5));
        assertNull(SorterFolderPlan.mergeWithinLimit(List.of(-1L), Arrays.asList((Long) null), 5));
        assertNull(SorterFolderPlan.mergeWithinLimit(null, List.of(-1L), 0));
        assertNull(SorterFolderPlan.mergeWithinLimit(null, List.of(-1L), -3));
        assertNull(SorterFolderPlan.mergeWithinLimit(List.of(-1L, -2L, -3L), List.of(-1L), 2));

        assertEquals(List.of(-1L, -2L, -3L),
                SorterFolderPlan.mergeWithinLimit(Arrays.asList(-1L, null), Arrays.asList(null, -2L, -3L), 3));
        assertEquals(List.of(-5L), SorterFolderPlan.mergeWithinLimit(null, List.of(-5L), 1));
    }

    @Test public void folderNameIsNotAnOwnershipFingerprint() {
        String known = SorterFolderPlan.stamp("Rare Channels", 4, 0, List.of(-2L, -3L), List.of(), false);
        assertEquals(known, SorterFolderPlan.stamp("Rare Channels", 4, 0, List.of(-3L, -2L), null, false));
        assertNotEquals(known, SorterFolderPlan.stamp("Rare Channels", 4, 0, List.of(-4L), null, false));
        assertNotEquals(known, SorterFolderPlan.stamp("Rare Channels", 4, 0, List.of(-2L, -3L), null, true));
    }

    @Test public void stampHandlesNullsExcludedChangesAndDelimiterAmbiguity() {
        String nullName = SorterFolderPlan.stamp(null, 4, 0, Arrays.asList(-2L, null), List.of(-9L), false);
        String emptyName = SorterFolderPlan.stamp("", 4, 0, List.of(-2L), List.of(-9L), false);
        assertNotEquals(nullName, emptyName);

        String a = SorterFolderPlan.stamp("a:4", 0, 1, List.of(-1L), List.of(-2L), false);
        String b = SorterFolderPlan.stamp("a", 4, 1, List.of(-1L), List.of(-2L), false);
        assertNotEquals(a, b);

        String diffExcluded = SorterFolderPlan.stamp("a", 4, 1, List.of(-1L), List.of(-3L), false);
        String diffFlags = SorterFolderPlan.stamp("a", 4, 2, List.of(-1L), List.of(-2L), false);
        assertNotEquals(b, diffExcluded);
        assertNotEquals(b, diffFlags);
    }
}
