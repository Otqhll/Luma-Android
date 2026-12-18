package org.telegram.messenger.forkgram;

/** Restores current appearance settings and their older boolean equivalents independently of the parser. */
final class ProfileStyleCompatibility {
    private ProfileStyleCompatibility() {}

    static int secondaryAction(ProfileJsonEnvelope profile, int current, int hidden, int stories) {
        boolean hide = profile.optBoolean("fabHideStories", current == hidden);
        int legacyAction = hide ? hidden : current == hidden ? stories : current;
        return profile.optInt("secFab", legacyAction);
    }

    static TouchEffect wallpaperTouch(ProfileJsonEnvelope profile, int currentStyle, boolean currentEnabled,
                                      int off, int defaultOn, int maxStyle) {
        if (profile.has("wpTouchFx")) {
            int style = Math.max(off, Math.min(maxStyle, profile.optInt("wpTouchFx", currentStyle)));
            // A disabled effect keeps its selected style so it can be re-enabled later.
            return new TouchEffect(style, profile.optBoolean("wpRipples", style != off));
        }
        boolean enabled = profile.optBoolean("wpRipples", currentEnabled);
        int style = profile.has("wpRipples") && enabled && currentStyle == off ? defaultOn : currentStyle;
        return new TouchEffect(style, enabled);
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
