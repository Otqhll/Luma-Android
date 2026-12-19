package org.telegram.ui.Components;

import org.junit.Test;
import java.util.Random;
import static org.junit.Assert.*;

/** Exercises actual production colors independently of Android views. */
public class SettingsActionInkTest {
    @Test public void extremeWallpapersAndCustomThemesKeepInkReadable() {
        int[] surfaces = {0xff121924, 0xfff5f3f8, 0xff717171, 0xff777777, 0xff767676,
                0xffffffff, 0xff000000, 0xffff0099, 0xff01a963};
        Random random = new Random(41);
        for (int base : surfaces) {
            for (int percent = 0; percent <= 100; percent++) {
                int accent = random.nextInt();
                SettingsActionInk.Colors colors = SettingsActionInk.resolve(base, random.nextInt(), accent, percent);
                for (int image : new int[]{0xff000000, 0xffffffff, random.nextInt()}) {
                    for (int rounding : new int[]{0, 127, 254}) {
                        int background = composite(colors.fill(), image, rounding);
                        assertTrue(ratio(colors.ink(), background) >= 4.5);
                        assertTrue(ratio(colors.accent(), background) >= 4.5);
                    }
                }
            }
        }
    }

    @Test public void transparencyAndSelectedAccentSurviveWhenAlreadyReadable() {
        var dark = SettingsActionInk.resolve(0xff17191f, 0xffededf4, 0xffc7bfff, 0);
        assertEquals(0xff17191f, dark.fill());
        assertEquals(0xffededf4, dark.ink());
        assertEquals(0xffc7bfff, dark.accent());
        var glass = SettingsActionInk.resolve(0xff17191f, 0xffededf4, 0xffc7bfff, 10);
        assertEquals(229, glass.fill() >>> 24);
        assertEquals(dark, SettingsActionInk.resolve(0xff17191f, 0xffededf4, 0xffc7bfff, -20));
        var guarded = SettingsActionInk.resolve(0xff17191f, 0xffededf4, 0xffc7bfff, 100);
        assertTrue((guarded.fill() >>> 24) > 0 && (guarded.fill() >>> 24) < 255);
        assertEquals(guarded, SettingsActionInk.resolve(0xff17191f, 0xffededf4, 0xffc7bfff, 300));
    }

    @Test public void profileCardOpacityProtectsStockInkWithoutRecoloringIt() {
        int dark = 0xff191b23, light = 0xfff6f7fa;
        int[] surfaces = {dark, light, 0xff767676, 0xff783086};
        int[] text = {0xfff6f7ff, 0xff141418, 0xff9696a8, 0xcc141418};
        for (int surface : surfaces) {
            for (int ink : text) {
                float last = 1f;
                double stock = ratio(composite(ink, surface, 127), surface);
                for (int percent = 0; percent <= 100; percent++) {
                    float opacity = SettingsActionInk.cardOpacity(surface, ink, percent);
                    assertTrue(opacity <= last + .00001f);
                    if (percent == 0) assertEquals(255, Math.round(255 * opacity));
                    last = opacity;
                    int fill = Math.round(255 * opacity) << 24 | (surface & 0x00ffffff);
                    for (int backdrop : new int[]{0xff000000, 0xffffffff, 0xfffd5aae, 0xff0284c7}) {
                        int background = composite(fill, backdrop, 127);
                        int painted = composite(ink, background, 127);
                        assertTrue(ratio(painted, background) + .00001 >= Math.min(4.5, stock));
                    }
                }
            }
        }
        // The contrast guard cannot turn the transparency slider into an always-opaque card.
        assertTrue(SettingsActionInk.cardOpacity(dark, text[0], 100) < .7f);
        assertTrue(SettingsActionInk.cardOpacity(light, text[1], 100) < .7f);
    }

    @Test public void menuTextAndTintedValueShareActualSectionOnExtremePhotos() {
        int[][] themes = {
                {0xff1d2834, 0xfff0f3ff, 0xff717a87, 0xff6177dd},
                {0xfff6f7fa, 0xff151820, 0xff818996, 0xff5476ee},
                {0x66777676, 0x80565656, 0x66ffffff, 0x40ff33ff}
        };
        int[] photos = {0xffffffff, 0xff000000, 0xffbe7536, 0xff3d90b8, 0xff151820, 0xfff0f3ff};
        for (int[] theme : themes) {
            for (int percent = 0; percent <= 100; percent++) {
                var menu = SettingsActionInk.section(theme[0], theme[1], theme[2], theme[3], percent);
                for (int photo : photos) {
                    for (int round : new int[]{0, 127, 254}) {
                        int bg = composite(menu.fill(), photo, round);
                        for (int text : new int[]{menu.title(), menu.detail(), menu.value()}) {
                            assertTrue("contrast " + ratio(text, bg), ratio(text, bg) >= 4.5);
                        }
                    }
                }
            }
        }
        // A proper dark/light theme preserves useful glass at full slider, not an always-opaque card.
        for (int i = 0; i < 2; i++) {
            int[] t = themes[i];
            var glass = SettingsActionInk.section(t[0], t[1], t[2], t[3], 100);
            assertTrue((glass.fill() >>> 24) < 225);
            var solid = SettingsActionInk.section(t[0], t[1], t[2], t[3], 0);
            assertEquals(t[0], solid.fill());
            assertEquals(t[1], solid.title());
        }
    }

    private static int composite(int a, int b, int rounding) {
        int result = 0xff000000;
        for (int shift : new int[]{16, 8, 0}) {
            int x = (a >>> shift) & 255, y = (b >>> shift) & 255, alpha = a >>> 24;
            result |= ((x * alpha + y * (255 - alpha) + rounding) / 255) << shift;
        }
        return result;
    }

    private static double ratio(int a, int b) {
        double x = luminance(a) + .05, y = luminance(b) + .05;
        return Math.max(x, y) / Math.min(x, y);
    }

    private static double luminance(int c) {
        return .2126 * linear((c >>> 16) & 255) + .7152 * linear((c >>> 8) & 255) + .0722 * linear(c & 255);
    }

    private static double linear(int c) {
        double value = c / 255.;
        return value <= .04045 ? value / 12.92 : Math.pow((value + .055) / 1.055, 2.4);
    }
}
