package org.telegram.lumastyle;

import static org.telegram.messenger.forkgram.CustomUiConfig.*;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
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
        int surface = Theme.getColor(Theme.key_windowBackgroundWhite);
        int ink = Theme.getColor(Theme.key_windowBackgroundWhiteBlackText);
        int page = Theme.getColor(Theme.key_windowBackgroundGray);
        int accent = CustomUiDrawHelper.ensureContrast(
                getEffectiveAccent(Theme.getColor(Theme.key_featuredStickers_addButton)), page, 3);
        int fill = layout.chatRowStyle() == ROW_STYLE_SOFT_CARDS
                ? ColorUtils.blendARGB(surface, accent, .11f) : surface;
        float scale = layout.cornerScalePct() / 100f;
        float corner = layout.chatRowRadiusDp() * .28f * scale;
        float avatar = switch (layout.chatAvatarShape()) {
            case AVATAR_SQUIRCLE -> 4.1f;
            case AVATAR_ROUNDED_SQUARE -> 2.9f;
            case AVATAR_SOFT_SQUARE -> 1.7f;
            default -> 6;
        };
        canvas.save();
        canvas.scale(getWidth() / 100f, getHeight() / 82f);
        if (LocaleController.isRTL) canvas.scale(-1, 1, 50, 41);
        canvas.drawColor(page);
        block(canvas, 9, 8, 39, 12, 2, ink);
        for (int i = 0; i < 2; i++) {
            float y = 18 + i * 22;
            if (layout.chatRowStyle() != ROW_STYLE_AIRY_MINIMAL) {
                block(canvas, 6, y, 94, y + 20, corner,
                        ColorUtils.setAlphaComponent(fill, Math.round(layout.chatRowOpacityPct() * 2.55f)));
                if (layout.chatRowStyle() == ROW_STYLE_OUTLINED_CARDS) {
                    paint.setStyle(Paint.Style.STROKE);
                    paint.setStrokeWidth(.9f);
                    block(canvas, 6, y, 94, y + 20, corner, ColorUtils.setAlphaComponent(ink, 80));
                    paint.setStyle(Paint.Style.FILL);
                }
            }
            block(canvas, 10, y + 4, 22, y + 16, avatar, i == 0 ? accent : ColorUtils.blendARGB(accent, ink, .45f));
            block(canvas, 27, y + 5, i == 0 ? 58 : 49, y + 8, 1.5f, ink);
            block(canvas, 27, y + 11, i == 0 ? 74 : 66, y + 13.5f, 1.25f, ColorUtils.setAlphaComponent(ink, 110));
            if (i == 0) block(canvas, 82, y + 7, 88, y + 13, 3, accent);
        }
        float side = switch (layout.dockStyle()) {
            case DOCK_STYLE_EDGE_TO_EDGE -> 0;
            case DOCK_STYLE_MINIMAL_COMPACT -> 21;
            default -> 9;
        };
        float step = (100 - side * 2) / 4;
        float radius = layout.dockCornerRadiusDp() * .24f * scale;
        block(canvas, side, 64, 100 - side, 78, radius, surface);
        float x = side + step / 2;
        switch (layout.dockIndicatorStyle()) {
            case TAB_IND_GLOW_DOT -> block(canvas, x - 1, 74, x + 1, 76, 1, accent);
            case TAB_IND_UNDERLINE -> block(canvas, x - 4, 74, x + 4, 75.5f, 1, accent);
            case TAB_IND_OUTLINED_RING -> {
                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeWidth(1);
                block(canvas, side + 2, 66, side + step - 2, 76, radius, accent);
                paint.setStyle(Paint.Style.FILL);
            }
            default -> block(canvas, side + 2, 66, side + step - 2, 76, radius,
                    ColorUtils.setAlphaComponent(accent, layout.dockIndicatorStyle() == TAB_IND_ACCENT_GLOW ? 86 : 45));
        }
        for (int i = 0; i < 4; i++) {
            paint.setColor(i == 0 ? accent : ColorUtils.setAlphaComponent(ink, 150));
            canvas.drawCircle(x + i * step, 71, 2, paint);
        }
        canvas.restore();
    }

    private void block(Canvas canvas, float l, float t, float r, float b, float radius, int color) {
        paint.setColor(color);
        canvas.drawRoundRect(l, t, r, b, radius, radius, paint);
    }
}
