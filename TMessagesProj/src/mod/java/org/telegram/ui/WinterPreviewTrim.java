package org.telegram.ui;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;

import org.telegram.messenger.AndroidUtilities;

/** Static, local frost ornament. Never measures or modifies its host view or handles input. */
final class WinterPreviewTrim {
    private static final int FROST = 0xffe4faff;
    private static final int ICE_GLOW = 0x559de6ff;
    private static final int SILVER_RIM = 0x88b4e8f8;
    private final Paint stroke = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF bounds = new RectF();
    private final Path sparkle = new Path();

    WinterPreviewTrim() {
        stroke.setStyle(Paint.Style.STROKE);
        stroke.setStrokeCap(Paint.Cap.ROUND);
        fill.setStyle(Paint.Style.FILL);
    }

    void avatar(Canvas canvas, int width, int height) {
        final float unit = AndroidUtilities.dpf2(1);
        if (width < 44 * unit || height < 44 * unit || Math.abs(width - height) > 2 * unit) return;
        final float radius = Math.min(width, height) * .5f - 2.6f * unit;
        final float x = width * .5f, y = height * .5f;
        bounds.set(x - radius, y - radius, x + radius, y + radius);
        // Delicate frosted crown arcs + tiny 4-point sparkles, keeping lower/side actions unobstructed.
        paint(3.2f * unit, ICE_GLOW);
        canvas.drawArc(bounds, 206f, 44f, false, stroke);
        canvas.drawArc(bounds, 260f, 38f, false, stroke);
        paint(1.1f * unit, FROST);
        canvas.drawArc(bounds, 210f, 38f, false, stroke);
        canvas.drawArc(bounds, 264f, 32f, false, stroke);
        drawStar(canvas, x - radius * 0.44f, y - radius * 0.89f, 3.0f * unit);
        drawStar(canvas, x + radius * 0.40f, y - radius * 0.91f, 2.2f * unit);
    }

    void card(Canvas canvas, int width, int height) {
        final float unit = AndroidUtilities.dpf2(1);
        if (width < 100 * unit || height < 64 * unit) return;
        final float corner = 17 * unit;
        final float inset = 4 * unit;
        bounds.set(inset, inset, width - inset, height - inset);
        paint(1.2f * unit, SILVER_RIM);
        canvas.drawRoundRect(bounds, corner, corner, stroke);
        final int save = canvas.save();
        canvas.clipRect(0, 0, width, 11 * unit);
        paint(2.8f * unit, ICE_GLOW);
        canvas.drawRoundRect(bounds, corner, corner, stroke);
        paint(1.05f * unit, FROST);
        canvas.drawRoundRect(bounds, corner, corner, stroke);
        drawStar(canvas, inset + 16f * unit, inset + 1.8f * unit, 2.3f * unit);
        drawStar(canvas, width - inset - 16f * unit, inset + 1.8f * unit, 2.3f * unit);
        canvas.restoreToCount(save);
    }

    private void drawStar(Canvas canvas, float cx, float cy, float r) {
        float w = r * 0.25f;
        sparkle.rewind();
        sparkle.moveTo(cx, cy - r);
        sparkle.quadTo(cx + w, cy - w, cx + r, cy);
        sparkle.quadTo(cx + w, cy + w, cx, cy + r);
        sparkle.quadTo(cx - w, cy + w, cx - r, cy);
        sparkle.quadTo(cx - w, cy - w, cx, cy - r);
        sparkle.close();
        fill.setColor(ICE_GLOW);
        canvas.drawCircle(cx, cy, r * 1.15f, fill);
        fill.setColor(FROST);
        canvas.drawPath(sparkle, fill);
    }

    private void paint(float width, int color) {
        stroke.setStrokeWidth(width);
        stroke.setColor(color);
    }
}
