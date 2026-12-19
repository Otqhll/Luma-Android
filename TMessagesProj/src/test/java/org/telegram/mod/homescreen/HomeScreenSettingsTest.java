package org.telegram.mod.homescreen;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;
import org.telegram.mod.homescreen.HomeScreenSettings.Option;
import org.telegram.mod.homescreen.HomeScreenSettings.Wallpaper;

public class HomeScreenSettingsTest {
    @Test
    public void preservesDefaultChatList() {
        assertEquals(Wallpaper.NONE, Wallpaper.parse(null));
        assertFalse(Option.DIVIDERS.defaultValue);
        assertFalse(Option.HIGHLIGHT.defaultValue);
        assertTrue(Option.THUMBNAILS.defaultValue);
    }

    @Test
    public void restoresWallpaperByNameAndHandlesRemovedPresets() {
        for (Wallpaper wallpaper : Wallpaper.values()) {
            assertEquals(wallpaper, Wallpaper.parse(wallpaper.name()));
        }
        assertEquals(Wallpaper.NONE, Wallpaper.parse("unavailable"));
    }

    @Test
    public void opacityMatchesLabelsAndStaysWithinBounds() {
        for (int step = 0; step < HomeScreenSettings.OPACITY_LABELS.length; step++) {
            String label = HomeScreenSettings.OPACITY_LABELS[step];
            int percent = Integer.parseInt(label.substring(0, label.length() - 1));
            assertEquals(Math.round(255 * percent / 100f), HomeScreenSettings.imageAlpha(step));
        }
        assertEquals(26, HomeScreenSettings.imageAlpha(-1));
        assertEquals(128, HomeScreenSettings.imageAlpha(Integer.MAX_VALUE));
    }
}
