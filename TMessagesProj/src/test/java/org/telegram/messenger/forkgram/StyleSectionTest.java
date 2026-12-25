package org.telegram.messenger.forkgram;

import org.junit.Test;

import static org.junit.Assert.*;

public class StyleSectionTest {
    private ProfileJsonEnvelope current() {
        ProfileJsonEnvelope profile = new ProfileJsonEnvelope();
        profile.put("mode", 1);
        profile.put("preset", 8);
        profile.put("dockHeight", 48);
        profile.put("dockBounce", false);
        profile.put("badgeCompact", false);
        profile.put("badgeColor", 0);
        profile.put("avatarRing", true);
        profile.put("ringUnreadOnly", false);
        profile.put("ringWidth", 1);
        profile.put("accent", 0);
        profile.put("systemAccent", true);
        profile.put("uiSpeed", 100);
        profile.put("secFab", 0);
        profile.put("wpSyncChats", false);
        profile.put("wpSysFwd", false);
        return profile;
    }

    @Test public void dockCopyChangesOnlyRequestedFieldsAndRepeatingIsANoOp() {
        ProfileJsonEnvelope target = current();
        ProfileJsonEnvelope source = ProfileJsonEnvelope.read("""
                {"mode":0,"preset":0,"dockHeight":62,"dockBounce":true,"uiSpeed":80,"accent":-1}
                """, target);
        assertTrue(StyleSection.DOCK.copyInto(target, source));
        assertEquals(62, target.optInt("dockHeight", -1));
        assertTrue(target.optBoolean("dockBounce", false));
        assertEquals(1, target.optInt("mode", -1));
        assertEquals(8, target.optInt("preset", -1));
        assertEquals(100, target.optInt("uiSpeed", -1));
        assertEquals(0, target.optInt("accent", -1));
        assertFalse(StyleSection.DOCK.copyInto(target, source));
    }

    @Test public void badgeColorSurvivesRoundTripAndLegacyFieldsArePreserved() {
        ProfileJsonEnvelope target = current();
        ProfileJsonEnvelope source = ProfileJsonEnvelope.read("""
                {"badgeColor":-16777216,"badgeCompact":true,"systemAccent":false}
                """, target);
        assertTrue(StyleSection.AVATARS.copyInto(target, source));
        ProfileJsonEnvelope copy = ProfileJsonEnvelope.read(target.serialize(), current());
        assertEquals(0xff000000, copy.optInt("badgeColor", 0));
        assertTrue(copy.optBoolean("badgeCompact", false));
        assertTrue(copy.optBoolean("avatarRing", false));
        assertTrue(copy.optBoolean("systemAccent", false));
    }

    @Test public void outlineSettingsStayTogetherWithoutReplacingTheBadge() {
        ProfileJsonEnvelope target = current();
        ProfileJsonEnvelope source = ProfileJsonEnvelope.read("""
                {"avatarRing":true,"ringUnreadOnly":true,"ringWidth":3,"uiSpeed":120}
                """, target);
        assertTrue(StyleSection.AVATARS.copyInto(target, source));
        assertTrue(target.optBoolean("ringUnreadOnly", false));
        assertEquals(3, target.optInt("ringWidth", 0));
        assertEquals(0, target.optInt("badgeColor", -1));
        assertEquals(100, target.optInt("uiSpeed", -1));
        ProfileJsonEnvelope legacy = ProfileJsonEnvelope.read("{\"avatarRing\":false}", target);
        assertTrue(StyleSection.AVATARS.copyInto(target, legacy));
        assertFalse(target.optBoolean("avatarRing", true));
        assertTrue(target.optBoolean("ringUnreadOnly", false));
        assertEquals(3, target.optInt("ringWidth", 0));
    }

    @Test public void oldFixedAccentReplacesSystemAccentButEmptySectionDoesNothing() {
        ProfileJsonEnvelope target = current();
        assertFalse(StyleSection.COLORS.copyInto(target, new ProfileJsonEnvelope()));
        assertTrue(StyleSection.COLORS.copyInto(target, ProfileJsonEnvelope.read("{\"accent\":-1}", target)));
        assertFalse(target.optBoolean("systemAccent", true));
        assertEquals(-1, target.optInt("accent", 0));
    }

    @Test public void copyingAnyVisualSectionLeavesActionsAndWallpaperAccessAlone() {
        ProfileJsonEnvelope target = current();
        ProfileJsonEnvelope source = ProfileJsonEnvelope.read("""
                {"secFab":3,"wpSyncChats":true,"wpSysFwd":true,"mode":0,"preset":2}
                """, target);
        for (StyleSection section : StyleSection.values()) {
            assertFalse(section.name(), section.copyInto(target, source));
        }
        assertEquals(current().serialize(), target.serialize());
    }
}
