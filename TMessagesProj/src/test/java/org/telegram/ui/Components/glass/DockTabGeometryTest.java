package org.telegram.ui.Components.glass;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class DockTabGeometryTest {
    @Test
    public void iconsAndLabelsFitEverySupportedDockHeight() {
        DockTabGeometry tab = new DockTabGeometry();
        for (int height = 46; height <= 64; height++) {
            float available = height - 8;
            for (float marker : new float[]{0, 4.5f, 6}) {
                for (int label = 12; label <= 18; label++) {
                    for (int size = 80; size <= 125; size += 5) {
                        float requested = 24 * size / 100f * 1.11f;
                        tab.measure(48, available, requested, label, 1, marker, 1);
                        assertTrue(tab.iconSize > 0 && tab.iconSize <= requested);
                        assertTrue(tab.iconCenterY - tab.iconSize / 2 >= 0);
                        assertTrue(tab.iconCenterY + tab.iconSize / 2 < tab.labelTop);
                        assertTrue(tab.labelTop + label <= available - marker);
                    }
                }
            }
        }
    }

    @Test
    public void hiddenLabelsReleaseTheirSpace() {
        DockTabGeometry tab = new DockTabGeometry();
        tab.measure(48, 38, 31, 16, 0, 0, 1);
        assertEquals(19, tab.iconCenterY, 0.001f);
        assertEquals(31, tab.iconSize, 0.001f);
        tab.measure(24, 38, 31, 16, 0, 6, 1);
        assertEquals(16, tab.iconCenterY, 0.001f);
        assertEquals(22, tab.iconSize, 0.001f);
    }
}
