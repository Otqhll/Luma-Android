package org.telegram.ui;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class StudioEditHistoryTest {
    private final StudioEditHistory history = new StudioEditHistory();

    @Test
    public void restoresInOrderAndIgnoresNotificationsDuringImport() {
        assertFalse(history.canUndo());
        assertFalse(history.canRedo());
        history.record("first");
        history.record("second");
        history.record("third");
        assertTrue(history.move(false, profile -> {
            assertEquals("second", profile);
            assertFalse(history.record("notification"));
            return true;
        }));
        assertTrue(history.move(false, "first"::equals));
        assertFalse(history.canUndo());
        assertTrue(history.move(true, "second"::equals));
        assertTrue(history.move(true, "third"::equals));
        assertFalse(history.canRedo());
    }

    @Test
    public void onlyNewEditsDiscardRedo() {
        history.record("first");
        history.record("second");
        assertTrue(history.move(false, "first"::equals));
        assertFalse(history.record("first"));
        assertFalse(history.record("{}"));
        assertTrue(history.canRedo());
        assertTrue(history.record("replacement"));
        assertFalse(history.canRedo());
        assertTrue(history.move(false, "first"::equals));
    }

    @Test
    public void failedRestoreLeavesCursorInPlace() {
        history.record("first");
        history.record("second");
        assertFalse(history.move(false, profile -> false));
        assertFalse(history.canRedo());
        assertTrue(history.move(false, "first"::equals));
    }

    @Test
    public void retainsTwentyChangesPlusTheirStartingPoint() {
        for (int i = 0; i <= 50; i++) history.record("style" + i);
        for (int i = 49; i >= 30; i--) {
            String expected = "style" + i;
            assertTrue(history.move(false, expected::equals));
        }
        assertFalse(history.canUndo());
        assertTrue(history.move(true, "style31"::equals));
    }

    @Test
    public void nullRestoreOrReentrantMoveNeverCorruptsHistoryState() {
        assertFalse(history.record(null));
        assertFalse(history.record("1234"));
        assertTrue(history.record("first"));
        assertTrue(history.record("second"));
        assertFalse(history.move(false, null));
        assertTrue(history.canUndo());
        assertFalse(history.canRedo());

        assertTrue(history.move(false, profile -> {
            assertFalse(history.move(true, p -> true));
            assertFalse(history.move(false, p -> true));
            return "first".equals(profile);
        }));
        assertFalse(history.canUndo());
        assertTrue(history.canRedo());
        assertTrue(history.move(true, "second"::equals));
    }
}
