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
}
