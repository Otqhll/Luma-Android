package org.telegram.lumastyle;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.RadialGradient;
import android.graphics.Shader;
import android.view.View;

import androidx.core.graphics.ColorUtils;

import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Components.CustomUiDrawHelper;

/** Studio thumbnail using the same palette and surface tints as the preset. */
public final class AuraPreviewView extends View {
    private static final float[] AURA_STOPS = {0f, 0.45f, 1f};
    private static final float[] SPEC_STOPS = {0f, 0.5f, 1f};

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Matrix auraMatrix = new Matrix();
    private final int[] auraColors = new int[3];
    private final int[] specColors = new int[3];
    private RadialGradient auraShader;
    private LinearGradient specShader;
    private int cachedAuraAccent;
    private int cachedSpecColor;

    public AuraPreviewView(Context context) {
        super(context);
    }

    @Override protected void onDraw(Canvas canvas) {
        if (getWidth() <= 0 || getHeight() <= 0) return;
        boolean dark = Theme.isCurrentThemeDark();
        int base = Theme.getColor(Theme.key_windowBackgroundWhite);
        int accent = AuraPalette.accent();
        int ink = CustomUiDrawHelper.contrastText(base);
        int tint = AuraPalette.surface(base, accent, dark, false);
        int selected = AuraPalette.surface(base, accent, dark, true);
        int rim = ColorUtils.setAlphaComponent(dark ? 0xFFFFFFFF : ink, dark ? 28 : 22);
        float w = getWidth(), h = getHeight();
        float scale = Math.min(w / 100f, h / 82f);
        float offsetX = (w - 100f * scale) * 0.5f;
        float offsetY = (h - 82f * scale) * 0.5f;
        float barTop = offsetY + 68f * scale;
        canvas.drawColor(base);

        // Ambient radial washes behind the header and FAB area before the opaque full-bleed bar.
        RadialGradient aura = ensureAuraShader(accent);
        drawAura(canvas, aura, offsetX + 56f * scale, offsetY + 12f * scale,
                54f * scale, 25f * scale, dark ? 72 : 50);
        drawAura(canvas, aura, offsetX + 81f * scale, offsetY + 55f * scale,
                28f * scale, 22f * scale, dark ? 52 : 34);

        // Full-bleed bottom bar spans the full view width even when aspect ratio != 100:82.
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(tint);
        canvas.drawRect(0, barTop, w, h, paint);
        paint.setColor(rim);
        canvas.drawRect(0, barTop, w, barTop + Math.max(1f, .7f * scale), paint);

        canvas.save();
        canvas.translate(offsetX, offsetY);
        canvas.scale(scale, scale);
        pill(canvas, 7, 6, 93, 19, 7, selected);
        stroke(canvas, 7, 6, 93, 19, 7, .7f, rim);
        // Soft horizontal-faded top specular glint across the header capsule.
        drawSpecularLine(canvas, 14f, 86f, 7.05f, .55f, 0xFFFFFFFF, dark ? 64 : 124);

        pill(canvas, 13, 11, 48, 14, 2, accent);
        paint.setColor(accent);
        canvas.drawCircle(85, 12.5f, 4, paint);
        for (int i = 0; i < 2; i++) {
            float y = 33 + i * 22;
            pill(canvas, 7, y - 10, 93, y + 10, 8, tint);
            stroke(canvas, 7, y - 10, 93, y + 10, 8, .6f, rim);
            paint.setColor(i == 0 ? accent : ColorUtils.blendARGB(accent, ink, .35f));
            canvas.drawCircle(18, y, 7, paint);
            pill(canvas, 30, y - 5, i == 0 ? 56 : 63, y - 2, 2, ink);
            pill(canvas, 30, y + 2, i == 0 ? 70 : 55, y + 5, 2, ColorUtils.setAlphaComponent(ink, 95));
        }

        // Tight radial halo behind the FAB, clipped above the full-bleed bar edge.
        int clipSave = canvas.save();
        canvas.clipRect(-offsetX / scale, -offsetY / scale, (w - offsetX) / scale, 68f);
        drawAura(canvas, aura, 81f, 55.5f, 16.5f, 14.5f, dark ? 76 : 52);
        canvas.restoreToCount(clipSave);

        // Soft tinted shadow lift under FAB.
        pill(canvas, 72.5f, 47.8f, 89.5f, 64.2f, 5.5f, ColorUtils.setAlphaComponent(accent, dark ? 64 : 44));
        pill(canvas, 73, 47, 89, 63, 5, accent);
        drawSpecularLine(canvas, 77.5f, 84.5f, 48f, .5f,
                ColorUtils.blendARGB(accent, 0xFFFFFFFF, dark ? .35f : .45f), dark ? 112 : 128);
        int plus = CustomUiDrawHelper.contrastText(accent);
        pill(canvas, 77, 54, 85, 56, 1, plus);
        pill(canvas, 80, 51, 82, 59, 1, plus);
        pill(canvas, 10, 70, 32, 80, 5, selected);
        stroke(canvas, 10, 70, 32, 80, 5, .55f, ColorUtils.setAlphaComponent(accent, dark ? 92 : 66));
        int inactiveDot = ColorUtils.setAlphaComponent(ink, 96);
        for (int i = 0; i < 3; i++) {
            paint.setColor(i == 0 ? accent : inactiveDot);
            canvas.drawCircle(21 + i * 29, 75, 2.5f, paint);
        }
        canvas.restore();
    }

