package org.telegram.ui;

import org.junit.Test;
import static org.junit.Assert.*;

public class WallpaperCompareGeometryTest {
    @Test public void originalExpandsFromReadingStart() {
        assertEquals(80f, WallpaperCompareGeometry.divider(400, 20, false), .001f);
        assertEquals(320f, WallpaperCompareGeometry.divider(400, 20, true), .001f);
        assertEquals(0f, WallpaperCompareGeometry.divider(400, -1, false), 0f);
        assertEquals(0f, WallpaperCompareGeometry.divider(400, 101, true), 0f);
    }

    @Test public void touchAndSliderUseSameCoordinateSpace() {
        for (boolean rtl : new boolean[]{false, true}) {
            for (int fraction = 0; fraction <= 100; fraction++) {
                float x = WallpaperCompareGeometry.divider(401, fraction, rtl);
                assertEquals(fraction, WallpaperCompareGeometry.beforePercent(401, x, rtl));
            }
        }
        assertEquals(0, WallpaperCompareGeometry.beforePercent(100, -1f, false));
        assertEquals(0, WallpaperCompareGeometry.beforePercent(100, 101f, true));
    }
}
