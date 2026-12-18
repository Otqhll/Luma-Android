package org.telegram.ui;

import org.junit.Test;
import static org.junit.Assert.*;

public class HomeStoryTrayTest {
    @Test public void optionNeedsAnEligibleHomeAndRealPeerStories() {
        for (int mask = 0; mask < 8; mask++) {
            HomeStoryTray tray = new HomeStoryTray();
            tray.update((mask & 1) != 0, (mask & 2) != 0, (mask & 4) != 0);
            assertEquals(mask == 7, tray.available());
            assertEquals(mask == 7, tray.compact());
            assertEquals(mask == 7, tray.setRevealed(true));
        }
    }

    @Test public void tapRevealsWithoutChangingThePreferenceThenCanCollapseAgain() {
        HomeStoryTray tray = new HomeStoryTray();
        tray.update(true, true, true);
        assertTrue(tray.setRevealed(true));
        assertFalse(tray.compact());
        tray.update(true, true, true);
        assertTrue(tray.available());
        assertFalse(tray.compact());
        assertFalse(tray.setRevealed(true));
        assertTrue(tray.setRevealed(false));
        assertTrue(tray.compact());
        assertFalse(tray.setRevealed(false));
    }

    @Test public void noRevealCarriedToAnotherWindowOrAccountOrAfterOptOut() {
        HomeStoryTray tray = new HomeStoryTray();
        tray.update(true, true, true);
        tray.setRevealed(true);
        assertFalse(new HomeStoryTray().available());
        tray.leave();
        assertFalse(tray.setRevealed(true));
        tray.update(true, true, true);
        assertTrue(tray.compact());
        for (int bit = 0; bit < 3; bit++) {
            tray.setRevealed(true);
            tray.update(bit != 0, bit != 1, bit != 2);
            assertFalse(tray.setRevealed(true));
            tray.update(true, true, true);
            assertTrue(tray.compact());
        }
    }
}
