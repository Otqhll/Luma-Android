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
}
