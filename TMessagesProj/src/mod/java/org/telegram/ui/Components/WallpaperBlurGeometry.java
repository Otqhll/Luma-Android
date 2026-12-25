package org.telegram.ui.Components;

/** The stronger the blur, the less detail needs to be rasterized before filtering. */
final class WallpaperBlurGeometry {
    private static final int[] MAX_EDGE = {640, 560, 480, 400, 340, 300};
    final int width, height, stackRadius, style;
    final float effectRadius;

    WallpaperBlurGeometry(int w, int h, int step, float chatRadius) {
        this(w, h, step, chatRadius, 0);
    }

    WallpaperBlurGeometry(int w, int h, int step, float chatRadius, int style) {
        this.style = style;
        int safeW = Math.max(1, w);
        int safeH = Math.max(1, h);
        int safeStep = Math.max(0, Math.min(MAX_EDGE.length - 1, step));
        // The narrowest rib needs several pixels even at maximum blur.
        int maxEdge = style == 0 ? MAX_EDGE[safeStep] : 640;
        float scale = Math.min(1f, (float) maxEdge / Math.max(safeW, safeH));
        width = Math.max(1, Math.round(safeW * scale));
        height = Math.max(1, Math.round(safeH * scale));
        if (style != 0) {
            float radius = safeStep * .002f * Math.min(width, height);
            stackRadius = safeStep == 0 ? 0 : Math.max(1, Math.round(radius));
            effectRadius = safeStep == 0 ? 0 : Math.max(.5f, radius * .71f);
            return;
        }
        stackRadius = safeStep == 0 ? 0 : Math.max(2, Math.round(safeStep * .0065f * Math.max(width, height)));
        // A triangular stack kernel has sigma ≈ 0.41r. Android's radius gives sigma ≈ 0.58r.
        // Chat already had its own RenderEffect strength in screen pixels.
        float safeChatRadius = (!Float.isNaN(chatRadius) && !Float.isInfinite(chatRadius)) ? chatRadius : 0f;
        effectRadius = safeChatRadius > 0 ? Math.max(.5f, safeChatRadius * scale) : stackRadius * .71f;
    }
}
