package org.telegram.ui.Components;

import org.junit.Test;

import static org.junit.Assert.*;

public class WallpaperReadabilityTest {
    @Test
    public void warnsOnlyForHighTransparencyWithLowBlur() {
        assertFalse(WallpaperReadability.isLowContrast(0, 5, 0));
        assertEquals(0, WallpaperReadability.warningLevel(0, 5, 0));

        assertEquals(2, WallpaperReadability.warningLevel(1, 5, 0));
        assertTrue(WallpaperReadability.isLowContrast(1, 5, 0));

        assertEquals(1, WallpaperReadability.warningLevel(1, 4, 1));
        assertTrue(WallpaperReadability.isLowContrast(1, 4, 1));

        assertEquals(0, WallpaperReadability.warningLevel(1, 4, 2));
        assertFalse(WallpaperReadability.isLowContrast(1, 4, 2));

        assertEquals(0, WallpaperReadability.warningLevel(1, 2, 0));
        assertFalse(WallpaperReadability.isLowContrast(1, 2, 0));
    }

    @Test
    public void handlesNegativeSourceAndNegativeBlurStepsConsistently() {
        assertEquals(0, WallpaperReadability.warningLevel(-1, 5, 0));
        assertFalse(WallpaperReadability.isLowContrast(-1, 5, 0));

        assertEquals(2, WallpaperReadability.warningLevel(1, 5, -1));
        assertTrue(WallpaperReadability.isLowContrast(1, 5, -1));

        for (int t = 0; t <= 5; t++) {
            for (int b = 0; b <= 5; b++) {
                int level = WallpaperReadability.warningLevel(2, t, b);
                assertEquals(level > 0, WallpaperReadability.isLowContrast(2, t, b));
                assertTrue(level >= 0 && level <= 2);
            }
        }
    }
}
