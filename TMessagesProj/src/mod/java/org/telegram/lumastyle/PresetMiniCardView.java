package org.telegram.lumastyle;

import static org.telegram.messenger.forkgram.CustomUiConfig.*;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.view.View;

import androidx.core.graphics.ColorUtils;

import org.telegram.messenger.LocaleController;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Components.CustomUiDrawHelper;

/** Show the change in shape against the current theme, without applying the preset. */
public final class PresetMiniCardView extends View {
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final PresetLayout layout;

    public PresetMiniCardView(Context context, int preset) {
        super(context);
        layout = PresetLayout.forPreset(preset);
    }

    @Override protected void onDraw(Canvas canvas) {
        float w = getWidth(), h = getHeight();
        if (w <= 0 || h <= 0) return;
        boolean dark = Theme.isCurrentThemeDark();
        int surface = Theme.getColor(Theme.key_windowBackgroundWhite);
        int ink = Theme.getColor(Theme.key_windowBackgroundWhiteBlackText);
        int page = Theme.getColor(Theme.key_windowBackgroundGray);
        int rawAccent = getEffectiveAccent(Theme.getColor(Theme.key_featuredStickers_addButton));
        int accent = CustomUiDrawHelper.ensureContrast(rawAccent, page, 3);
        int fill = layout.chatRowStyle() == ROW_STYLE_SOFT_CARDS
                ? ColorUtils.blendARGB(surface, accent, .11f) : surface;
        int rowAccent = CustomUiDrawHelper.ensureContrast(rawAccent, fill, 3);
        int dockAccent = CustomUiDrawHelper.ensureContrast(rawAccent, surface, 3);
        float scale = layout.cornerScalePct() / 100f;
        float corner = layout.chatRowRadiusDp() * .28f * scale;
        float avatar = switch (layout.chatAvatarShape()) {
            case AVATAR_SQUIRCLE -> 4.1f;
            case AVATAR_ROUNDED_SQUARE -> 2.9f;
            case AVATAR_SOFT_SQUARE -> 1.7f;
            default -> 6;
        };
        float fit = Math.min(w / 100f, h / 82f);
        float offsetX = (w - 100f * fit) * 0.5f;
        float offsetY = (h - 82f * fit) * 0.5f;
        float side = switch (layout.dockStyle()) {
            case DOCK_STYLE_EDGE_TO_EDGE -> 0;
            case DOCK_STYLE_MINIMAL_COMPACT -> 21;
            default -> 9;
        };
        float step = (100 - side * 2) / 4;
        float radius = layout.dockCornerRadiusDp() * .24f * scale;
        float indRadius = Math.max(0f, Math.min(5f, radius - 2f));
        int hairline = ColorUtils.setAlphaComponent(dark ? 0xFFFFFFFF : ink, dark ? 32 : 24);
        canvas.drawColor(page);
        if (layout.dockStyle() == DOCK_STYLE_EDGE_TO_EDGE) {
            float barTop = offsetY + 64f * fit;
            float barBot = offsetY + 78f * fit;
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(surface);
            canvas.drawRect(0, barTop, w, Math.max(barBot, h), paint);
            paint.setColor(hairline);
            canvas.drawRect(0, barTop, w, barTop + Math.max(1f, .7f * fit), paint);
        }
        canvas.save();
        canvas.translate(offsetX, offsetY);
        canvas.scale(fit, fit);
        if (LocaleController.isRTL) canvas.scale(-1, 1, 50, 41);
        block(canvas, 9, 8, 39, 12, 2, ColorUtils.setAlphaComponent(ink, 200));
        for (int i = 0; i < 2; i++) {
            float y = 18 + i * 22;
            if (layout.chatRowStyle() != ROW_STYLE_AIRY_MINIMAL) {
                block(canvas, 6, y, 94, y + 20, corner,
                        ColorUtils.setAlphaComponent(fill, Math.round(layout.chatRowOpacityPct() * 2.55f)));
                if (layout.chatRowStyle() == ROW_STYLE_OUTLINED_CARDS) {
                    strokeBlock(canvas, 6, y, 94, y + 20, corner, .9f, ColorUtils.setAlphaComponent(ink, dark ? 92 : 72));
                } else if (layout.chatRowStyle() != ROW_STYLE_SOFT_CARDS) {
                    strokeBlock(canvas, 6, y, 94, y + 20, corner, .7f, hairline);
                }
            }
            block(canvas, 10, y + 4, 22, y + 16, avatar, i == 0 ? rowAccent : ColorUtils.blendARGB(rowAccent, ink, .45f));
            block(canvas, 27, y + 5, i == 0 ? 58 : 49, y + 8, 1.5f, ink);
            block(canvas, 27, y + 11, i == 0 ? 74 : 66, y + 13.5f, 1.25f, ColorUtils.setAlphaComponent(ink, 110));
            if (i == 0) block(canvas, 82, y + 7, 88, y + 13, 3, rowAccent);
        }
        if (layout.dockStyle() != DOCK_STYLE_EDGE_TO_EDGE) {
            block(canvas, side, 64, 100 - side, 78, radius, surface);
            boolean contourDock = layout.dockStyle() == DOCK_STYLE_CONTOUR_GLASS;
            strokeBlock(canvas, side, 64, 100 - side, 78, radius, contourDock ? .9f : .7f,
                    contourDock ? ColorUtils.setAlphaComponent(dockAccent, dark ? 110 : 88) : hairline);
        }
        float x = side + step / 2;
        switch (layout.dockIndicatorStyle()) {
            case TAB_IND_GLOW_DOT -> block(canvas, x - 1, 74, x + 1, 76, 1, dockAccent);
            case TAB_IND_UNDERLINE -> block(canvas, x - 4, 74, x + 4, 75.5f, 1, dockAccent);
            case TAB_IND_OUTLINED_RING -> strokeBlock(canvas, side + 2, 66, side + step - 2, 76, indRadius, 1f, dockAccent);
            default -> block(canvas, side + 2, 66, side + step - 2, 76, indRadius,
                    ColorUtils.setAlphaComponent(dockAccent, layout.dockIndicatorStyle() == TAB_IND_ACCENT_GLOW ? 86 : 45));
        }
        for (int i = 0; i < 4; i++) {
            paint.setColor(i == 0 ? dockAccent : ColorUtils.setAlphaComponent(ink, 150));
            canvas.drawCircle(x + i * step, 71, 2, paint);
        }
        canvas.restore();
    }

    private void block(Canvas canvas, float l, float t, float r, float b, float radius, int color) {
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(color);
        canvas.drawRoundRect(l, t, r, b, radius, radius, paint);
    }

    private void strokeBlock(Canvas canvas, float l, float t, float r, float b, float radius, float width, int color) {
        float inset = width * 0.5f;
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(width);
        paint.setColor(color);
        canvas.drawRoundRect(l + inset, t + inset, r - inset, b - inset,
                Math.max(0f, radius - inset), Math.max(0f, radius - inset), paint);
        paint.setStyle(Paint.Style.FILL);
    }
}
