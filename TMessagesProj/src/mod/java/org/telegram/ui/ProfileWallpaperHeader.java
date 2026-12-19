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
    private static final float[] STOPS = {0f, .28f, .72f, 1f};
    private final Paint paint = new Paint(Paint.DITHER_FLAG);
    private final Matrix transform = new Matrix();
    private LinearGradient tint;
    private int tintColor;
    private float oldTop, oldBottom;

    static float transformedTop(View child) {
        return child.getY() + child.getPivotY() * (1f - child.getScaleY());
    }

    boolean draw(Canvas canvas, int color, float width, float height, float top, float bottom) {
        // Do not turn malformed animation coordinates into usable pixels by clamping them.
        if (Float.isInfinite(top) || Float.isInfinite(bottom)) return false;
        top = Math.max(0, top);
        bottom = Math.min(height, bottom);
        // Fail closed on missing layout, a fading header or non-finite child coordinates.
        if (color >>> 24 != 255 || !(width > 0 && bottom - top >= 1f)) return false;
        if (tint == null || color != tintColor) {
            tintColor = color;
            final int lightTint = (color & 0x00ffffff) | 0x30000000;
            tint = new LinearGradient(0, 0, 0, 1, new int[]{color, lightTint, lightTint, color},
                    STOPS, Shader.TileMode.CLAMP);
            paint.setShader(tint);
            oldTop = Float.NaN;
        }
        if (top != oldTop || bottom != oldBottom) {
            oldTop = top;
            oldBottom = bottom;
            transform.setScale(1f, bottom - top);
            transform.postTranslate(0f, top);
            tint.setLocalMatrix(transform);
        }
        canvas.drawRect(0, 0, width, height, paint);
        return true;
    }
}
