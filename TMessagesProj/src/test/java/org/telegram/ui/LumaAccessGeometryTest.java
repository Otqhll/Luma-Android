package org.telegram.ui;

import org.junit.Test;
import static org.junit.Assert.*;

public class LumaAccessGeometryTest {
    @Test public void giftPreviewRestoresTextColumnOnNarrowLargeType() {
        for (int density : new int[]{1, 2, 3, 4}) {
            for (int width : new int[]{240, 280, 320, 360, 430, 640}) {
                for (int font : new int[]{100, 130, 160, 200}) {
                    int available = (width - 72) * density;
                    int floor = Math.max(112 * density, (int) Math.ceil(20 * density * font / 100f * 5.9f));
                    for (int artwork : new int[]{0, 44 * density, 52 * density}) {
                        final boolean stacked = LumaAccessGeometry.stackPreview(available, artwork, 10 * density, floor);
                        final int text = available - (stacked || artwork == 0 ? 0 : artwork + 10 * density);
                        assertTrue(text >= 0);
                        assertTrue(artwork == 0 || text >= Math.min(available, floor));
                        if (artwork > 0) assertEquals(stacked, text == available);
                    }
                }
            }
        }
        assertFalse(LumaAccessGeometry.stackPreview(288, 44, 10, 118));
        assertTrue(LumaAccessGeometry.stackPreview(248, 44, 10, 236));
        assertTrue(LumaAccessGeometry.stackPreview(168, 52, 10, 189));
        assertFalse(LumaAccessGeometry.stackPreview(168, 0, 10, 189));
    }

    @Test public void bothPhysicalDirectionsKeepArtAndTextApart() {
        for (int w : new int[]{168, 248, 288, 568}) {
            for (boolean artLeads : new boolean[]{true, false}) {
                int art = 52, gap = 10, label = w - art - gap;
                int ltrArt = LumaAccessGeometry.physicalStart(w, art, artLeads ? 0 : w - art, false);
                int ltrLabel = LumaAccessGeometry.physicalStart(w, label, artLeads ? art + gap : 0, false);
                int rtlArt = LumaAccessGeometry.physicalStart(w, art, artLeads ? 0 : w - art, true);
                int rtlLabel = LumaAccessGeometry.physicalStart(w, label, artLeads ? art + gap : 0, true);
                assertEquals(w - art, ltrArt + rtlArt);
                assertEquals(w - label, ltrLabel + rtlLabel);
                assertEquals(gap, artLeads ? ltrLabel - ltrArt - art : ltrArt - ltrLabel - label);
                assertEquals(gap, artLeads ? rtlArt - rtlLabel - label : rtlLabel - rtlArt - art);
            }
        }
    }

    @Test public void contactsStickyLetterUsesActualScaledPixelsWithinNativeGutter() {
        assertEquals(17f, LumaAccessGeometry.sectionLetterDp(51f, 3f), 0);
        assertEquals(22.1f, LumaAccessGeometry.sectionLetterDp(44.2f, 2f), .001f);
        assertEquals(28f, LumaAccessGeometry.sectionLetterDp(102f, 3f), 0);
        assertEquals(12f, LumaAccessGeometry.sectionLetterDp(16f, 2f), 0);
        assertEquals(17f, LumaAccessGeometry.sectionLetterDp(Float.NaN, 2f), 0);
        assertEquals(17f, LumaAccessGeometry.sectionLetterDp(34f, Float.NaN), 0);
        assertEquals(17f, LumaAccessGeometry.sectionLetterDp(34f, Float.POSITIVE_INFINITY), 0);
        assertEquals(17f, LumaAccessGeometry.sectionLetterDp(34f, 0f), 0);
        assertEquals(17f, LumaAccessGeometry.sectionLetterDp(34f, -2f), 0);
        assertTrue(LumaAccessGeometry.stackPreview(Integer.MIN_VALUE, 52, 10, 100));
    }
}
