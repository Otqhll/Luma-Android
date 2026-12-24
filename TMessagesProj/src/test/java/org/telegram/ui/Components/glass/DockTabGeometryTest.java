package org.telegram.ui.Components.glass;

import static org.junit.Assert.assertArrayEquals;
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

    @Test
    public void longLocalizedTitlesCannotStealShortTabHitAreas() {
        float[] widths = {13, 144, 0, 37, 46, 80};
        int[] pixels = new int[widths.length];
        DockTabGeometry.fitTouchTargets(widths, widths.length, 320, 48, pixels);
        assertEquals(0, pixels[2]);
        assertEquals(48, pixels[0]);
        assertEquals(48, pixels[3]);
        assertTrue(pixels[1] > pixels[5]);
        assertEquals(320, java.util.Arrays.stream(pixels).sum());
    }

    @Test
    public void compactDockAndSplitScreenNeverOverflowTheAvailableArea() {
        java.util.Random random = new java.util.Random(0x1d04d10b);
        for (int count = 1; count <= 6; count++) {
            for (int width = 0; width <= 416; width++) {
                float[] ideal = new float[count];
                int[] actual = new int[count];
                int visible = 0;
                for (int i = 0; i < count; i++) {
                    if (random.nextInt(5) != 0) {
                        ideal[i] = 4f + 150f * random.nextFloat();
                        visible++;
                    }
                }
                DockTabGeometry.fitTouchTargets(ideal, count, width, 48, actual);
                int floor = visible == 0 ? 0 : Math.min(48, width / visible);
                int total = 0;
                double idealSum = 0;
                for (int i = 0; i < count; i++) {
                    total += actual[i];
                    idealSum += ideal[i];
                    if (ideal[i] > 0) assertTrue(actual[i] >= floor);
                    else assertEquals(0, actual[i]);
                }
                assertEquals(Math.min(width, Math.max((int) Math.round(idealSum), visible * floor)), total);
            }
        }
    }

    @Test
    public void staleWidthsAreClearedWhenTheTabGroupDisappears() {
        int[] output = {99, 99, 99};
        DockTabGeometry.fitTouchTargets(new float[]{0, 0, 0}, 3, 320, 48, output);
        assertArrayEquals(new int[]{0, 0, 0}, output);
    }

    @Test
    public void guardsNonFiniteHugePreferredWidthsAndInvalidMeasureInputs() {
        DockTabGeometry tab = new DockTabGeometry();
        tab.measure(Float.NaN, 10f, -5f, 30f, 2f, 4f, -2f);
        assertEquals(0f, tab.iconSize, 0f);
        assertEquals(0f, tab.iconCenterY, 0f);
        assertEquals(0f, tab.labelTop, 0f);

        int[] pixels = new int[4];
        DockTabGeometry.fitTouchTargets(new float[]{Float.POSITIVE_INFINITY, Float.NaN, Float.MAX_VALUE, 60f},
                4, 320, 48, pixels);
        assertEquals(0, pixels[0]);
        assertEquals(0, pixels[1]);
        assertEquals(272, pixels[2]);
        assertEquals(48, pixels[3]);

        DockTabGeometry.fitTouchTargets(new float[]{0.1f, 100f}, 5, 10, -10, pixels);
        assertEquals(0, pixels[0]);
        assertEquals(10, pixels[1]);

        DockTabGeometry.fitTouchTargets(null, 2, 100, 48, pixels);
        DockTabGeometry.fitTouchTargets(new float[]{10f}, 1, 100, 48, null);
    }
}
