package org.telegram.ui.Components;

/** The stronger the blur, the less detail needs to be rasterized before filtering. */
final class WallpaperBlurGeometry {
    private static final int[] MAX_EDGE = {0, 340, 256, 200, 176, 152};
    final int width, height, stackRadius;
    final float effectRadius;

    WallpaperBlurGeometry(int w, int h, int step, float chatRadius) {
        float scale = Math.min(1f, (float) MAX_EDGE[step] / Math.max(w, h));
        width = Math.max(1, Math.round(w * scale));
        height = Math.max(1, Math.round(h * scale));
        stackRadius = Math.max(2, Math.round(step * .015f * Math.max(width, height)));
        // A triangular stack kernel has sigma ≈ 0.41r. Android's radius gives sigma ≈ 0.58r.
        // Chat already had its own RenderEffect strength in screen pixels.
        effectRadius = chatRadius > 0 ? Math.max(.5f, chatRadius * scale) : stackRadius * .71f;
    }
}
