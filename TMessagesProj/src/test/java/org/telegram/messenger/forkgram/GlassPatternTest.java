package org.telegram.messenger.forkgram;

import org.junit.Test;

import static org.junit.Assert.*;

public class GlassPatternTest {
    @Test public void previewAndScreenHaveTheSamePatternCount() {
        for (GlassPattern pattern : GlassPattern.values()) {
            float preview = pattern.period(240, 520);
            assertEquals(4 * preview, pattern.period(960, 2080), .001);
            assertEquals(preview, pattern.period(520, 240), .001);
        }
        assertEquals(6, GlassPattern.NARROW.period(128, 128), .001);
        assertEquals(16, GlassPattern.WIDE.period(128, 128), .001);
        assertEquals(8, 360 / GlassPattern.GRID.period(360, 800), .001);
    }

    @Test public void refractionTracksTheSamePixelCentersAtThreeTimesTheResolution() {
        for (GlassPattern pattern : GlassPattern.values()) {
            for (boolean horizontal : new boolean[]{true, false}) {
                int count = horizontal ? 360 : 720;
                int[] small = pattern.offsets(count, pattern.period(360, 720), horizontal);
                int[] large = pattern.offsets(3 * count, pattern.period(1080, 2160), horizontal);
                for (int i = 0; i < count; i++) {
                    assertEquals(pattern.name(), small[i] * 3, large[3 * i + 1], 2);
                }
            }
        }
    }

    @Test public void liquidHasNoHardEdgesAtTileBoundaries() {
        int n = 128;
        int[] tile = GlassPattern.LIQUID.tile(n);
        int min = 0, max = 0;
        for (int i = 0; i < n; i++) {
            assertEquals(shade(tile[i * n]), shade(tile[i * n + n - 1]), 8);
            assertEquals(shade(tile[i]), shade(tile[i + (n - 1) * n]), 8);
        }
        for (int pixel : tile) {
            min = Math.min(min, shade(pixel));
            max = Math.max(max, shade(pixel));
        }
        assertTrue(min < -10 && max > 10);
    }

    private int shade(int pixel) {
        return (pixel >>> 24) * ((pixel & 255) == 0 ? -1 : 1);
    }

    @Test public void handlesInvalidDimensionsAndNonFiniteOffsetsSafely() {
        for (GlassPattern pattern : GlassPattern.values()) {
            assertEquals(0, pattern.tile(0).length);
            assertEquals(0, pattern.tile(-8).length);
            assertEquals(0, pattern.offsets(0, 16f, true).length);
            assertEquals(0, pattern.offsets(-5, 16f, false).length);

            assertTrue(pattern.period(0, 200) >= 1f);
            assertTrue(pattern.period(-10, -20) >= 1f);

            int[] fallback = pattern.offsets(16, Float.NaN, true, Float.NaN);
            assertEquals(16, fallback.length);
            int[] zeroPeriod = pattern.offsets(16, 0f, true, .5f);
            assertArrayEquals(pattern.offsets(16, 1f, true, .5f), zeroPeriod);

            for (int pixel : pattern.tile(64)) {
                int alpha = pixel >>> 24;
                assertTrue(alpha >= 0 && alpha <= 255);
            }
        }
    }

    @Test public void negativeSampleCoordinatesWrapPeriodically() {
        for (GlassPattern pattern : new GlassPattern[]{GlassPattern.NARROW, GlassPattern.WIDE, GlassPattern.GRID}) {
            int p = pattern == GlassPattern.NARROW ? 6 : 16;
            for (int x = -p; x < 0; x++) {
                for (int y = -p; y < 0; y++) {
                    assertEquals(pattern.sampleShade(x + p, y + p, 0, 0), pattern.sampleShade(x, y, 0, 0));
                }
            }
        }
    }

    @Test public void ditherGrainPixelsAreDeterministicAndBounded() {
        int[] first = GlassPattern.ditherGrainPixels();
        int[] second = GlassPattern.ditherGrainPixels();
        assertEquals(GlassPattern.GRAIN_SIZE * GlassPattern.GRAIN_SIZE, first.length);
        assertArrayEquals(first, second);
        boolean sawLight = false, sawDark = false;
        for (int pixel : first) {
            int alpha = pixel >>> 24;
            int rgb = pixel & 0x00FFFFFF;
            assertTrue(alpha >= 0 && alpha <= 3);
            assertTrue(rgb == 0 || rgb == 0x00FFFFFF);
            if (alpha > 0) {
                if (rgb == 0x00FFFFFF) sawLight = true;
                else sawDark = true;
            }
        }
        assertTrue(sawLight && sawDark);
    }
}
