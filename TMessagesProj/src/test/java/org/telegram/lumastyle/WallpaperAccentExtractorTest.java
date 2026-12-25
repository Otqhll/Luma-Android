package org.telegram.lumastyle;

import org.junit.Test;

import static org.junit.Assert.*;

public class WallpaperAccentExtractorTest {
    @Test
    public void picksDominantWarmAmberClusterAndTunesForOled() {
        int[] pixels = new int[100];
        // 70 dark slate background pixels + 25 warm amber pixels + 5 blue specks
        for (int i = 0; i < 70; i++) pixels[i] = 0xFF10141A;
        for (int i = 70; i < 95; i++) pixels[i] = 0xFFD97706;
        for (int i = 95; i < 100; i++) pixels[i] = 0xFF2563EB;

        int picked = WallpaperAccentExtractor.extractAccent(pixels, 0xFF22D3EE);
        assertEquals(0xFF000000, picked & 0xFF000000);
        double[] hsl = new double[3];
        WallpaperAccentExtractor.rgbToHsl((picked >>> 16) & 0xFF, (picked >>> 8) & 0xFF, picked & 0xFF, hsl);
        assertTrue("Expected warm hue, got " + hsl[0], hsl[0] >= 15.0 && hsl[0] <= 55.0);
        assertTrue("Expected balanced saturation, got " + hsl[1], hsl[1] >= 0.51 && hsl[1] <= 0.89);
        assertTrue("Expected OLED-readable lightness, got " + hsl[2], hsl[2] >= 0.53 && hsl[2] <= 0.69);
    }

    @Test
    public void ignoresGrayscaleTransparentAndEmptyInputs() {
        int fallback = 0xFF34D399;
        assertEquals(fallback, WallpaperAccentExtractor.extractAccent(null, fallback));
        assertEquals(fallback, WallpaperAccentExtractor.extractAccent(new int[0], fallback));

        int[] monochrome = {0xFF000000, 0xFF222222, 0xFF808080, 0xFFEEEEEE, 0xFFFFFFFF};
        assertEquals(fallback, WallpaperAccentExtractor.extractAccent(monochrome, fallback));

        int[] transparentColor = new int[20];
        for (int i = 0; i < transparentColor.length; i++) transparentColor[i] = 0x40FF0066;
        assertEquals(fallback, WallpaperAccentExtractor.extractAccent(transparentColor, fallback));

        // Zero fallback resolves to opaque default sky blue.
        assertEquals(0xFF60A5FA, WallpaperAccentExtractor.extractAccent(monochrome, 0));
    }

    @Test
    public void hslRoundTripsPrimaryAndMidTones() {
        int[] samples = {0xFFFF4D4F, 0xFF38BDF8, 0xFFA855F7, 0xFF10B981, 0xFFF59E0B};
        double[] hsl = new double[3];
        for (int sample : samples) {
            int r = (sample >>> 16) & 0xFF;
            int g = (sample >>> 8) & 0xFF;
            int b = sample & 0xFF;
            WallpaperAccentExtractor.rgbToHsl(r, g, b, hsl);
            int roundTrip = WallpaperAccentExtractor.hslToRgb(hsl[0], hsl[1], hsl[2]);
            assertTrue(Math.abs(((roundTrip >>> 16) & 0xFF) - r) <= 1);
            assertTrue(Math.abs(((roundTrip >>> 8) & 0xFF) - g) <= 1);
            assertTrue(Math.abs((roundTrip & 0xFF) - b) <= 1);
        }
    }

    @Test
    public void redWraparoundClusterBeatsMinorSecondaryHue() {
        int crimson = WallpaperAccentExtractor.hslToRgb(355.0, 0.85, 0.55);
        int coralRed = WallpaperAccentExtractor.hslToRgb(5.0, 0.85, 0.55);
        int blue = WallpaperAccentExtractor.hslToRgb(220.0, 0.85, 0.55);

        int[] pixels = new int[70];
        for (int i = 0; i < 20; i++) pixels[i] = crimson;
        for (int i = 20; i < 40; i++) pixels[i] = coralRed;
        for (int i = 40; i < 70; i++) pixels[i] = blue;

        int picked = WallpaperAccentExtractor.extractAccent(pixels, 0xFF22D3EE);
        double[] hsl = new double[3];
        WallpaperAccentExtractor.rgbToHsl((picked >>> 16) & 0xFF, (picked >>> 8) & 0xFF, picked & 0xFF, hsl);
        assertTrue("Expected wrapped red hue near 0/360, got " + hsl[0], hsl[0] <= 12.0 || hsl[0] >= 348.0);
    }

