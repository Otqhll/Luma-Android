package org.telegram.ui;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;

import org.telegram.messenger.AndroidUtilities;

/** Static, local edge ornament. Never measures or modifies its host view or handles input. */
final class WinterPreviewTrim {
    private static final int FROST = 0xffc7f5ff;
    private static final int EVERGREEN = 0xff144256;
    private final Paint stroke = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF bounds = new RectF();

    WinterPreviewTrim() {
        stroke.setStyle(Paint.Style.STROKE);
        stroke.setStrokeCap(Paint.Cap.ROUND);
    }

    void avatar(Canvas canvas, int width, int height) {
        final float unit = AndroidUtilities.dpf2(1);
        if (width < 44 * unit || height < 44 * unit || Math.abs(width - height) > 2 * unit) return;
        final float radius = Math.min(width, height) * .5f - 3.5f * unit;
        final float x = width * .5f, y = height * .5f;
        bounds.set(x - radius, y - radius, x + radius, y + radius);
        // Keep the side and lower edge clear for the profile's native actions and status.
        paint(2.6f * unit, EVERGREEN);
        canvas.drawArc(bounds, 200f, 35f, false, stroke);
        canvas.drawArc(bounds, 257f, 40f, false, stroke);
        paint(1.05f * unit, FROST);
        canvas.drawArc(bounds, 200f, 35f, false, stroke);
        canvas.drawArc(bounds, 257f, 40f, false, stroke);
    }

    void card(Canvas canvas, int width, int height) {
        final float unit = AndroidUtilities.dpf2(1);
        if (width < 100 * unit || height < 64 * unit) return;
        final float corner = 17 * unit;
        final float inset = 4 * unit;
        // The labels and artwork are inset by 16dp; draw only a fine edge, below the children.
        bounds.set(inset, inset, width - inset, height - inset);
        paint(2.3f * unit, EVERGREEN);
        canvas.drawRoundRect(bounds, corner, corner, stroke);
        final int save = canvas.save();
        canvas.clipRect(0, 0, width, 11 * unit);
        paint(1.05f * unit, FROST);
        canvas.drawRoundRect(bounds, corner, corner, stroke);
        canvas.restoreToCount(save);
    }

    private void paint(float width, int color) {
        stroke.setStrokeWidth(width);
        stroke.setColor(color);
    }
}
