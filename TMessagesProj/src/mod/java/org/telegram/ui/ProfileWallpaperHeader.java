package org.telegram.ui;

import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Shader;
import android.view.View;

/** Reveal the existing, stationary wallpaper only through empty space beside the avatar.
 * The shader clamps back to the original opaque header on both sides: action bar, text
 * and scrolling contents keep precisely the stock background. Never decodes or redraws a photo. */
final class ProfileWallpaperHeader {
    private static final float[] STOPS = {0f, 0.14f, 0.30f, 0.48f, 0.68f, 0.86f, 1f};
    private static final int[] DARK_ALPHAS = {0x6E, 0x4A, 0x2E, 0x1B, 0x0F, 0x07, 0x02};
    private static final int[] LIGHT_ALPHAS = {0x7A, 0x52, 0x32, 0x1C, 0x0E, 0x05, 0x00};
    private static final float[] GLINT_STOPS = {0f, 0.42f, 1f};

    private final Paint paint = new Paint(Paint.DITHER_FLAG);
    private final Paint glintPaint = new Paint(Paint.DITHER_FLAG);
    private final Matrix transform = new Matrix();
    private final Matrix glintTransform = new Matrix();
    private final int[] scrimColors = new int[STOPS.length];
    private final int[] glintColors = new int[GLINT_STOPS.length];
    private LinearGradient tint;
    private LinearGradient glint;
    private int tintColor;
    private boolean tintDark;
    private float oldHeight = Float.NaN;
    private float oldGlintHeight = Float.NaN;

    static float transformedTop(View child) {
        return child.getY() + child.getPivotY() * (1f - child.getScaleY());
    }

    private static boolean isDark(int color) {
        double r = linearChannel((color >>> 16) & 255);
        double g = linearChannel((color >>> 8) & 255);
        double b = linearChannel(color & 255);
        return (0.2126 * r + 0.7152 * g + 0.0722 * b) <= 0.18;
    }

    private static double linearChannel(int value) {
        double c = value / 255.0;
        return c <= 0.04045 ? c / 12.92 : Math.pow((c + 0.055) / 1.055, 2.4);
    }

    boolean draw(Canvas canvas, int color, float width, float height, float top, float bottom) {
        // Do not turn malformed animation coordinates into usable pixels by clamping them.
        if (Float.isNaN(top) || Float.isInfinite(top)
                || Float.isNaN(bottom) || Float.isInfinite(bottom)
                || Float.isNaN(width) || Float.isInfinite(width)
                || Float.isNaN(height) || Float.isInfinite(height)) return false;
        top = Math.max(0, top);
        bottom = Math.min(height, bottom);
        // Fail closed on missing layout, a fading header or non-finite child coordinates.
        if (color >>> 24 != 255 || !(width > 0 && height >= 1f && bottom - top >= 1f)) return false;
        if (tint == null || color != tintColor) {
            tintColor = color;
            tintDark = isDark(color);
            final int rgb = color & 0x00ffffff;
            final int[] alphas = tintDark ? DARK_ALPHAS : LIGHT_ALPHAS;
            for (int i = 0; i < STOPS.length; i++) {
                scrimColors[i] = (alphas[i] << 24) | rgb;
            }
            tint = new LinearGradient(0f, 0f, 0f, 1f, scrimColors, STOPS, Shader.TileMode.CLAMP);
            paint.setShader(tint);
            oldHeight = Float.NaN;

            final int peak = tintDark ? 0x12 : 0x20;
            glintColors[0] = (peak << 24) | 0x00FFFFFF;
            glintColors[1] = ((peak / 3) << 24) | 0x00FFFFFF;
            glintColors[2] = 0x00FFFFFF;
            glint = new LinearGradient(0f, 0f, 0f, 1f, glintColors, GLINT_STOPS, Shader.TileMode.CLAMP);
            glintPaint.setShader(glint);
            oldGlintHeight = Float.NaN;
        }
        if (height != oldHeight) {
            oldHeight = height;
            transform.setScale(1f, height);
            tint.setLocalMatrix(transform);
        }
        canvas.drawRect(0, 0, width, height, paint);

        final float glintHeight = Math.min(height * 0.28f, width * 0.22f);
        if (glintHeight >= 1f) {
            if (glintHeight != oldGlintHeight) {
                oldGlintHeight = glintHeight;
                glintTransform.setScale(1f, glintHeight);
                glint.setLocalMatrix(glintTransform);
            }
            canvas.drawRect(0, 0, width, glintHeight, glintPaint);
        }
        return true;
    }
}