    @Test
    public void adjacentHueBoundaryAccumulatesCleanly() {
        int warmA = WallpaperAccentExtractor.hslToRgb(27.0, 0.85, 0.55);
        int warmB = WallpaperAccentExtractor.hslToRgb(33.0, 0.85, 0.55);
        int teal = WallpaperAccentExtractor.hslToRgb(180.0, 0.85, 0.55);

        int[] pixels = new int[70];
        for (int i = 0; i < 20; i++) pixels[i] = warmA;
        for (int i = 20; i < 40; i++) pixels[i] = warmB;
        for (int i = 40; i < 70; i++) pixels[i] = teal;

        int picked = WallpaperAccentExtractor.extractAccent(pixels, 0xFF22D3EE);
        double[] hsl = new double[3];
        WallpaperAccentExtractor.rgbToHsl((picked >>> 16) & 0xFF, (picked >>> 8) & 0xFF, picked & 0xFF, hsl);
        assertTrue("Expected warm orange cluster around 30 deg, got " + hsl[0], hsl[0] >= 20.0 && hsl[0] <= 40.0);
    }

    @Test
    public void hslConversionsHandleOutOfRangeAndNonFiniteInputs() {
        assertEquals(
                WallpaperAccentExtractor.hslToRgb(330.0, 0.8, 0.5),
                WallpaperAccentExtractor.hslToRgb(-30.0, 0.8, 0.5));
        assertEquals(
                WallpaperAccentExtractor.hslToRgb(60.0, 0.8, 0.5),
                WallpaperAccentExtractor.hslToRgb(420.0, 0.8, 0.5));
        assertEquals(
                WallpaperAccentExtractor.hslToRgb(0.0, 0.8, 0.5),
                WallpaperAccentExtractor.hslToRgb(360.0, 0.8, 0.5));

        int nanHue = WallpaperAccentExtractor.hslToRgb(Double.NaN, 0.5, 0.5);
        assertEquals(0xFF000000, nanHue & 0xFF000000);
        assertEquals(0xFFFFFFFF, WallpaperAccentExtractor.hslToRgb(120.0, 2.0, 2.0));
        assertEquals(0xFF000000, WallpaperAccentExtractor.hslToRgb(120.0, -1.0, -1.0));

        double[] hsl = new double[3];
        WallpaperAccentExtractor.rgbToHsl(-20, 300, 128, hsl);
        assertTrue(hsl[0] >= 0.0 && hsl[0] < 360.0);
        assertTrue(hsl[1] >= 0.0 && hsl[1] <= 1.0);
        assertTrue(hsl[2] >= 0.0 && hsl[2] <= 1.0);
    }

    @Test
    public void vibrantSecondaryAccentBeatsLargerWashedOutBeigeBackground() {
        int[] pixels = new int[100];
        // 80 washed-out dusty beige pixels + 20 vibrant cyan accent pixels
        for (int i = 0; i < 80; i++) pixels[i] = 0xFFBFA68A;
        for (int i = 80; i < 100; i++) pixels[i] = 0xFF06B6D4;

        int picked = WallpaperAccentExtractor.extractAccent(pixels, 0xFF60A5FA);
        double[] hsl = new double[3];
        WallpaperAccentExtractor.rgbToHsl((picked >>> 16) & 0xFF, (picked >>> 8) & 0xFF, picked & 0xFF, hsl);
        assertTrue("Expected cyan hue, got " + hsl[0], hsl[0] >= 170.0 && hsl[0] <= 210.0);
        assertTrue("Expected strong saturation, got " + hsl[1], hsl[1] >= 0.53 && hsl[1] <= 0.89);
    }

    @Test
    public void muddyBrownAndPaleBeigeWallpapersUseFallback() {
        int fallback = 0xFF38BDF8;
        int[] muddy = new int[120];
        for (int i = 0; i < 60; i++) muddy[i] = 0xFF403628;
        for (int i = 60; i < 120; i++) muddy[i] = 0xFFDDD3C6;

        assertEquals(fallback, WallpaperAccentExtractor.extractAccent(muddy, fallback));
    }

    @Test
    public void deepBlueAccentGetsOledLightnessLift() {
        int[] pixels = new int[64];
        for (int i = 0; i < pixels.length; i++) pixels[i] = 0xFF1D4ED8;

        int picked = WallpaperAccentExtractor.extractAccent(pixels, 0xFF60A5FA);
        double[] hsl = new double[3];
        WallpaperAccentExtractor.rgbToHsl((picked >>> 16) & 0xFF, (picked >>> 8) & 0xFF, picked & 0xFF, hsl);
        assertTrue("Expected blue hue, got " + hsl[0], hsl[0] >= 210.0 && hsl[0] <= 240.0);
        assertTrue("Expected lifted blue lightness >= 0.585, got " + hsl[2], hsl[2] >= 0.585 && hsl[2] <= 0.685);
    }
}
