package org.telegram.messenger.forkgram;

import org.junit.Test;

import static org.junit.Assert.*;

public class LumaQuickModeTest {
    @Test
    public void snapshotRoundTripsAndClampsOutOfRangeValues() {
        LumaQuickMode.Snapshot base = new LumaQuickMode.Snapshot(false, false, true, 1, 5, 2, 80, true);
        String encoded = base.serialize();
        assertEquals(base, LumaQuickMode.Snapshot.parse(encoded));

        assertNull(LumaQuickMode.Snapshot.parse(null));
        assertNull(LumaQuickMode.Snapshot.parse(""));
        assertNull(LumaQuickMode.Snapshot.parse("1,0,1"));
        assertNull(LumaQuickMode.Snapshot.parse("2,0,1,1,5,2,80,1"));
        assertNull(LumaQuickMode.Snapshot.parse("1,0,1,bad,5,2,80,1"));

        LumaQuickMode.Snapshot clamped = LumaQuickMode.Snapshot.parse("1,0,1,9,9,-2,150,0");
        assertNotNull(clamped);
        assertEquals(2, clamped.rowDensity());
        assertEquals(5, clamped.transparencyStep());
        assertEquals(0, clamped.blurStep());
        assertEquals(100, clamped.cardTransparency());
    }

    @Test
    public void modesApplyExpectedReversibleProfilesWithoutMutatingBaseline() {
        LumaQuickMode.Snapshot base = new LumaQuickMode.Snapshot(false, false, true, 2, 5, 1, 90, true);

        LumaQuickMode.Snapshot work = LumaQuickMode.targetFor(LumaQuickMode.Mode.WORK, base);
        assertFalse(work.privacyEnabled());
        assertTrue(work.hideHomeStories());
        assertFalse(work.giftAnimations());
        assertEquals(0, work.rowDensity());
        assertFalse(work.winterLights());

        LumaQuickMode.Snapshot night = LumaQuickMode.targetFor(LumaQuickMode.Mode.NIGHT, base);
        assertEquals(2, night.transparencyStep());
        assertEquals(3, night.blurStep());
        assertEquals(55, night.cardTransparency());
        assertFalse(night.winterLights());

        LumaQuickMode.Snapshot rec = LumaQuickMode.targetFor(LumaQuickMode.Mode.RECORDING, base);
        assertTrue(rec.privacyEnabled());
        assertTrue(rec.hideHomeStories());
        assertFalse(rec.giftAnimations());

        assertEquals(base, LumaQuickMode.targetFor(LumaQuickMode.Mode.NONE, base));
        assertEquals(LumaQuickMode.Mode.RECORDING, LumaQuickMode.Mode.fromId("recording"));
        assertEquals(LumaQuickMode.Mode.NONE, LumaQuickMode.Mode.fromId("unknown"));
    }
}
