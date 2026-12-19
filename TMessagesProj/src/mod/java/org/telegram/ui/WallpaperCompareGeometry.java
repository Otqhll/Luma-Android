package org.telegram.ui;

/** Unambiguous geometry: the "before" share always starts at the reading direction's start. */
final class WallpaperCompareGeometry {
    static float divider(int width, int beforePercent, boolean rtl) {
        float fraction = Math.max(0, Math.min(100, beforePercent)) / 100f;
        return Math.max(0, width) * (rtl ? 1f - fraction : fraction);
    }

    static int beforePercent(int width, float x, boolean rtl) {
        if (width <= 0 || Float.isNaN(x)) return 50;
        float fraction = Math.max(0f, Math.min(1f, x / width));
        return Math.round(100f * (rtl ? 1f - fraction : fraction));
    }

    private WallpaperCompareGeometry() {}
}