    private RadialGradient ensureAuraShader(int accent) {
        int solid = accent | 0xFF000000;
        if (auraShader == null || cachedAuraAccent != solid) {
            cachedAuraAccent = solid;
            auraColors[0] = solid;
            auraColors[1] = ColorUtils.setAlphaComponent(solid, 110);
            auraColors[2] = solid & 0x00FFFFFF;
            auraShader = new RadialGradient(0f, 0f, 1f, auraColors, AURA_STOPS, Shader.TileMode.CLAMP);
        }
        return auraShader;
    }

    private void drawAura(Canvas canvas, RadialGradient shader, float cx, float cy, float rx, float ry, int alpha) {
        auraMatrix.setScale(rx, ry);
        auraMatrix.postTranslate(cx, cy);
        shader.setLocalMatrix(auraMatrix);
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(0xFFFFFFFF);
        paint.setAlpha(alpha);
        paint.setShader(shader);
        canvas.drawOval(cx - rx, cy - ry, cx + rx, cy + ry, paint);
        paint.setShader(null);
        paint.setAlpha(255);
    }

    private void drawSpecularLine(Canvas canvas, float left, float right, float y, float width, int color, int alpha) {
        int solid = color | 0xFF000000;
        if (specShader == null || cachedSpecColor != solid) {
            cachedSpecColor = solid;
            specColors[0] = solid & 0x00FFFFFF;
            specColors[1] = solid;
            specColors[2] = solid & 0x00FFFFFF;
            specShader = new LinearGradient(0f, 0f, 1f, 0f, specColors, SPEC_STOPS, Shader.TileMode.CLAMP);
        }
        auraMatrix.setScale(right - left, 1f);
        auraMatrix.postTranslate(left, y);
        specShader.setLocalMatrix(auraMatrix);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(width);
        paint.setStrokeCap(Paint.Cap.ROUND);
        paint.setColor(0xFFFFFFFF);
        paint.setAlpha(alpha);
        paint.setShader(specShader);
        canvas.drawLine(left, y, right, y, paint);
        paint.setShader(null);
        paint.setAlpha(255);
        paint.setStyle(Paint.Style.FILL);
    }

    private void pill(Canvas canvas, float left, float top, float right, float bottom, float r, int color) {
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(color);
        canvas.drawRoundRect(left, top, right, bottom, r, r, paint);
    }

    private void stroke(Canvas canvas, float left, float top, float right, float bottom, float r, float width, int color) {
        float inset = width * 0.5f;
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(width);
        paint.setColor(color);
        canvas.drawRoundRect(left + inset, top + inset, right - inset, bottom - inset,
                Math.max(0f, r - inset), Math.max(0f, r - inset), paint);
        paint.setStyle(Paint.Style.FILL);
    }
}
