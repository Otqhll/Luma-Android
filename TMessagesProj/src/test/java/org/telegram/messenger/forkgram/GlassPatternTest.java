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
}
