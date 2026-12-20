package org.telegram.ui.Components;

/** The stronger the blur, the less detail needs to be rasterized before filtering. */
final class WallpaperBlurGeometry {
    private static final int[] MAX_EDGE = {0, 560, 480, 400, 340, 300};
    final int width, height, stackRadius, style;
    final float effectRadius;

    WallpaperBlurGeometry(int w, int h, int step, float chatRadius) {
        this(w, h, step, chatRadius, 0);
    }

    WallpaperBlurGeometry(int w, int h, int step, float chatRadius, int style) {
        this.style = style;
        // The narrowest rib needs several pixels even at maximum blur.
        int maxEdge = style == 0 ? MAX_EDGE[step] : 640;
        float scale = Math.min(1f, (float) maxEdge / Math.max(w, h));
        width = Math.max(1, Math.round(w * scale));
        height = Math.max(1, Math.round(h * scale));
        if (style != 0) {
            float radius = step * .002f * Math.min(width, height);
            stackRadius = step == 0 ? 0 : Math.max(1, Math.round(radius));
            effectRadius = step == 0 ? 0 : Math.max(.5f, radius * .71f);
            return;
        }
        stackRadius = step == 0 ? 0 : Math.max(2, Math.round(step * .0065f * Math.max(width, height)));
        // A triangular stack kernel has sigma ≈ 0.41r. Android's radius gives sigma ≈ 0.58r.
        // Chat already had its own RenderEffect strength in screen pixels.
        effectRadius = chatRadius > 0 ? Math.max(.5f, chatRadius * scale) : stackRadius * .71f;
    }
}
