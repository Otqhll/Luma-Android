package org.telegram.ui;

import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Shader;

/** A single cached, directional tint behind the home list, not on top of text or avatars. */
final class HomeReadingLane {
    private static final float[] STOPS = {0f, 0.22f, 0.50f, 0.80f, 1f};
    private static final float[] WEIGHTS = {0f, 0.18f, 0.55f, 0.90f, 1f};

    private final Paint fill = new Paint(Paint.DITHER_FLAG);
    private final Matrix laneMatrix = new Matrix();
    private final int[] rampColors = new int[STOPS.length];
    private LinearGradient laneShader;
    private int oldWidth, oldHeight, oldRgb = -1, oldAlpha = -1;
    private float oldDensity;
    private boolean oldRtl;

    static boolean isDark(int rgb) {
        double r = linearChannel((rgb >>> 16) & 255);
        double g = linearChannel((rgb >>> 8) & 255);
        double b = linearChannel(rgb & 255);
        return (0.2126 * r + 0.7152 * g + 0.0722 * b) <= 0.18;
    }

    private static double linearChannel(int value) {
        double c = value / 255.0;
        return c <= 0.04045 ? c / 12.92 : Math.pow((c + 0.055) / 1.055, 2.4);
    }

    void draw(Canvas canvas, int width, int height, float density, boolean rtl, int surface, float transparency) {
        if (width <= 0 || height <= 0 || Float.isNaN(density) || Float.isInfinite(density) || density <= 0f) return;
        if (Float.isNaN(transparency)) return;
        // Keep the wallpaper free of a hazy vertical band at high transparency; ease in a subtle reading lane below.
        final float clamped = Math.max(0f, Math.min(1f, transparency));
        final int rgb = surface & 0x00ffffff;
        final float peak = isDark(rgb) ? 26f : 22f;
        final int alpha = Math.round((1f - clamped) * peak);
        if (alpha <= 0) return;
        if (laneShader == null || oldRgb != rgb || oldAlpha != alpha) {
            for (int i = 0; i < STOPS.length; i++) {
                rampColors[i] = (Math.round(alpha * WEIGHTS[i]) << 24) | rgb;
            }
            laneShader = new LinearGradient(0f, 0f, 1f, 0f, rampColors, STOPS, Shader.TileMode.CLAMP);
            fill.setShader(laneShader);
            oldRgb = rgb;
            oldAlpha = alpha;
            oldWidth = -1;
        }
        if (oldWidth != width || oldHeight != height || oldDensity != density || oldRtl != rtl) {
            final float aspect = width / (float) height;
            final float wideT = Math.max(0f, Math.min(1f, (aspect - 1.2f) / 1.4f));
            final float capFrac = 0.34f - 0.12f * wideT;
            final float dpCap = 128f - 24f * wideT;
            final float end = Math.max(1f, Math.min(width * capFrac, dpCap * density));
            laneMatrix.setScale(end, 1f);
            if (rtl) {
                laneMatrix.postRotate(180f, end * 0.5f, 0f);
                laneMatrix.postTranslate(width - end, 0f);
            }
            laneShader.setLocalMatrix(laneMatrix);
            oldWidth = width;
            oldHeight = height;
            oldDensity = density;
            oldRtl = rtl;
        }
        canvas.drawRect(0, 0, width, height, fill);
    }
}
