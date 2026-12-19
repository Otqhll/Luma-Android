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
        // The common wallpaper finish already provides most contrast at low transparency.
        // Leave the avatar edge especially open; protect timestamps as well as messages.
        final int alpha = LumaHomeContrast.laneAlpha(transparency);
        if (oldWidth != width || oldDensity != density || oldSurface != surface || oldRtl != rtl || oldAlpha != alpha) {
            final float start = Math.min(18f * density, width * 0.12f);
            final float end = Math.min(72f * density, width * 0.60f);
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
