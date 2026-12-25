package org.telegram.ui;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

public final class SettingsCardTransparencyTest {
    @Test
    public void defaultPreservesTheExactThemeColor() {
        assertEquals(1f, SettingsCardTransparency.opacity(0), 0f);
        assertEquals(0x7f102030, SettingsCardTransparency.color(0x7f102030, 0));
        assertEquals(0xfffafafa, SettingsCardTransparency.color(0xfffafafa, 0));
    }

    @Test
    public void glassTintRetainsRgbAndActsOnAlphaOnly() {
        assertEquals(0xbf102030, SettingsCardTransparency.color(0xff102030, 25));
        assertEquals(0x60102030, SettingsCardTransparency.color(0x80102030, 25));
        assertEquals(0xf2102030, SettingsCardTransparency.color(0xff102030, 5));
    }

    @Test
    public void clampsValuesAcrossTheFullTransparencyRange() {
        assertEquals(0, SettingsCardTransparency.clamp(Integer.MIN_VALUE));
        assertEquals(100, SettingsCardTransparency.clamp(Integer.MAX_VALUE));
        assertEquals(0f, SettingsCardTransparency.opacity(100), 0f);
        assertEquals(0x00102030, SettingsCardTransparency.color(0xff102030, 100));
        assertEquals(0x40102030, SettingsCardTransparency.color(0x80102030, 50));
        assertEquals(0.75f, SettingsCardTransparency.opacity(25), 0f);
        assertEquals(1f, SettingsCardTransparency.opacity(-10), 0f);
        assertTrue(SettingsCardTransparency.opacity(20) < SettingsCardTransparency.opacity(10));
    }

    @Test
    public void elevationHarmonyAndChromeAlphasStayBalanced() {
        assertEquals(0xffffffff, SettingsCardTransparency.elevatedSurface(0xffffffff, false, 0));
        assertEquals(0xffffffff, SettingsCardTransparency.elevatedSurface(0xffffffff, false, 50));
        assertTrue(SettingsCardTransparency.elevatedSurface(0xffe0e4ea, false, 80) != 0xffe0e4ea);
        int liftedOled = SettingsCardTransparency.elevatedSurface(0xff000000, true, 0);
        assertTrue((liftedOled & 0xff) > 0);
        assertEquals(0xff1f242d, SettingsCardTransparency.elevatedSurface(0xff1f242d, true, 0));
        assertTrue((SettingsCardTransparency.elevatedSurface(0xff1f242d, true, 60) & 0xff) > 0x2d);
        assertTrue((SettingsCardTransparency.rimTopColor(true, 60) >>> 24)
                > (SettingsCardTransparency.rimTopColor(true, 0) >>> 24));
        assertTrue((SettingsCardTransparency.rimTopColor(true, 40) >>> 24)
                > (SettingsCardTransparency.rimBottomColor(true, 40) >>> 24));
        assertTrue((SettingsCardTransparency.topSheenTopColor(false, 50) >>> 24)
                > (SettingsCardTransparency.topSheenMidColor(false, 50) >>> 24));
        assertTrue((SettingsCardTransparency.dividerColor(true, 0) >>> 24) > 0);
        assertEquals(0, SettingsCardTransparency.dropShadowColor(true, 100));
        assertTrue((SettingsCardTransparency.dropShadowColor(true, 0) >>> 24)
                > (SettingsCardTransparency.dropShadowColor(false, 0) >>> 24));
    }
}
