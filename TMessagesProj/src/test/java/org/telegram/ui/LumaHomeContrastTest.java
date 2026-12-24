package org.telegram.ui;

import org.junit.Test;
import static org.junit.Assert.*;

public class LumaHomeContrastTest {
    @Test public void stockRolesMeetContrastAcrossWallpaperGradientSettings() {
        // Committed Telegram Night / Dark Blue / default Day roles.
        for (int[] theme : new int[][]{
                {-15198183, -8224126, -8882056},
                {-14866637, -8549479, -9207925},
                {0xFFFFFFFF, 0xFF75787A, 0xFF848688}}) {
            boolean dark = (theme[0] & 255) < 70;
            int[] surfaceSteps = dark ? new int[]{244, 214, 186, 160, 136, 114} : new int[]{248, 226, 204, 184, 166, 148};
            LumaHomeContrast helper = new LumaHomeContrast();
            for (int step = 0; step < 6; step++) {
                int lane = LumaHomeContrast.laneAlpha(step / 5f);
                for (int i = 1; i < theme.length; i++) {
                    int ink = helper.ink(theme[i], theme[0], surfaceSteps[step], lane, dark);
                    for (int pixel : new int[]{0xFF000000, 0xFFFFFFFF, 0xFFEB7700, 0xFF00C8B2, 0xFF9876FF}) {
                        int background = LumaHomeContrast.mix(LumaHomeContrast.mix(pixel, theme[0], surfaceSteps[step]), theme[0], lane);
                        double l0 = LumaHomeContrast.luminance(background), l1 = LumaHomeContrast.luminance(ink);
                        assertTrue((Math.max(l0, l1) + .05) / (Math.min(l0, l1) + .05) >= 4.5);
                    }
                }
            }
        }
    }

    @Test public void doesNotChangeAlreadyReadableInk() {
        LumaHomeContrast helper = new LumaHomeContrast();
        assertEquals(0xFFEEEEEE, helper.ink(0xFFEEEEEE, 0xFF151519, 190, 80, true));
        assertEquals(0xFF252525, helper.ink(0xFF252525, 0xFFFFFFFF, 190, 80, false));
        assertEquals(116, LumaHomeContrast.laneAlpha(1f));
        assertEquals(32, LumaHomeContrast.laneAlpha(0f));
    }

    @Test public void cacheUsesNewWallpaperSettingsImmediately() {
        LumaHomeContrast retained = new LumaHomeContrast();
        int raw = 0xFF787878;
        int original = retained.ink(raw, 0xFF191919, 244, 32, true);
        int updated = retained.ink(raw, 0xFF191919, 114, 116, true);
        assertNotEquals(original, updated);
        assertEquals(updated, new LumaHomeContrast().ink(raw, 0xFF191919, 114, 116, true));
    }

    @Test public void clampsNonFiniteLaneAlphaAndRecoversContrastOnInvertedBackdrops() {
        assertEquals(32, LumaHomeContrast.laneAlpha(Float.NaN));
        assertEquals(32, LumaHomeContrast.laneAlpha(-5f));
        assertEquals(116, LumaHomeContrast.laneAlpha(Float.POSITIVE_INFINITY));

        LumaHomeContrast helper = new LumaHomeContrast();
        int inkOnBrightBackdrop = helper.ink(0xFFEEEEEE, 0xFFFFFFFF, 0, 0, true);
        double cBright = (LumaHomeContrast.luminance(0xFFFFFFFF) + 0.05)
                / (LumaHomeContrast.luminance(inkOnBrightBackdrop) + 0.05);
        assertTrue(cBright >= 4.5);

        int inkOnDarkBackdrop = helper.ink(0xFF111111, 0xFF000000, 0, 0, false);
        double cDark = (LumaHomeContrast.luminance(inkOnDarkBackdrop) + 0.05)
                / (LumaHomeContrast.luminance(0xFF000000) + 0.05);
        assertTrue(cDark >= 4.5);
    }
}
