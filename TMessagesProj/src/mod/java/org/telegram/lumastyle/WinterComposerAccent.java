package org.telegram.lumastyle;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Rect;

import androidx.core.graphics.ColorUtils;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.ui.Components.LumaWinterLights;

/** Delicate translucent frost/garland trim inside the composer’s upper edge, below input children. */
public final class WinterComposerAccent {
    private static final Paint INK = new Paint(Paint.ANTI_ALIAS_FLAG);
    private static final Path SPARKLE = new Path();
    private static final Path CORD = new Path();
    private static final int[] ICY_COLORS = {0xff8ce8ff, 0xffeefaff, 0xff98f5df, 0xffeefaff, 0xff8ce8ff};
    private static final int[] WARM_COLORS = {0xffffd27d, 0xff7ef0c4, 0xfffff1d0, 0xffffa987, 0xffffd27d};
    private static final float[] OFFSETS = {-0.76f, -0.38f, 0f, 0.38f, 0.76f};

    private WinterComposerAccent() {}

    public static void draw(Canvas canvas, Rect island) {
        final float density = AndroidUtilities.density;
        if (canvas == null || island == null || !(density > 0)
                || island.width() < 144f * density || island.height() < 36f * density) {
            return;
        }
        final boolean icy = LumaWinterLights.isIcy();
        final float cx = island.exactCenterX();
        final float topY = island.top + 2.4f * density;
        final float span = Math.min(34f * density, island.width() * 0.24f);
        final float sag = 2.6f * density;

        // Ultra-fine curved silver wire
        CORD.rewind();
        CORD.moveTo(cx - span, topY);
        CORD.quadTo(cx, topY + sag, cx + span, topY);
        INK.setStyle(Paint.Style.STROKE);
        INK.setStrokeWidth(0.75f * density);
        INK.setStrokeCap(Paint.Cap.ROUND);
        INK.setColor(icy ? 0x55a8dcf0 : 0x55cbd6de);
        canvas.drawPath(CORD, INK);

        INK.setStyle(Paint.Style.FILL);
        int[] colors = icy ? ICY_COLORS : WARM_COLORS;
        for (int i = 0; i < OFFSETS.length; i++) {
            float offset = OFFSETS[i];
            float t = (offset + 1f) * 0.5f;
            float x = cx + offset * span;
            float y = (1 - t) * (1 - t) * topY + 2 * (1 - t) * t * (topY + sag) + t * t * topY;
            int col = colors[i];
            if (i == 2) {
                // Center 4-point sparkle star with soft glow
                float starR = 2.7f * density;
                INK.setColor(ColorUtils.setAlphaComponent(col, 68));
                canvas.drawCircle(x, y + 0.3f * density, starR * 1.45f, INK);
                drawSparkle(canvas, x, y + 0.3f * density, starR, col);
            } else {
                float r = 1.05f * density;
                INK.setColor(ColorUtils.setAlphaComponent(col, 72));
                canvas.drawCircle(x, y + 0.4f * density, r * 2.15f, INK);
                INK.setColor(col);
                canvas.drawCircle(x, y + 0.4f * density, r, INK);
                INK.setColor(0xd8ffffff);
                canvas.drawCircle(x - r * 0.25f, y + 0.15f * density, r * 0.36f, INK);
            }
        }
    }

    private static void drawSparkle(Canvas canvas, float x, float y, float r, int color) {
        float waist = r * 0.26f;
        SPARKLE.rewind();
        SPARKLE.moveTo(x, y - r);
        SPARKLE.quadTo(x + waist, y - waist, x + r, y);
        SPARKLE.quadTo(x + waist, y + waist, x, y + r);
        SPARKLE.quadTo(x - waist, y + waist, x - r, y);
        SPARKLE.quadTo(x - waist, y - waist, x, y - r);
        SPARKLE.close();
        INK.setColor(color);
        canvas.drawPath(SPARKLE, INK);
    }
}
