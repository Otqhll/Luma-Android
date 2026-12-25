package org.telegram.ui.Components;

import org.junit.Test;
import static org.junit.Assert.*;

public class LumaHomeLayoutTest {
    @Test public void visibleSlotCentersMirrorInRtlAndAreOnePitchApart() {
        for (int dp : new int[]{240, 320, 393, 600, 900, 1280, 2560}) {
            for (float density : new float[]{1f, 1.5f, 2.75f, 4f}) {
                for (float pos : new float[]{0f, .22f, 3f, 3.6f, 8f}) {
                    for (float morph : new float[]{0f, .25f, .5f}) {
                        float w = dp * density, pitch = LumaHomeLayout.pitch(w, density, morph);
                        for (int i = 0; i < 9; i++) {
                            float ltr = LumaHomeLayout.center(w, density, pos, i, morph, false);
                            float rtl = LumaHomeLayout.center(w, density, pos, i, morph, true);
                            assertEquals(w - ltr, rtl, .002f);
                            float next = LumaHomeLayout.center(w, density, pos, i + 1, morph, false);
                            assertEquals(pitch, next - ltr, .002f);
                        }
                    }
                }
            }
        }
    }

    @Test public void expandedCardsHaveGutterAndExactSwipeDistance() {
        for (float w : new float[]{240, 320, 393, 600, 900}) {
            float pitch = LumaHomeLayout.pitch(w, 1f, 0f);
            float card = LumaHomeLayout.cardWidth(w, 1f);
            assertEquals(10, pitch - card, .001f);
            assertEquals(w / 2f, LumaHomeLayout.center(w, 1f, 1f + pitch / pitch, 2, 0f, false), 0);
        }
    }

    @Test public void wideRailsEnumerateEveryVisibleNeighbourAndRespectEmptyCollection() {
        assertEquals(0, LumaHomeLayout.visibleNeighbours(600, 1f, 0f, 0));
        assertEquals(0, LumaHomeLayout.visibleNeighbours(600, 1f, 0f, 1));
        assertEquals(0, LumaHomeLayout.visibleNeighbours(0, 1f, 0f, 20));
        assertTrue(LumaHomeLayout.visibleNeighbours(1800, 1f, 0f, 100) > 3);
        for (int width = 64; width <= 2560; width += 17) {
            for (float pos : new float[]{0f, 3.49f, 14f, 18.9f}) {
                for (float morph : new float[]{0f, .2f, .45f, .65f}) {
                    int reach = LumaHomeLayout.visibleNeighbours(width, 1f, morph, 21);
                    float radius = LumaHomeLayout.cardWidth(width, 1f) * .5f;
                    for (int i = 0; i < 21; i++) {
                        float cx = LumaHomeLayout.center(width, 1f, pos, i, morph, false);
                        if (cx + radius > 0 && cx - radius < width) {
                            assertTrue(Math.abs(i - Math.round(pos)) <= reach);
                        }
                    }
                }
            }
        }
    }

    @Test public void indicatorsRemainContainedWithManyFolders() {
        for (float d : new float[]{1, 2.5f, 4}) {
            for (int w : new int[]{36, 64, 240, 360, 960, 2560}) {
                int visible = LumaHomeLayout.indicatorCount(100, w * d, d);
                assertTrue(visible <= 9);
                if (visible > 0) assertTrue((16 + (visible - 1) * 9.5f) * d <= w * d - 16 * d);
            }
        }
        assertEquals(0, LumaHomeLayout.indicatorCount(1, 360, 1f));
        assertEquals(0, LumaHomeLayout.indicatorCount(100, 40f, 1f));
        assertEquals(0, LumaHomeLayout.indicatorCount(100, 45f, 1f));
        assertEquals(2, LumaHomeLayout.indicatorCount(100, 46f, 1f));
    }

    @Test public void indicatorTrackStaysStillOnElasticOverscroll() {
        for (int count : new int[]{0, 1, 2, 9, 23}) {
            assertEquals(0f, LumaHomeLayout.indicatorPosition(-.38f, count), 0);
            float last = Math.max(0, count - 1);
            assertEquals(last, LumaHomeLayout.indicatorPosition(last + .38f, count), 0);
        }
        assertEquals(2.4f, LumaHomeLayout.indicatorPosition(2.4f, 10), 0);
    }

    @Test public void idleSearchIsGoneBeforeCenterTextEntersToolbar() {
        assertEquals(1f, LumaHomeLayout.passiveSearchAlpha(1f), .00001f);
        assertEquals(0.5f, LumaHomeLayout.passiveSearchAlpha(.85f), .00001f);
        assertEquals(0f, LumaHomeLayout.passiveSearchAlpha(.69f), 0f);
        assertEquals(0f, LumaHomeLayout.passiveSearchAlpha(-1f), 0f);
        assertEquals(1f, LumaHomeLayout.passiveSearchAlpha(2f), 0f);
    }

    @Test public void nonFiniteAndNegativeInputsStayFiniteAndBounded() {
        assertEquals(0f, LumaHomeLayout.cardWidth(Float.NaN, 2f), 0f);
        assertEquals(0f, LumaHomeLayout.cardWidth(400f, -2f), 0f);
        assertEquals(0f, LumaHomeLayout.cardWidth(400f, Float.POSITIVE_INFINITY), 0f);

        assertEquals(1f, LumaHomeLayout.pitch(Float.NaN, Float.NaN, Float.NaN), 0f);
        assertTrue(Float.isFinite(LumaHomeLayout.pitch(400f, 2f, Float.NaN)));
        assertTrue(Float.isFinite(LumaHomeLayout.center(Float.NaN, 2f, Float.NaN, 1, Float.NaN, false)));

        assertEquals(0, LumaHomeLayout.visibleNeighbours(Float.NaN, 2f, 0f, 10));
        assertEquals(0, LumaHomeLayout.visibleNeighbours(400f, Float.POSITIVE_INFINITY, 0f, 10));
        assertTrue(LumaHomeLayout.visibleNeighbours(400f, 2f, Float.NaN, 10) > 0);

        assertEquals(0f, LumaHomeLayout.indicatorPosition(Float.NaN, 5), 0f);
        assertEquals(4f, LumaHomeLayout.indicatorPosition(Float.POSITIVE_INFINITY, 5), 0f);

        assertEquals(0, LumaHomeLayout.indicatorCount(5, Float.NaN, 1f));
        assertEquals(0, LumaHomeLayout.indicatorCount(5, 400f, Float.NaN));
        assertEquals(0, LumaHomeLayout.indicatorCount(5, Float.POSITIVE_INFINITY, 1f));

        assertEquals(0f, LumaHomeLayout.passiveSearchAlpha(Float.NaN), 0f);
    }
}
