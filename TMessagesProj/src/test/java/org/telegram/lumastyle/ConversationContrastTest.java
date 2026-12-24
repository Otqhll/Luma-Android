package org.telegram.lumastyle;

import org.junit.Test;
import static org.junit.Assert.*;

public class ConversationContrastTest {
    private static double lum(int c) {
        double[] weights = {.2126, .7152, .0722};
        double sum = 0;
        for (int i = 0; i < 3; i++) {
            double channel = ((c >> (16 - 8 * i)) & 255) / 255.0;
            sum += weights[i] * (channel <= .04045 ? channel / 12.92 : Math.pow((channel + .055) / 1.055, 2.4));
        }
        return sum;
    }

    private static int mix(int top, int under, int alpha) {
        int c = 0xff000000;
        for (int i = 0; i <= 16; i += 8) {
            double a = alpha / 255.0;
            c |= (int) Math.round(((top >> i) & 255) * a + ((under >> i) & 255) * (1 - a)) << i;
        }
        return c;
    }

    private static double ratio(int a, int b) {
        double x = lum(a) + .05, y = lum(b) + .05;
        return Math.max(x / y, y / x);
    }

    @Test public void photoColorsRemainLegibleOnDarkLightAndColoredThemes() {
        int[][] themes = {
                {0xff1d2834, 0xffe6edf5}, {0xfffaf8ff, 0xff19181c},
                {0xff35443a, 0xffeefade}, {0xffc7d4ee, 0xff202b47},
                {0xff22313a, 0xd8fafafa}
        };
        for (int[] theme : themes) {
            for (int requested : new int[]{0, 40, 100, 145, 178, 210, 235, 255}) {
                int safe = ConversationContrast.readableAlpha(theme[0], theme[1], requested, 4.5);
                assertTrue(safe >= requested && safe <= 255);
                for (int r = 0; r <= 255; r += 51) for (int g = 0; g <= 255; g += 51)
                    for (int b = 0; b <= 255; b += 51) {
                        int actualSurface = mix(theme[0], (r << 16) | (g << 8) | b, safe);
                        int ink = mix(theme[1], actualSurface, theme[1] >>> 24);
                        assertTrue(ratio(actualSurface, ink) >= 4.5);
                    }
            }
        }
    }

    @Test public void doesNotFlattenAnAlreadyReadableOrUnachievableTheme() {
        assertEquals(230, ConversationContrast.readableAlpha(0xff171717, 0xfff8f8f8, 230, 4.5));
        assertEquals(130, ConversationContrast.readableAlpha(0xff777777, 0xff888888, 130, 4.5));
        assertEquals(255, ConversationContrast.readableAlpha(0xff222222, 0xffffffff, 999, 4.5));
    }

    @Test public void bubbleCacheTracksThemeAndRespectsTransparentOrOpaqueOverrides() {
        ConversationContrast.BubbleCache cache = new ConversationContrast.BubbleCache();
        float safe = cache.alpha(0xff223141, 0xffffffff, 0xffc7d7e7, .40f);
        assertTrue(safe > .40f && safe < 1f);
        assertEquals(safe, cache.alpha(0xff223141, 0xffffffff, 0xffc7d7e7, .40f), 0f);
        float strongerStamp = cache.alpha(0xff223141, 0xffffffff, 0xff9aaabc, .40f);
        assertTrue(strongerStamp >= safe);
        assertEquals(.40f, cache.alpha(0x80223141, 0xffffffff, 0xffc7d7e7, .40f), 0f);
        assertEquals(1f, cache.alpha(0xff223141, 0xffffffff, 0xffc7d7e7, 1f), 0f);
        assertEquals(Math.round(.40f * 255f) / 255f,
                cache.alpha(0xff808080, 0xff888888, 0xff888888, .40f), 0f);
    }

    @Test public void bubbleCacheClampsOutOfRangeAndGuardsNonFiniteOpacity() {
        ConversationContrast.BubbleCache cache = new ConversationContrast.BubbleCache();
        assertEquals(1f, cache.alpha(0x80223141, 0xffffffff, 0xffc7d7e7, 1.5f), 0f);
        assertEquals(1f, cache.alpha(0x80223141, 0xffffffff, 0xffc7d7e7, Float.POSITIVE_INFINITY), 0f);
        assertEquals(0f, cache.alpha(0x80223141, 0xffffffff, 0xffc7d7e7, -0.2f), 0f);
        assertEquals(0f, cache.alpha(0x80223141, 0xffffffff, 0xffc7d7e7, Float.NEGATIVE_INFINITY), 0f);
        assertEquals(1f, cache.alpha(0x80223141, 0xffffffff, 0xffc7d7e7, Float.NaN), 0f);

        assertEquals(1f, cache.alpha(0xff223141, 0xffffffff, 0xffc7d7e7, Float.NaN), 0f);
        assertEquals(1f, cache.alpha(0xff223141, 0xffffffff, 0xffc7d7e7, 1.5f), 0f);
        assertEquals(1f, cache.alpha(0xff223141, 0xffffffff, 0xffc7d7e7, Float.POSITIVE_INFINITY), 0f);

        float zeroBoosted = cache.alpha(0xff223141, 0xffffffff, 0xffc7d7e7, 0f);
        assertTrue(zeroBoosted > 0f && zeroBoosted < 1f);
        assertEquals(zeroBoosted, cache.alpha(0xff223141, 0xffffffff, 0xffc7d7e7, -0.2f), 0f);
        assertEquals(zeroBoosted, cache.alpha(0xff223141, 0xffffffff, 0xffc7d7e7, Float.NEGATIVE_INFINITY), 0f);

        assertEquals(0f, cache.alpha(0xff808080, 0xff888888, 0xff888888, -0.2f), 0f);
        assertEquals(1f, cache.alpha(0xff808080, 0xff888888, 0xff888888, 1.5f), 0f);
    }

    @Test public void readableAlphaHandlesTrivialNonFiniteAndExactBoundaryRatios() {
        assertEquals(0, ConversationContrast.readableAlpha(0xff111111, 0xff808080, 0, 1.0));
        assertEquals(42, ConversationContrast.readableAlpha(0xff111111, 0xff808080, 42, 0.5));
        assertEquals(42, ConversationContrast.readableAlpha(0xff111111, 0xff808080, 42, 0.0));
        assertEquals(42, ConversationContrast.readableAlpha(0xff111111, 0xff808080, 42, -2.0));
        assertEquals(42, ConversationContrast.readableAlpha(0xff111111, 0xffffffff, 42, Double.NaN));
        assertEquals(42, ConversationContrast.readableAlpha(0xff111111, 0xffffffff, 42, Double.POSITIVE_INFINITY));
        assertEquals(0, ConversationContrast.readableAlpha(0xff808080, 0xff888888, -50, 4.5));

        // 0xff000000 on 0xff757575 has contrast > 4.5 only at full/near-full opacity; verify 255 works cleanly.
        double exact = ratio(0xff000000, 0xff757575);
        int alpha = ConversationContrast.readableAlpha(0xff757575, 0xff000000, 100, exact);
        assertTrue(alpha >= 100 && alpha <= 255);
        for (int bg : new int[]{0xff000000, 0xffffffff, 0xff808080}) {
            int surface = mix(0xff757575, bg, alpha);
            assertTrue(ratio(surface, 0xff000000) + 1e-9 >= exact);
        }
    }
}
