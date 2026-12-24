package org.telegram.messenger.forkgram;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public final class ProfileStyleCompatibilityTest {
    private static final int STORIES = 0;
    private static final int CONTROL_CENTER = 1;
    private static final int HIDDEN = 4;
    private static final int OFF = 0;
    private static final int SPARKS = 1;
    private static final int AURA = 2;
    private static final int PRISM = 4;

    @Test
    public void currentProfileKeepsDisabledEffectAndItsRememberedStyle() {
        ProfileJsonEnvelope profile = new ProfileJsonEnvelope();
        profile.put("wpTouchFx", PRISM);
        profile.put("wpRipples", false);

        ProfileStyleCompatibility.TouchEffect result = restoreTouch(profile, OFF, false);
        assertEquals(PRISM, result.style);
        assertFalse(result.enabled);
    }

    @Test
    public void missingTouchSettingsKeepCurrentEffectAndToggle() {
        ProfileStyleCompatibility.TouchEffect result = restoreTouch(new ProfileJsonEnvelope(), AURA, true);
        assertEquals(AURA, result.style);
        assertTrue(result.enabled);
        result = restoreTouch(new ProfileJsonEnvelope(), PRISM, false);
        assertEquals(PRISM, result.style);
        assertFalse(result.enabled);
    }

    @Test
    public void legacyToggleDoesNotLoseASelectedEffect() {
        ProfileJsonEnvelope legacy = new ProfileJsonEnvelope();
        legacy.put("wpRipples", false);
        ProfileStyleCompatibility.TouchEffect disabled = restoreTouch(legacy, PRISM, true);
        assertEquals(PRISM, disabled.style);
        assertFalse(disabled.enabled);

        legacy.put("wpRipples", true);
        ProfileStyleCompatibility.TouchEffect reenabled = restoreTouch(legacy, disabled.style, disabled.enabled);
        assertEquals(PRISM, reenabled.style);
        assertTrue(reenabled.enabled);

        ProfileStyleCompatibility.TouchEffect initial = restoreTouch(legacy, OFF, false);
        assertEquals(SPARKS, initial.style);
        assertTrue(initial.enabled);
    }

    @Test
    public void modernEffectWithoutToggleStillSelectsAnEnabledEffect() {
        ProfileJsonEnvelope modern = new ProfileJsonEnvelope();
        modern.put("wpTouchFx", 12);
        ProfileStyleCompatibility.TouchEffect enabled = restoreTouch(modern, OFF, false);
        assertEquals(PRISM, enabled.style);
        assertTrue(enabled.enabled);

        modern.put("wpTouchFx", OFF);
        ProfileStyleCompatibility.TouchEffect disabled = restoreTouch(modern, PRISM, true);
        assertEquals(OFF, disabled.style);
        assertFalse(disabled.enabled);
    }

    @Test
    public void oldShowStoriesUnhidesASuppressedButtonWithoutChangingAVisibleChoice() {
        ProfileJsonEnvelope profile = new ProfileJsonEnvelope();
        assertEquals(HIDDEN, restoreSecondaryAction(profile, HIDDEN));

        profile.put("fabHideStories", false);
        assertEquals(STORIES, restoreSecondaryAction(profile, HIDDEN));
        assertEquals(CONTROL_CENTER, restoreSecondaryAction(profile, CONTROL_CENTER));

        profile.put("fabHideStories", true);
        assertEquals(HIDDEN, restoreSecondaryAction(profile, STORIES));
        profile.put("secFab", CONTROL_CENTER);
        assertEquals(CONTROL_CENTER, restoreSecondaryAction(profile, HIDDEN));
    }

    @Test
    public void nullProfilesOffStyleWithTrueToggleAndOutOfRangeCurrentClampCleanly() {
        assertEquals(CONTROL_CENTER, ProfileStyleCompatibility.secondaryAction(null, CONTROL_CENTER, HIDDEN, STORIES));

        ProfileStyleCompatibility.TouchEffect nullEffect =
                ProfileStyleCompatibility.wallpaperTouch(null, 99, true, OFF, SPARKS, PRISM);
        assertEquals(PRISM, nullEffect.style);
        assertTrue(nullEffect.enabled);

        ProfileStyleCompatibility.TouchEffect nullOff =
                ProfileStyleCompatibility.wallpaperTouch(null, OFF, true, OFF, SPARKS, PRISM);
        assertEquals(OFF, nullOff.style);
        assertFalse(nullOff.enabled);

        ProfileJsonEnvelope offWithTrueToggle = new ProfileJsonEnvelope();
        offWithTrueToggle.put("wpTouchFx", OFF);
        offWithTrueToggle.put("wpRipples", true);
        ProfileStyleCompatibility.TouchEffect resolvedOff = restoreTouch(offWithTrueToggle, PRISM, true);
        assertEquals(OFF, resolvedOff.style);
        assertFalse(resolvedOff.enabled);

        ProfileJsonEnvelope legacyWithOutOfRange = new ProfileJsonEnvelope();
        legacyWithOutOfRange.put("wpRipples", true);
        ProfileStyleCompatibility.TouchEffect clamped =
                ProfileStyleCompatibility.wallpaperTouch(legacyWithOutOfRange, 99, false, OFF, SPARKS, PRISM);
        assertEquals(PRISM, clamped.style);
        assertTrue(clamped.enabled);
    }

    private static ProfileStyleCompatibility.TouchEffect restoreTouch(ProfileJsonEnvelope profile, int style, boolean enabled) {
        return ProfileStyleCompatibility.wallpaperTouch(profile, style, enabled, OFF, SPARKS, PRISM);
    }

    private static int restoreSecondaryAction(ProfileJsonEnvelope profile, int current) {
        return ProfileStyleCompatibility.secondaryAction(profile, current, HIDDEN, STORIES);
    }
}
