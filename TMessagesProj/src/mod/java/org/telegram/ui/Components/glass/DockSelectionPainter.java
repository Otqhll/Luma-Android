package org.telegram.ui.Components.glass;

import static org.telegram.messenger.AndroidUtilities.dpf2;

import android.graphics.Canvas;
import android.graphics.LinearGradient;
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
    static final float GLOW_FILL_DARK = .26f;
    static final float GLOW_FILL_LIGHT = .18f;
    static final float GLOW_HALO_DARK = .18f;
    static final float GLOW_HALO_LIGHT = .12f;
    static final float SOFT_FILL_DARK = .16f;
    static final float SOFT_FILL_LIGHT = .11f;

    private static final float[] HALO_STOPS = {0f, .52f, 1f};
    private static final float[] SHEEN_STOPS = {0f, .24f, .54f, 1f};
    private static final int[] GLINT_COLORS = {0xFFFFFFFF, 0x62FFFFFF, 0x00FFFFFF};
    private static final float[] GLINT_STOPS = {0f, .44f, 1f};

    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint rim = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint sheenRim = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint halo = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint glint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF rect = new RectF();
    private final Path clipPath = new Path();
    private final int[] haloColors = new int[3];
    private final int[] sheenColors = new int[4];
    private int haloColor;
    private boolean hasHalo;
    private float sheenTop = Float.NaN;
    private float sheenHeight = Float.NaN;
    private boolean sheenDark;
    private boolean sheenGlow;

    DockSelectionPainter() {
        rim.setStyle(Paint.Style.STROKE);
        sheenRim.setStyle(Paint.Style.STROKE);
        glint.setShader(new RadialGradient(0f, 0f, 1f, GLINT_COLORS, GLINT_STOPS, Shader.TileMode.CLAMP));
    }

    static float selectionPeakOverlay(int style, boolean dark) {
        if (style == CustomUiConfig.TAB_IND_ACCENT_GLOW) {
            float fillAlpha = dark ? GLOW_FILL_DARK : GLOW_FILL_LIGHT;
            float haloAlpha = dark ? GLOW_HALO_DARK : GLOW_HALO_LIGHT;
            return 1f - (1f - fillAlpha) * (1f - haloAlpha);
        }
        if (style == CustomUiConfig.TAB_IND_SOFT_PILL || style == CustomUiConfig.TAB_IND_OUTLINED_RING) {
            return dark ? SOFT_FILL_DARK : SOFT_FILL_LIGHT;
        }
        return 0f;
    }

    private void updateHalo(int color) {
        if (hasHalo && color == haloColor) return;
        hasHalo = true;
        haloColor = color;
        // A unit shader can be scaled to any dot/capsule. Progress and layout never recreate it.
        haloColors[0] = color | 0xff000000;
        haloColors[1] = (color & 0x00ffffff) | 0x61000000;
        haloColors[2] = color & 0x00ffffff;
        halo.setShader(new RadialGradient(0f, 0f, 1f, haloColors, HALO_STOPS, Shader.TileMode.CLAMP));
    }

    private void updateSheen(float top, float height, boolean dark, boolean glow) {
        if (sheenTop == top && sheenHeight == height && sheenDark == dark && sheenGlow == glow) return;
        sheenTop = top;
        sheenHeight = height;
        sheenDark = dark;
        sheenGlow = glow;
        int topAlpha = dark ? (glow ? 0x52 : 0x3C) : (glow ? 0xA8 : 0x86);
        sheenColors[0] = (topAlpha << 24) | 0x00FFFFFF;
        sheenColors[1] = (Math.round(topAlpha * .42f) << 24) | 0x00FFFFFF;
        sheenColors[2] = (Math.round(topAlpha * .14f) << 24) | 0x00FFFFFF;
        sheenColors[3] = 0x00FFFFFF;
        sheenRim.setShader(new LinearGradient(0f, top, 0f, top + height * .46f,
                sheenColors, SHEEN_STOPS, Shader.TileMode.CLAMP));
    }

    private void drawGlint(Canvas c, float x, float y, float rx, float ry, float alpha) {
        if (!isPositiveFinite(rx) || !isPositiveFinite(ry)) return;
        int a = Math.round(255f * clamp01(alpha));
        if (a <= 0) return;
        glint.setAlpha(a);
        c.save();
        c.translate(x, y);
        c.scale(rx, ry);
        c.drawCircle(0f, 0f, 1f, glint);
        c.restore();
    }

    private static boolean isPositiveFinite(float value) {
        return !Float.isNaN(value) && !Float.isInfinite(value) && value > 0f;
    }

    private static float clamp01(float value) {
        return Float.isNaN(value) || value <= 0f ? 0f : Math.min(1f, value);
    }

    private static float indicatorRadius(float width, float height, float inset) {
        float base = CustomUiConfig.scaleRadiusPx(CustomUiConfig.getDockCornerRadiusDp());
        if (CustomUiConfig.getDockStyle() == CustomUiConfig.DOCK_STYLE_EDGE_TO_EDGE) {
            base = Math.min(base, dpf2(16f));
        }
        return Math.max(0f, Math.min(Math.min(width, height) * 0.5f, Math.max(0f, base - inset)));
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
        final float attach = clamp01(attachScale);
        if (alpha <= 0f || attach <= 0f) return;
        final float cx = width * .5f;
        if (style == CustomUiConfig.TAB_IND_UNDERLINE) {
            float half = Math.min(width * .20f, dpf2(11f)) * (.68f + .32f * progress) * attach;
            float h = dpf2(2.6f);
            float top = height - dpf2(4.2f);
            float cy = top + h * 0.5f;
            float effAlpha = alpha * attach;
            // Wide soft outer feather paired with a focused inner glow and crisp top glint.
            drawHalo(c, cx, cy, half * 1.72f, h * 2.15f, (dark ? .15f : .10f) * effAlpha, color);
            drawHalo(c, cx, cy, half * 1.24f, h * 1.48f, (dark ? .26f : .18f) * effAlpha, color);
            fill.setColor(Theme.multAlpha(color, effAlpha));
            c.drawRoundRect(cx - half, top, cx + half, top + h, h / 2f, h / 2f, fill);
            drawGlint(c, cx, top + h * .28f, half * .74f, h * .20f, (dark ? .52f : .38f) * effAlpha);
            return;
        }
        if (style == CustomUiConfig.TAB_IND_GLOW_DOT) {
            float radius = dpf2(2.1f) * (.65f + .35f * progress) * attach;
            float cy = height - dpf2(3.2f);
            float effAlpha = alpha * attach;
            drawHalo(c, cx, cy, radius * 3.0f, radius * 1.75f, (dark ? .38f : .30f) * effAlpha, color);
            fill.setColor(Theme.multAlpha(color, effAlpha));
            c.drawCircle(cx, cy, radius, fill);
            // Overhead luminous core lift matching the dock's specular lighting direction.
            drawGlint(c, cx, cy - radius * .24f, radius * .64f, radius * .54f, (dark ? .60f : .46f) * effAlpha);
            return;
        }

        final float xInset = dpf2(2.5f), yInset = dpf2(2f);
        rect.set(xInset, yInset, width - xInset, height - yInset);
        if (rect.isEmpty()) return;
        final float r = indicatorRadius(rect.width(), rect.height(), yInset);
        final boolean glow = style == CustomUiConfig.TAB_IND_ACCENT_GLOW;
        final boolean outline = style == CustomUiConfig.TAB_IND_OUTLINED_RING;
        final float s = (.90f + .10f * progress) * attach;
        c.save();
        c.scale(s, s, rect.centerX(), rect.centerY());
        float fillAlpha = glow ? (dark ? GLOW_FILL_DARK : GLOW_FILL_LIGHT) : (dark ? SOFT_FILL_DARK : SOFT_FILL_LIGHT);
        fill.setColor(Theme.multAlpha(color, alpha * fillAlpha));
        c.drawRoundRect(rect, r, r, fill);
        if (glow) {
            // Clip the tonal pool strictly inside the rounded pill and bias slightly toward the icon.
            clipPath.rewind();
            clipPath.addRoundRect(rect, r, r, Path.Direction.CW);
            c.save();
            c.clipPath(clipPath);
            drawHalo(c, rect.centerX(), rect.centerY() - rect.height() * .08f,
                    rect.width() * .48f, rect.height() * .50f,
                    alpha * (dark ? GLOW_HALO_DARK : GLOW_HALO_LIGHT), color);
            c.restore();
        }
        final boolean sheenEnabled = CustomUiConfig.isEffectiveGlassSheen();
        final boolean drawRim = outline || (glow && sheenEnabled);
        float rimStroke = 0f;
        if (drawRim) {
            rimStroke = dpf2(outline ? 1.15f : .65f);
            float inset = rimStroke * .5f;
            rim.setStrokeWidth(rimStroke);
            rim.setColor(Theme.multAlpha(color, alpha * (outline ? .64f : dark ? .34f : .24f)));
            c.drawRoundRect(rect.left + inset, rect.top + inset,
                    rect.right - inset, rect.bottom - inset,
                    Math.max(0f, r - inset), Math.max(0f, r - inset), rim);
        }
        if (sheenEnabled) {
            float sheenStroke = dpf2(.70f);
            float sheenInset = drawRim
                    ? rimStroke + sheenStroke * .5f + dpf2(.25f)
                    : sheenStroke * .5f + dpf2(.40f);
            float sw = rect.width() - sheenInset * 2f;
            float sh = rect.height() - sheenInset * 2f;
            if (sw > 2f && sh > 2f) {
                float sLeft = rect.left + sheenInset;
                float sTop = rect.top + sheenInset;
                float sR = Math.max(0f, r - sheenInset);
                sheenRim.setStrokeWidth(sheenStroke);
                updateSheen(sTop, sh, dark, glow);
                sheenRim.setAlpha(Math.round(255f * alpha * (outline ? .62f : 1f)));
                c.drawRoundRect(sLeft, sTop, sLeft + sw, sTop + sh, sR, sR, sheenRim);
            }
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
        float radius = indicatorRadius(rect.width(), rect.height(), inset);
        rim.setStrokeWidth(dpf2(2f));
        rim.setColor(color);
        c.drawRoundRect(rect, radius, radius, rim);
    }
}
