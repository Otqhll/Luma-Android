package org.telegram.ui;

import org.junit.Test;
import org.telegram.ui.Components.WallpaperMotion;
import static org.junit.Assert.*;

public class WallpaperMotionTest {
    @Test public void cameraNeverExposesEdges() {
        for (float drag = -1.35f; drag <= 1.35f; drag += .05f) {
            for (int i = 0; i <= 3600; i += 4) {
                assertTrue(Math.abs(WallpaperMotion.x(i / 30f, drag)) <= 1);
                assertTrue(Math.abs(WallpaperMotion.y(i / 30f, drag)) <= 1);
            }
        }
        assertEquals(1f, WallpaperMotion.x(2, 1), 0);
        assertEquals(-1f, WallpaperMotion.y(7, -1), 0);
        assertNotEquals(WallpaperMotion.x(0, 0), WallpaperMotion.x(2, 0), .1f);
    }

    @Test public void releaseIgnoresStaleEventsAndBoundsSpeed() {
        assertEquals(0, WallpaperMotion.release(3, 4, 0), 0);
        assertEquals(0, WallpaperMotion.release(3, 4, 121), 0);
        assertTrue(WallpaperMotion.release(2, 30, 30) <= 4f);
        assertTrue(WallpaperMotion.release(0, -.01f, 16) < 0);
    }

    @Test public void sameGestureAtDifferentRefreshRates() {
        float a = 0, b = 0;
        for (int i = 0; i < 10; i++) a = WallpaperMotion.release(a, .016f, 16);
        for (int i = 0; i < 20; i++) b = WallpaperMotion.release(b, .008f, 8);
        assertEquals(a, b, .0001f);
    }

    @Test public void nonFiniteInputsStayFiniteAndBounded() {
        assertTrue(Float.isFinite(WallpaperMotion.x(Float.NaN, 0.25f)));
        assertTrue(Float.isFinite(WallpaperMotion.y(Float.POSITIVE_INFINITY, -0.25f)));
        assertTrue(Float.isFinite(WallpaperMotion.x(Float.NEGATIVE_INFINITY, Float.NaN)));
        assertTrue(Math.abs(WallpaperMotion.y(1.5f, Float.POSITIVE_INFINITY)) <= 1f);
        assertEquals(1f, WallpaperMotion.x(Float.NaN, 1f), 0f);

        assertEquals(0f, WallpaperMotion.release(Float.NaN, Float.NaN, 16), 0f);
        float recovered = WallpaperMotion.release(Float.POSITIVE_INFINITY, 0.02f, 16);
        assertTrue(Float.isFinite(recovered) && recovered > 0f);
        assertEquals(0f, WallpaperMotion.release(1f, Float.NaN, 16), 0f);
    }
}
