package org.telegram.ui;

import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Shader;

/** A single cached, directional tint behind the home list, not on top of text or avatars. */
final class HomeReadingLane {
    private final Paint fill = new Paint();
    private int oldWidth, oldSurface, oldAlpha;
    private float oldDensity;
    private boolean oldRtl;

    void draw(Canvas canvas, int width, int height, float density, boolean rtl, int surface, float transparency) {
        if (width <= 0 || height <= 0 || density <= 0f) return;
        // Keep the wallpaper free of a hazy vertical band at high transparency; add only a whisper fade at lower steps.
        final float clamped = Math.max(0f, Math.min(1f, transparency));
        final int alpha = Math.round((1f - clamped) * 20f);
        if (alpha <= 0) return;
        if (oldWidth != width || oldDensity != density || oldSurface != surface || oldRtl != rtl || oldAlpha != alpha) {
            final float start = 0f;
            final float end = Math.min(width * 0.28f, 110f * density);
            final int rgb = surface & 0x00ffffff;
            fill.setShader(new LinearGradient(rtl ? width - start : start, 0,
                    rtl ? width - end : end, 0, rgb, rgb | (alpha << 24), Shader.TileMode.CLAMP));
            oldWidth = width;
            oldDensity = density;
            oldSurface = surface;
            oldRtl = rtl;
            oldAlpha = alpha;
        }
        canvas.drawRect(0, 0, width, height, fill);
    }
}
