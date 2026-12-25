package org.telegram.ui;

/** Transparency changes the card background only, leaving labels and controls opaque. */
final class SettingsCardTransparency {
    static final int MAX_PERCENT = 100;
    static final int STEP_PERCENT = 5;
    static final float CARD_RADIUS_DP = 18f;
    static final float CARD_RIM_DP = 0.75f;
    static final float DIVIDER_DP = 0.6f;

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

    /** Subtle elevation harmonization so OLED-dark and frosted wallpaper cards never look flat or muddy. */
    static int elevatedSurface(int surface, boolean dark, int percent) {
        final int solid = surface | 0xff000000;
        final float fraction = clamp(percent) / 100f;
        if (dark) {
            final int r = (solid >>> 16) & 0xff;
            final int g = (solid >>> 8) & 0xff;
            final int b = solid & 0xff;
            final float oledLift = (r < 18 && g < 18 && b < 18) ? 0.032f : 0f;
            return blendRgb(solid, 0xffffffff, oledLift + fraction * 0.045f);
        }
        return fraction <= 0f ? solid : blendRgb(solid, 0xffffffff, fraction * 0.06f);
    }

    static int rimTopColor(boolean dark, int percent) {
        final float t = clamp(percent) / 100f;
        return dark ? argb(lerpAlpha(46, 76, t), 255, 255, 255)
                : argb(lerpAlpha(18, 28, t), 0, 0, 0);
    }

    static int rimMidColor(boolean dark, int percent) {
        final float t = clamp(percent) / 100f;
        return dark ? argb(lerpAlpha(20, 34, t), 255, 255, 255)
                : argb(lerpAlpha(20, 26, t), 0, 0, 0);
    }

    static int rimBottomColor(boolean dark, int percent) {
        final float t = clamp(percent) / 100f;
        return dark ? argb(lerpAlpha(12, 22, t), 255, 255, 255)
                : argb(lerpAlpha(28, 42, t), 0, 0, 0);
    }

    static int topSheenTopColor(boolean dark, int percent) {
        final float t = clamp(percent) / 100f;
        return dark ? argb(lerpAlpha(18, 34, t), 255, 255, 255)
                : argb(lerpAlpha(26, 60, t), 255, 255, 255);
    }

    static int topSheenMidColor(boolean dark, int percent) {
        final float t = clamp(percent) / 100f;
        return dark ? argb(lerpAlpha(6, 12, t), 255, 255, 255)
                : argb(lerpAlpha(8, 20, t), 255, 255, 255);
    }

    static int dividerColor(boolean dark, int percent) {
        final float t = clamp(percent) / 100f;
        return dark ? argb(lerpAlpha(22, 32, t), 255, 255, 255)
                : argb(lerpAlpha(18, 26, t), 0, 0, 0);
    }

    static int dropShadowColor(boolean dark, int percent) {
        final int alpha = Math.round((dark ? 36 : 16) * opacity(percent));
        return alpha <= 0 ? 0 : (alpha << 24);
    }

    private static int lerpAlpha(int opaque, int frosted, float t) {
        return Math.round(opaque + (frosted - opaque) * t);
    }

    private static int argb(int a, int r, int g, int b) {
        return (Math.max(0, Math.min(255, a)) << 24) | (r << 16) | (g << 8) | b;
    }

    private static int blendRgb(int base, int target, float t) {
        final float f = Math.max(0f, Math.min(1f, t));
        if (f <= 0f) return base;
        final int r = Math.round(((base >>> 16) & 0xff) + (((target >>> 16) & 0xff) - ((base >>> 16) & 0xff)) * f);
        final int g = Math.round(((base >>> 8) & 0xff) + (((target >>> 8) & 0xff) - ((base >>> 8) & 0xff)) * f);
        final int b = Math.round((base & 0xff) + ((target & 0xff) - (base & 0xff)) * f);
        return 0xff000000 | (r << 16) | (g << 8) | b;
    }
}
