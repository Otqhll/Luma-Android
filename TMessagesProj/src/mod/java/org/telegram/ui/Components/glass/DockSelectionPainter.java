package org.telegram.ui.Components.glass;

import static org.telegram.messenger.AndroidUtilities.dpf2;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;

import org.telegram.messenger.forkgram.CustomUiConfig;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Components.LumaWinterLights;

/** The main dock's selected destination. A single accent follows the active Telegram/Luma theme.
 *  Art is drawn behind the native icon, label and unread badge; this class does not handle input. */
final class DockSelectionPainter {
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint rim = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint halo = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF rect = new RectF();
    private final Path clipPath = new Path();
    private final int[] haloColors = new int[3];
    private final float[] haloStops = {0f, .52f, 1f};
    private int haloColor;
    private boolean hasHalo;

    DockSelectionPainter() {
        rim.setStyle(Paint.Style.STROKE);
    }

    private void updateHalo(int color) {
        if (hasHalo && color == haloColor) return;
        hasHalo = true;
        haloColor = color;
        // A unit shader can be scaled to any dot/capsule. Progress and layout never recreate it.
        haloColors[0] = color | 0xff000000;
        haloColors[1] = (color & 0x00ffffff) | 0x61000000;
        haloColors[2] = color & 0x00ffffff;
        halo.setShader(new RadialGradient(0f, 0f, 1f, haloColors, haloStops, Shader.TileMode.CLAMP));
    }

    private static boolean isPositiveFinite(float value) {
        return !Float.isNaN(value) && !Float.isInfinite(value) && value > 0f;
    }

    private static float clamp01(float value) {
        return Float.isNaN(value) || value <= 0f ? 0f : Math.min(1f, value);
    }

    private void drawHalo(Canvas c, float x, float y, float rx, float ry, float alpha, int color) {
        if (!isPositiveFinite(rx) || !isPositiveFinite(ry)) return;
        int a = Math.round(255f * clamp01(alpha));
        if (a <= 0) return;
        updateHalo(color);
        halo.setAlpha(a);
        c.save();
        c.translate(x, y);
        c.scale(rx, ry);
        c.drawCircle(0f, 0f, 1f, halo);
        c.restore();
    }

    void draw(Canvas c, int style, float width, float height, float progress, float alpha,
              float attachScale, int color, boolean dark) {
        if (c == null || style == CustomUiConfig.TAB_IND_NONE
                || !isPositiveFinite(width) || !isPositiveFinite(height)) return;
        progress = clamp01(progress);
        alpha = clamp01(alpha);
        if (alpha <= 0f) return;
        final float cx = width * .5f;
        if (style == CustomUiConfig.TAB_IND_UNDERLINE) {
            float half = Math.min(width * .20f, dpf2(11f)) * (.68f + .32f * progress);
            float h = dpf2(2.6f);
            float top = height - dpf2(4.2f);
            drawHalo(c, cx, top + h * 0.5f, half * 1.45f, h * 2.2f, .24f * alpha, color);
            fill.setColor(Theme.multAlpha(color, alpha));
            c.drawRoundRect(cx - half, top, cx + half, top + h, h / 2f, h / 2f, fill);
            return;
        }
        if (style == CustomUiConfig.TAB_IND_GLOW_DOT) {
            float radius = dpf2(2.1f) * (.65f + .35f * progress);
            float cy = height - dpf2(3.2f);
            drawHalo(c, cx, cy, radius * 2.8f, radius * 1.6f, .34f * alpha, color);
            fill.setColor(Theme.multAlpha(color, alpha));
            c.drawCircle(cx, cy, radius, fill);
            return;
        }

        final float xInset = dpf2(2.5f), yInset = dpf2(2f);
        rect.set(xInset, yInset, width - xInset, height - yInset);
        if (rect.isEmpty()) return;
        final float r = Math.max(0f, Math.min(Math.min(rect.width(), rect.height()) / 2f,
                CustomUiConfig.scaleRadiusPx(CustomUiConfig.getDockCornerRadiusDp())));
        final boolean glow = style == CustomUiConfig.TAB_IND_ACCENT_GLOW;
        final boolean outline = style == CustomUiConfig.TAB_IND_OUTLINED_RING;
        final float s = (.90f + .10f * progress) * clamp01(attachScale);
        c.save();
        c.scale(s, s, rect.centerX(), rect.centerY());
        fill.setColor(Theme.multAlpha(color, alpha * (glow ? (dark ? .26f : .18f) : (dark ? .16f : .11f))));
        c.drawRoundRect(rect, r, r, fill);
        if (glow) {
            // Clip the tonal pool strictly inside the rounded pill and bias slightly toward the icon.
            clipPath.rewind();
            clipPath.addRoundRect(rect, r, r, Path.Direction.CW);
            c.save();
            c.clipPath(clipPath);
            drawHalo(c, rect.centerX(), rect.centerY() - rect.height() * .08f,
                    rect.width() * .48f, rect.height() * .50f,
                    alpha * (dark ? .18f : .12f), color);
            c.restore();
        }
        if (outline || (glow && CustomUiConfig.isEffectiveGlassSheen())) {
            float stroke = dpf2(outline ? 1.15f : .65f);
            float inset = stroke * .5f;
            rim.setStrokeWidth(stroke);
            rim.setColor(Theme.multAlpha(color, alpha * (outline ? .64f : dark ? .34f : .24f)));
            c.drawRoundRect(rect.left + inset, rect.top + inset,
                    rect.right - inset, rect.bottom - inset,
                    Math.max(0f, r - inset), Math.max(0f, r - inset), rim);
        }
        c.restore();
    }

    /** A small centered winter accent in the selected tab's existing marker area. */
    void drawWinterDetail(Canvas c, int style, float width, float height, float occupiedBottom) {
        if (c == null || style == CustomUiConfig.TAB_IND_NONE
                || !(width >= dpf2(36)) || !(height >= dpf2(36))) return;
        float bandWidth = dpf2(18);
        float bandHeight = dpf2(4);
        float top = height - dpf2(style == CustomUiConfig.TAB_IND_GLOW_DOT ? 11 : 9);
        // Keep the original label/icon priority, including tall fonts and narrow windows.
        if (occupiedBottom + dpf2(1) > top) return;
        c.save();
        c.translate((width - bandWidth) / 2f, top);
        LumaWinterLights.draw(c, bandWidth, bandHeight);
        c.restore();
    }

    /** Focus is a separate cue: keyboard users can distinguish focus from the selected tab. */
    void drawFocus(Canvas c, float width, float height, int color) {
        if (c == null || !isPositiveFinite(width) || !isPositiveFinite(height)) return;
        float inset = dpf2(1.25f);
        rect.set(inset, inset, width - inset, height - inset);
        if (rect.isEmpty()) return;
        float radius = Math.max(0f, Math.min(Math.min(rect.width(), rect.height()) / 2f,
                CustomUiConfig.scaleRadiusPx(CustomUiConfig.getDockCornerRadiusDp())));
        rim.setStrokeWidth(dpf2(2f));
        rim.setColor(color);
        c.drawRoundRect(rect, radius, radius, rim);
    }
}
