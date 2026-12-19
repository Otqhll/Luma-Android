package org.telegram.lumaassistant;

import android.graphics.Color;
import androidx.core.graphics.ColorUtils;

/** A static tint and opaque label colors with contrast independent of wallpaper pixels. */
final class AssistantWallpaperInk {
    private static final double TARGET = 4.5;
    private AssistantWallpaperInk() {}

    static int scrim(int page) {
        // Reveal artwork in the margins without sampling or snapshotting private wallpaper.
        for (int alpha = 156; alpha < 255; alpha += 8) {
            int tint = ColorUtils.setAlphaComponent(page, alpha);
            int low = ColorUtils.compositeColors(tint, Color.BLACK);
            int high = ColorUtils.compositeColors(tint, Color.WHITE);
            if (Math.max(contrast(Color.BLACK, low, high), contrast(Color.WHITE, low, high)) >= TARGET + .08) {
                return tint;
            }
        }
        return ColorUtils.setAlphaComponent(page, 255);
    }

    static int onScrim(int color, int tint) {
        int low = ColorUtils.compositeColors(tint, Color.BLACK);
        int high = ColorUtils.compositeColors(tint, Color.WHITE);
        int preferred = ColorUtils.setAlphaComponent(color, 255);
        if (contrast(preferred, low, high) >= TARGET) return preferred;
        int target = contrast(Color.WHITE, low, high) >= contrast(Color.BLACK, low, high) ? Color.WHITE : Color.BLACK;
        // Only shift as far as necessary, preserving the Studio accent when possible.
        float a = 0f, b = 1f;
        for (int i = 0; i < 9; i++) {
            float mid = (a + b) * .5f;
            if (contrast(ColorUtils.blendARGB(preferred, target, mid), low, high) >= TARGET) b = mid;
            else a = mid;
        }
        return ColorUtils.blendARGB(preferred, target, b);
    }

    private static double contrast(int text, int low, int high) {
        double luminance = ColorUtils.calculateLuminance(text);
        // Any actual wallpaper pixel after tinting lies between these two luminances.
        if (luminance >= ColorUtils.calculateLuminance(high)) return ColorUtils.calculateContrast(text, high);
        if (luminance <= ColorUtils.calculateLuminance(low)) return ColorUtils.calculateContrast(text, low);
        return 1.0;
    }
}
