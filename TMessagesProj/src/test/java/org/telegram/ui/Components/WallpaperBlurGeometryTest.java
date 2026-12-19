package org.telegram.ui.Components;

import org.junit.Test;

import static org.junit.Assert.*;

public class WallpaperBlurGeometryTest {
    @Test
    public void limitsWorkInBothOrientationsAndKeepsProportions() {
        int[] limits = {340, 256, 200, 176, 152};
        float previousRadius = 0;
        for (int step = 1; step <= limits.length; step++) {
            WallpaperBlurGeometry portrait = new WallpaperBlurGeometry(1080, 2400, step, 0);
            WallpaperBlurGeometry landscape = new WallpaperBlurGeometry(2400, 1080, step, 0);
            assertEquals(limits[step - 1], portrait.height);
            assertEquals(1080f * portrait.height / 2400, portrait.width, .501f);
            assertEquals(portrait.height, landscape.width);
            assertEquals(portrait.width, landscape.height);
            assertEquals(portrait.stackRadius, landscape.stackRadius);
            assertTrue(portrait.stackRadius >= 2 && portrait.stackRadius <= 12);
            float screenRadius = portrait.effectRadius * 2400 / portrait.height;
            assertTrue(screenRadius > previousRadius);
            previousRadius = screenRadius;
        }
    }

    @Test
    public void chatStrengthStaysInScreenPixels() {
        for (int step = 1; step <= 5; step++) {
            WallpaperBlurGeometry chat = new WallpaperBlurGeometry(1080, 2400, step, 36f);
            assertEquals(36f, chat.effectRadius * 2400 / chat.height, .001f);
        }
    }

    @Test
    public void neverUpscalesPreviewsOrAllocatesZeroSizedLayers() {
        WallpaperBlurGeometry preview = new WallpaperBlurGeometry(90, 60, 5, 0);
        assertEquals(90, preview.width);
        assertEquals(60, preview.height);
        WallpaperBlurGeometry sliver = new WallpaperBlurGeometry(1, 8192, 5, 1);
        assertEquals(1, sliver.width);
        assertEquals(152, sliver.height);
        assertTrue(sliver.effectRadius > 0);
    }

    @Test public void glassKeepsTheRingAtEverySliderStep() {
        for (int style = 1; style <= 5; style++) {
            float previous = -1;
            for (int step = 0; step <= 5; step++) {
                WallpaperBlurGeometry preview = new WallpaperBlurGeometry(252, 490, step, 0, style);
                WallpaperBlurGeometry applied = new WallpaperBlurGeometry(1080, 2100, step, 0, style);
                assertEquals(490, preview.height);
                assertEquals(640, applied.height);
                assertEquals(style, applied.style);
                assertTrue(applied.effectRadius > previous);
                assertEquals(preview.effectRadius / preview.width, applied.effectRadius / applied.width, .0006);
                if (step == 0) assertEquals(0, applied.stackRadius);
                else assertTrue(applied.stackRadius > 0 && applied.stackRadius <= 4);
                previous = applied.effectRadius;
            }
        }
    }

    @Test public void standardBlurIsIndependentOfTheNewGlassSettings() {
        int[] radii = {5, 8, 9, 11, 11};
        for (int step = 1; step <= 5; step++) {
            WallpaperBlurGeometry normal = new WallpaperBlurGeometry(1080, 2400, step, 0, 0);
            assertEquals(radii[step - 1], normal.stackRadius);
            assertEquals(radii[step - 1] * .71f, normal.effectRadius, .001f);
        }
    }
}
