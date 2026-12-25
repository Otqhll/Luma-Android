package org.telegram.lumastyle;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.view.View;

import androidx.core.graphics.ColorUtils;

import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Components.CustomUiDrawHelper;

/** Studio thumbnail using the same palette and surface tints as the preset. */
public final class AuraPreviewView extends View {
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);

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
        if (w <= 0 || h <= 0) return;
        float scale = Math.min(w / 100f, h / 82f);
        float offsetX = (w - 100f * scale) * 0.5f;
        float offsetY = (h - 82f * scale) * 0.5f;
        canvas.drawColor(base);
        // Full-bleed bottom bar spans the full view width even when aspect ratio != 100:82.
        float barTop = offsetY + 68f * scale;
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
        // Soft tinted shadow lift under FAB.
        pill(canvas, 72.5f, 47.8f, 89.5f, 64.2f, 5.5f, ColorUtils.setAlphaComponent(accent, dark ? 64 : 44));
        pill(canvas, 73, 47, 89, 63, 5, accent);
        int plus = CustomUiDrawHelper.contrastText(accent);
        pill(canvas, 77, 54, 85, 56, 1, plus);
        pill(canvas, 80, 51, 82, 59, 1, plus);
        pill(canvas, 10, 70, 32, 80, 5, selected);
        int inactiveDot = ColorUtils.setAlphaComponent(ink, 96);
        for (int i = 0; i < 3; i++) {
            paint.setColor(i == 0 ? accent : inactiveDot);
            canvas.drawCircle(21 + i * 29, 75, 2.5f, paint);
        }
        canvas.restore();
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
