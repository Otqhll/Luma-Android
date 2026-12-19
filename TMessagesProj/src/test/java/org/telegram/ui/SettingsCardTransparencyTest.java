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
    public void clampsStoredValuesAndKeepsAtLeastThreeQuarterOpacity() {
        assertEquals(0, SettingsCardTransparency.clamp(Integer.MIN_VALUE));
        assertEquals(25, SettingsCardTransparency.clamp(Integer.MAX_VALUE));
        assertEquals(0.75f, SettingsCardTransparency.opacity(100), 0f);
        assertEquals(1f, SettingsCardTransparency.opacity(-10), 0f);
        assertTrue(SettingsCardTransparency.opacity(20) < SettingsCardTransparency.opacity(10));
    }
}
