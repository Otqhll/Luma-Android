package org.telegram.ui.Components;

import static org.telegram.messenger.AndroidUtilities.dpf2;

import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Shader;

import androidx.core.graphics.ColorUtils;

import org.telegram.messenger.forkgram.CustomUiConfig;

/** Shared by chat rows and the studio. Cache colors and the shader across count animations. */
public final class ChatUnreadBadge {
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint rim = new Paint(Paint.ANTI_ALIAS_FLAG);
    private int style = -1;
    private int base, surface, ink, background, border;
    private float gradientHeight;
    private LinearGradient gradient;

    private LinearGradient rimGradient;
    private float rimHeight;
    private int rimAlpha = -1;

    public ChatUnreadBadge() {
        rim.setStyle(Paint.Style.STROKE);
    }

    private void updateColors(int style, int base, int surface, float height) {
        if (this.style == style && this.base == base && this.surface == surface
                && (style != CustomUiConfig.BADGE_GLASS_GLOW || gradientHeight == height)) return;
        this.style = style;
        this.base = base;
        this.surface = surface;
        gradient = null;
        if (style != CustomUiConfig.BADGE_GLASS_GLOW) {
            rimGradient = null;
            rimHeight = 0f;
            rimAlpha = -1;
        }
        if (style == CustomUiConfig.BADGE_OUTLINED || style == CustomUiConfig.BADGE_SOFT_TINT) {
            // Composite against a known surface so a photo behind a translucent row cannot wash out the number.
            boolean dark = ColorUtils.calculateLuminance(surface) < 0.4;
            float strength = style == CustomUiConfig.BADGE_OUTLINED ? 0.12f : (dark ? 0.36f : 0.22f);
            background = ColorUtils.blendARGB(surface, base, strength);
            ink = CustomUiDrawHelper.readableText(base, background);
            border = CustomUiDrawHelper.ensureContrast(base, background, 3);
        } else {
            background = CustomUiDrawHelper.badgeFill(base);
            ink = CustomUiDrawHelper.contrastText(background);
            if (style == CustomUiConfig.BADGE_GLASS_GLOW) {
                // Both ends stay at least as legible as the original/deepened jewel accent.
                int end = ink == Color.WHITE ? ColorUtils.blendARGB(background, Color.BLACK, 0.16f) : background;
                int start = ink == Color.WHITE ? background : ColorUtils.blendARGB(background, Color.WHITE, 0.22f);
                gradientHeight = height;
                gradient = new LinearGradient(0, 0, 0, height, start, end, Shader.TileMode.CLAMP);
            }
        }
    }

    /** Returns the foreground color to use for this badge's digits. */
    public int draw(Canvas canvas, RectF bounds, int accent, int surface, int alpha, float scale, Paint outline) {
        if (canvas == null || bounds == null) return ink;
        float w = bounds.width();
        float h = bounds.height();
        if (Float.isNaN(w) || Float.isInfinite(w) || Float.isNaN(h) || Float.isInfinite(h) || w <= 0f || h <= 0f) {
            return ink;
        }
        int style = CustomUiConfig.getUnreadBadgeStyle();
        updateColors(style, ColorUtils.setAlphaComponent(accent, 255), ColorUtils.setAlphaComponent(surface, 255), h);
        alpha = Math.max(0, Math.min(255, alpha));
        if (alpha == 0) return ink;
        float safeScale = Float.isNaN(scale) || Float.isInfinite(scale) || scale <= 0f ? 1f : scale;
        float radius = Math.max(0f, Math.min(h * (style == CustomUiConfig.BADGE_SQUIRCLE ? 0.36f : 0.5f),
                CustomUiConfig.scaleRadiusPx(CustomUiConfig.getUnreadBadgeRadiusDp()) * safeScale));
        if (gradient != null) {
            float spread = dpf2(1.8f) * safeScale;
            fill.setColor(ColorUtils.setAlphaComponent(base, Math.round(alpha * 0.20f)));
            canvas.drawRoundRect(bounds.left - spread, bounds.top - spread, bounds.right + spread, bounds.bottom + spread,
                    radius + spread, radius + spread, fill);
            canvas.save();
            canvas.translate(bounds.left, bounds.top);
            fill.setShader(gradient);
            fill.setAlpha(alpha);
            canvas.drawRoundRect(0, 0, w, h, radius, radius, fill);
            fill.setShader(null);
            canvas.restore();
            if (CustomUiConfig.isEffectiveGlassSheen()) {
                if (rimGradient == null || rimHeight != h || rimAlpha != alpha) {
                    rimHeight = h;
                    rimAlpha = alpha;
                    rimGradient = new LinearGradient(0, 0, 0, h,
                            ColorUtils.setAlphaComponent(Color.WHITE, Math.round(alpha * 0.36f)),
                            ColorUtils.setAlphaComponent(Color.WHITE, Math.round(alpha * 0.08f)),
                            Shader.TileMode.CLAMP);
                }
                canvas.save();
                canvas.translate(bounds.left, bounds.top);
                rim.setStrokeWidth(dpf2(0.60f) * safeScale);
                rim.setShader(rimGradient);
                canvas.drawRoundRect(0, 0, w, h, radius, radius, rim);
                rim.setShader(null);
                canvas.restore();
            }
        } else {
            fill.setColor(ColorUtils.setAlphaComponent(background, alpha));
            canvas.drawRoundRect(bounds, radius, radius, fill);
            if (style == CustomUiConfig.BADGE_OUTLINED) {
                rim.setStrokeWidth(dpf2(1.1f) * safeScale);
                rim.setColor(ColorUtils.setAlphaComponent(border, alpha));
                canvas.drawRoundRect(bounds, radius, radius, rim);
            } else if (style == CustomUiConfig.BADGE_SOFT_TINT) {
                rim.setStrokeWidth(dpf2(0.65f) * safeScale);
                rim.setColor(ColorUtils.setAlphaComponent(border, Math.round(alpha * 0.42f)));
                canvas.drawRoundRect(bounds, radius, radius, rim);
            }
        }
        if (outline != null) canvas.drawRoundRect(bounds, radius, radius, outline);
        return ink;
    }
}
