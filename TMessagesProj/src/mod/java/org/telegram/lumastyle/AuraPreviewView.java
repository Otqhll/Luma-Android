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
        canvas.save();
        canvas.scale(getWidth() / 100f, getHeight() / 82f);
        canvas.drawColor(base);
        pill(canvas, 7, 6, 93, 19, 7, selected);
        pill(canvas, 13, 11, 48, 14, 2, accent);
        paint.setColor(accent);
        canvas.drawCircle(85, 12.5f, 4, paint);
        for (int i = 0; i < 2; i++) {
            float y = 33 + i * 22;
            pill(canvas, 7, y - 10, 93, y + 10, 8, tint);
            paint.setColor(i == 0 ? accent : ColorUtils.blendARGB(accent, ink, .35f));
            canvas.drawCircle(18, y, 7, paint);
            pill(canvas, 30, y - 5, i == 0 ? 56 : 63, y - 2, 2, ink);
            pill(canvas, 30, y + 2, i == 0 ? 70 : 55, y + 5, 2, ColorUtils.setAlphaComponent(ink, 95));
        }
        pill(canvas, 73, 47, 89, 63, 5, accent);
        int plus = CustomUiDrawHelper.contrastText(accent);
        pill(canvas, 77, 54, 85, 56, 1, plus);
        pill(canvas, 80, 51, 82, 59, 1, plus);
        pill(canvas, 0, 68, 100, 82, 0, tint);
        pill(canvas, 10, 70, 32, 80, 5, selected);
        paint.setColor(accent);
        for (int i = 0; i < 3; i++) canvas.drawCircle(21 + i * 29, 75, 2.5f, paint);
        canvas.restore();
    }

    private void pill(Canvas canvas, float left, float top, float right, float bottom, float r, int color) {
        paint.setColor(color);
        canvas.drawRoundRect(left, top, right, bottom, r, r, paint);
    }
}
