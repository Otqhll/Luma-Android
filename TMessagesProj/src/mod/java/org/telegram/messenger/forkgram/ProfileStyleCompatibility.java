package org.telegram.messenger.forkgram;

/** Restores current appearance settings and their older boolean equivalents independently of the parser. */
final class ProfileStyleCompatibility {
    private ProfileStyleCompatibility() {}

    static int secondaryAction(ProfileJsonEnvelope profile, int current, int hidden, int stories) {
        if (profile == null) return current;
        boolean hide = profile.optBoolean("fabHideStories", current == hidden);
        int legacyAction = hide ? hidden : current == hidden ? stories : current;
        return profile.optInt("secFab", legacyAction);
    }

    static TouchEffect wallpaperTouch(ProfileJsonEnvelope profile, int currentStyle, boolean currentEnabled,
                                      int off, int defaultOn, int maxStyle) {
        int safeCurrent = clampStyle(currentStyle, off, maxStyle);
        if (profile == null) return new TouchEffect(safeCurrent, safeCurrent != off && currentEnabled);
        if (profile.has("wpTouchFx")) {
            int style = clampStyle(profile.optInt("wpTouchFx", safeCurrent), off, maxStyle);
            // A disabled effect keeps its selected style so it can be re-enabled later.
            return new TouchEffect(style, style != off && profile.optBoolean("wpRipples", true));
        }
        boolean enabled = profile.optBoolean("wpRipples", currentEnabled);
        int style = profile.has("wpRipples") && enabled && safeCurrent == off
                ? clampStyle(defaultOn, off, maxStyle) : safeCurrent;
        return new TouchEffect(style, enabled);
    }

    private static int clampStyle(int style, int min, int max) {
        return Math.max(min, Math.min(max, style));
    }

    static final class TouchEffect {
        final int style;
        final boolean enabled;

        TouchEffect(int style, boolean enabled) {
            this.style = style;
            this.enabled = enabled;
        }
    }
}
