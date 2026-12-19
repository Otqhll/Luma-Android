package org.telegram.ui;

/** Keeps settings text readable: even at the highest setting the card remains 75% opaque. */
final class SettingsCardTransparency {
    static final int MAX_PERCENT = 25;
    static final int STEP_PERCENT = 5;

    private SettingsCardTransparency() {}

    static int clamp(int percent) {
        return Math.max(0, Math.min(MAX_PERCENT, percent));
    }

    static float opacity(int percent) {
        return 1f - clamp(percent) / 100f;
    }

    static int color(int color, int percent) {
        if (percent == 0) return color;
        return (Math.round((color >>> 24) * opacity(percent)) << 24) | (color & 0x00ffffff);
    }
}
