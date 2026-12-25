package org.telegram.ui;

import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Shader;

import org.telegram.messenger.AndroidUtilities;

/** Static, local frost ornament. Never measures or modifies its host view or handles input. */
final class WinterPreviewTrim {
    private static final int FROST = 0xf0ecfcff;
    private static final int FROST_CORE = 0xffffffff;
    private static final int ICE_BLOOM = 0x2682d8ff;
    private static final int ICE_GLOW = 0x5c9de6ff;
    private static final int SILVER_RIM = 0x84b6e8fa;
    private final Paint stroke = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF bounds = new RectF();
    private final Path sparkle = new Path();
    private final Matrix shaderMatrix = new Matrix();
    private final LinearGradient rimShader = new LinearGradient(0f, 0f, 0f, 1f,
            new int[]{0xc2e4fbff, 0x62a8dcf2, 0x2482c4e4},
            new float[]{0f, 0.36f, 1f}, Shader.TileMode.CLAMP);
    private final LinearGradient sheenShader = new LinearGradient(0f, 0f, 0f, 1f,
            new int[]{0x44f0fdff, 0x189ae6ff, 0x00000000},
            new float[]{0f, 0.45f, 1f}, Shader.TileMode.CLAMP);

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
        // Layered frosted crown bloom + beveled icy highlight arcs, leaving lower/side actions clear.
        stroke.setShader(null);
        paint(4.8f * unit, ICE_BLOOM);
        canvas.drawArc(bounds, 204f, 48f, false, stroke);
        canvas.drawArc(bounds, 258f, 42f, false, stroke);
        paint(2.6f * unit, ICE_GLOW);
        canvas.drawArc(bounds, 207f, 42f, false, stroke);
        canvas.drawArc(bounds, 261f, 36f, false, stroke);
        final float inner = radius - 1.1f * unit;
        bounds.set(x - inner, y - inner, x + inner, y + inner);
        paint(0.75f * unit, SILVER_RIM);
        canvas.drawArc(bounds, 214f, 34f, false, stroke);
        canvas.drawArc(bounds, 265f, 28f, false, stroke);
        bounds.set(x - radius, y - radius, x + radius, y + radius);
        paint(1.1f * unit, FROST);
        canvas.drawArc(bounds, 210f, 38f, false, stroke);
        canvas.drawArc(bounds, 264f, 32f, false, stroke);
        drawStar(canvas, x - radius * 0.44f, y - radius * 0.89f, 3.2f * unit, true);
        drawStar(canvas, x + radius * 0.40f, y - radius * 0.91f, 2.3f * unit, false);
        drawIceDot(canvas, x - radius * 0.04f, y - radius * 0.99f, 0.72f * unit);
    }

    void card(Canvas canvas, int width, int height) {
        final float unit = AndroidUtilities.dpf2(1);
        if (width < 100 * unit || height < 64 * unit) return;
        final float corner = 17 * unit;
        final float inset = 4 * unit;
        bounds.set(inset, inset, width - inset, height - inset);
        // Subtle gradient silver-ice perimeter bevel (zero allocations via reused unit shader matrix).
        shaderMatrix.setScale(1f, bounds.height());
        shaderMatrix.postTranslate(0f, bounds.top);
        rimShader.setLocalMatrix(shaderMatrix);
        stroke.setShader(rimShader);
        stroke.setStrokeWidth(1.2f * unit);
        stroke.setColor(0xffffffff);
        canvas.drawRoundRect(bounds, corner, corner, stroke);
        stroke.setShader(null);

        final int save = canvas.save();
        try {
            canvas.clipRect(0, 0, width, 11 * unit);
            // Delicate frosted icy sheen wash along the upper crown lip.
            shaderMatrix.setScale(1f, 10f * unit);
            shaderMatrix.postTranslate(0f, inset);
            sheenShader.setLocalMatrix(shaderMatrix);
            fill.setShader(sheenShader);
            fill.setColor(0xffffffff);
            canvas.drawRoundRect(bounds, corner, corner, fill);
            fill.setShader(null);

            paint(4.4f * unit, ICE_BLOOM);
            canvas.drawRoundRect(bounds, corner, corner, stroke);
            paint(2.4f * unit, ICE_GLOW);
            canvas.drawRoundRect(bounds, corner, corner, stroke);
            paint(1.05f * unit, FROST);
            canvas.drawRoundRect(bounds, corner, corner, stroke);
            drawStar(canvas, inset + 16f * unit, inset + 1.8f * unit, 2.4f * unit, false);
            drawStar(canvas, width - inset - 16f * unit, inset + 1.8f * unit, 2.4f * unit, false);
            // Subtle secondary corner curve sparkles and inner lip micro-glints kept inside the 11dp clip.
            drawStar(canvas, inset + 7.5f * unit, inset + 2.9f * unit, 1.45f * unit, false);
            drawStar(canvas, width - inset - 7.5f * unit, inset + 2.9f * unit, 1.45f * unit, false);
            drawIceDot(canvas, inset + 27f * unit, inset + 0.55f * unit, 0.68f * unit);
            drawIceDot(canvas, width - inset - 27f * unit, inset + 0.55f * unit, 0.68f * unit);
            drawStar(canvas, width * 0.5f, inset + 1.1f * unit, 1.7f * unit, false);
        } finally {
            canvas.restoreToCount(save);
        }
    }

    private void drawIceDot(Canvas canvas, float cx, float cy, float coreRadius) {
        fill.setShader(null);
        fill.setColor(ICE_GLOW);
        canvas.drawCircle(cx, cy, coreRadius * 2.15f, fill);
        fill.setColor(FROST_CORE);
        canvas.drawCircle(cx, cy, coreRadius, fill);
    }

    private void drawStar(Canvas canvas, float cx, float cy, float r, boolean crossGlint) {
        float w = r * 0.24f;
        sparkle.rewind();
        sparkle.moveTo(cx, cy - r);
        sparkle.quadTo(cx + w, cy - w, cx + r, cy);
        sparkle.quadTo(cx + w, cy + w, cx, cy + r);
        sparkle.quadTo(cx - w, cy + w, cx - r, cy);
        sparkle.quadTo(cx - w, cy - w, cx, cy - r);
        sparkle.close();
        fill.setShader(null);
        fill.setColor(ICE_BLOOM);
        canvas.drawCircle(cx, cy, r * 1.55f, fill);
        fill.setColor(ICE_GLOW);
        canvas.drawCircle(cx, cy, r * 0.95f, fill);
        if (crossGlint) {
            float d = r * 0.58f;
            stroke.setShader(null);
            paint(Math.max(0.6f, r * 0.16f), SILVER_RIM);
            canvas.drawLine(cx - d, cy - d, cx + d, cy + d, stroke);
            canvas.drawLine(cx - d, cy + d, cx + d, cy - d, stroke);
        }
        fill.setColor(FROST);
        canvas.drawPath(sparkle, fill);
        fill.setColor(FROST_CORE);
        canvas.drawCircle(cx, cy, Math.max(0.6f, r * 0.24f), fill);
    }

    private void paint(float width, int color) {
        stroke.setStrokeWidth(width);
        stroke.setColor(color);
    }
}
