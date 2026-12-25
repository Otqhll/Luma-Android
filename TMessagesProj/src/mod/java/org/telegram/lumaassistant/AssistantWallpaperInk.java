package org.telegram.lumaassistant;

import android.graphics.Color;
import androidx.core.graphics.ColorUtils;

/** A static tint and opaque label colors with contrast independent of wallpaper pixels. */
final class AssistantWallpaperInk {
    private static final double TARGET = 4.5;
    // Leave contrast headroom beyond 4.5:1 so secondary and accent labels retain distinct tone over wallpapers.
    private static final double SCRIM_HEADROOM = 6.5;
    private static final int MIN_SCRIM_ALPHA = 188;
    private AssistantWallpaperInk() {}

    static int scrim(int page) {
        // Binary-search the lowest alpha >= MIN_SCRIM_ALPHA that preserves visual hierarchy without sampling pixels.
        int lo = MIN_SCRIM_ALPHA, hi = 255;
        while (lo < hi) {
            int mid = (lo + hi) >>> 1;
            int tint = ColorUtils.setAlphaComponent(page, mid);
            int low = ColorUtils.compositeColors(tint, Color.BLACK);
            int high = ColorUtils.compositeColors(tint, Color.WHITE);
            double lowLum = ColorUtils.calculateLuminance(low);
            double highLum = ColorUtils.calculateLuminance(high);
            if (Math.max(contrast(0.0, Color.BLACK, low, lowLum, high, highLum),
                    contrast(1.0, Color.WHITE, low, lowLum, high, highLum)) >= SCRIM_HEADROOM) {
                hi = mid;
            } else {
                lo = mid + 1;
            }
        }
        return ColorUtils.setAlphaComponent(page, lo);
    }

    static int onScrim(int color, int tint) {
        int low = ColorUtils.compositeColors(tint, Color.BLACK);
        int high = ColorUtils.compositeColors(tint, Color.WHITE);
        double lowLum = ColorUtils.calculateLuminance(low);
        double highLum = ColorUtils.calculateLuminance(high);
        int preferred = ColorUtils.setAlphaComponent(color, 255);
        if (contrast(ColorUtils.calculateLuminance(preferred), preferred, low, lowLum, high, highLum) >= TARGET) {
            return preferred;
        }
        int target = contrast(1.0, Color.WHITE, low, lowLum, high, highLum)
                >= contrast(0.0, Color.BLACK, low, lowLum, high, highLum) ? Color.WHITE : Color.BLACK;
        // Only shift as far as necessary, preserving the Studio accent when possible.
        float a = 0f, b = 1f;
        for (int i = 0; i < 9; i++) {
            float mid = (a + b) * .5f;
            int candidate = ColorUtils.blendARGB(preferred, target, mid);
            if (contrast(ColorUtils.calculateLuminance(candidate), candidate, low, lowLum, high, highLum) >= TARGET) {
                b = mid;
            } else {
                a = mid;
            }
        }
        return ColorUtils.blendARGB(preferred, target, b);
    }

    private static double contrast(double luminance, int text, int low, double lowLum, int high, double highLum) {
        // Any actual wallpaper pixel after tinting lies between these two luminances.
        if (luminance >= highLum) return ColorUtils.calculateContrast(text, high);
        if (luminance <= lowLum) return ColorUtils.calculateContrast(text, low);
        return 1.0;
    }
}
