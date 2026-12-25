package org.telegram.ui.Components;

import static org.telegram.messenger.AndroidUtilities.dpf2;

import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Shader;

import androidx.core.graphics.ColorUtils;

import org.telegram.messenger.forkgram.CustomUiConfig;

/** Shared by chat rows and the studio. Uses unit-height shaders so resize and alpha animations allocate nothing. */
public final class ChatUnreadBadge {
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint rim = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint shadow = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint sheen = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF tmpRect = new RectF();
    private final Matrix shaderMatrix = new Matrix();
    private final LinearGradient rimGradient = new LinearGradient(
            0f, 0f, 0f, 1f, 0xFFFFFFFF, 0x1AFFFFFF, Shader.TileMode.CLAMP);
    private final LinearGradient sheenGradient = new LinearGradient(
            0f, 0f, 0f, 0.48f, 0xFFFFFFFF, 0x00FFFFFF, Shader.TileMode.CLAMP);

    private int style = -1;
    private int base, surface, ink, background, border;
    private boolean darkSurface, mutedTone;
    private LinearGradient fillGradient;

    public ChatUnreadBadge() {
        rim.setStyle(Paint.Style.STROKE);
    }

    private void updateColors(int style, int base, int surface) {
        if (this.style == style && this.base == base && this.surface == surface) return;
        this.style = style;
        this.base = base;
        this.surface = surface;
        darkSurface = ColorUtils.calculateLuminance(surface) < 0.4;
        int r = Color.red(base), g = Color.green(base), b = Color.blue(base);
        mutedTone = Math.max(r, Math.max(g, b)) - Math.min(r, Math.min(g, b)) < 28;
        fillGradient = null;

        if (style == CustomUiConfig.BADGE_OUTLINED || style == CustomUiConfig.BADGE_SOFT_TINT) {
            // Composite against a known surface so a photo behind a translucent row cannot wash out the number.
            float strength;
            if (style == CustomUiConfig.BADGE_OUTLINED) {
                strength = darkSurface ? (mutedTone ? 0.12f : 0.16f) : (mutedTone ? 0.08f : 0.10f);
            } else {
                strength = darkSurface ? (mutedTone ? 0.28f : 0.36f) : (mutedTone ? 0.16f : 0.22f);
            }
            background = ColorUtils.blendARGB(surface, base, strength);
            ink = CustomUiDrawHelper.readableText(base, background);
            border = CustomUiDrawHelper.ensureContrast(base, background, 3.0);
        } else {
            background = CustomUiDrawHelper.badgeFill(base);
            ink = CustomUiDrawHelper.contrastText(background);
            // Only shift in the contrast-preserving direction so both gradient ends keep >= 4.5:1 against ink.
            boolean lightInk = ink == Color.WHITE;
            int start;
            int end;
            if (style == CustomUiConfig.BADGE_GLASS_GLOW) {
                start = lightInk ? background : ColorUtils.blendARGB(background, Color.WHITE, mutedTone ? 0.14f : 0.24f);
                end = lightInk ? ColorUtils.blendARGB(background, Color.BLACK, mutedTone ? 0.13f : 0.18f) : background;
            } else {
                start = lightInk ? background : ColorUtils.blendARGB(background, Color.WHITE, mutedTone ? 0.10f : 0.16f);
                end = lightInk ? ColorUtils.blendARGB(background, Color.BLACK, mutedTone ? 0.09f : 0.12f) : background;
            }
            fillGradient = new LinearGradient(0f, 0f, 0f, 1f, start, end, Shader.TileMode.CLAMP);
        }
    }

    private void applyUnitShader(Paint paint, LinearGradient shader, RectF bounds, int alpha) {
        shaderMatrix.setScale(1f, bounds.height());
        shaderMatrix.postTranslate(bounds.left, bounds.top);
        shader.setLocalMatrix(shaderMatrix);
        paint.setColor(Color.WHITE);
        paint.setAlpha(alpha);
        paint.setShader(shader);
    }

    private static int scaledAlpha(int alpha, int factor) {
        return (alpha * factor + 127) / 255;
    }

    private void drawContactShadow(Canvas canvas, RectF bounds, float radius, int alpha, float safeScale, boolean glassGlow) {
        float outerSpread = dpf2(1.25f) * safeScale;
        float outerOffset = dpf2(0.85f) * safeScale;
        int outerAlpha = style == CustomUiConfig.BADGE_OUTLINED
                ? (darkSurface ? 16 : 9)
                : (darkSurface ? 32 : 16);
        shadow.setColor(ColorUtils.setAlphaComponent(Color.BLACK, scaledAlpha(alpha, outerAlpha)));
        canvas.drawRoundRect(bounds.left - outerSpread, bounds.top + outerOffset - outerSpread * 0.45f,
                bounds.right + outerSpread, bounds.bottom + outerOffset + outerSpread * 0.55f,
                radius + outerSpread, radius + outerSpread, shadow);

        float coreSpread = dpf2(0.3f) * safeScale;
        float coreOffset = dpf2(0.45f) * safeScale;
        int coreAlpha = style == CustomUiConfig.BADGE_OUTLINED
                ? (darkSurface ? 22 : 12)
                : (darkSurface ? 48 : 26);
        shadow.setColor(ColorUtils.setAlphaComponent(Color.BLACK, scaledAlpha(alpha, coreAlpha)));
        canvas.drawRoundRect(bounds.left - coreSpread, bounds.top + coreOffset,
                bounds.right + coreSpread, bounds.bottom + coreOffset + coreSpread * 0.4f,
                radius + coreSpread, radius + coreSpread, shadow);

        if (glassGlow && !mutedTone) {
            float glowSpread = dpf2(1.9f) * safeScale;
            float glowOffset = dpf2(0.65f) * safeScale;
            int glowAlpha = darkSurface ? 56 : 42;
            shadow.setColor(ColorUtils.setAlphaComponent(base, scaledAlpha(alpha, glowAlpha)));
            canvas.drawRoundRect(bounds.left - glowSpread, bounds.top + glowOffset - glowSpread * 0.55f,
                    bounds.right + glowSpread, bounds.bottom + glowOffset + glowSpread * 0.65f,
                    radius + glowSpread, radius + glowSpread, shadow);
        }
    }

    private void drawInsetRim(Canvas canvas, RectF bounds, float radius, float extraInset, float strokeWidth, int alpha) {
        float inset = extraInset + strokeWidth * 0.5f;
        tmpRect.set(bounds.left + inset, bounds.top + inset, bounds.right - inset, bounds.bottom - inset);
        if (tmpRect.right <= tmpRect.left || tmpRect.bottom <= tmpRect.top) return;
        float innerRadius = Math.max(0f, radius - inset);
        rim.setStrokeWidth(strokeWidth);
        applyUnitShader(rim, rimGradient, tmpRect, alpha);
        canvas.drawRoundRect(tmpRect, innerRadius, innerRadius, rim);
        rim.setShader(null);
    }

    private void drawTopSheen(Canvas canvas, RectF bounds, float radius, float inset, int alpha) {
        tmpRect.set(bounds.left + inset, bounds.top + inset, bounds.right - inset, bounds.bottom - inset);
        if (tmpRect.right <= tmpRect.left || tmpRect.bottom <= tmpRect.top) return;
        float innerRadius = Math.max(0f, radius - inset);
        applyUnitShader(sheen, sheenGradient, tmpRect, alpha);
        canvas.drawRoundRect(tmpRect, innerRadius, innerRadius, sheen);
        sheen.setShader(null);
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
        updateColors(style, ColorUtils.setAlphaComponent(accent, 255), ColorUtils.setAlphaComponent(surface, 255));
        alpha = Math.max(0, Math.min(255, alpha));
        if (alpha == 0) return ink;
        float safeScale = Float.isNaN(scale) || Float.isInfinite(scale) || scale <= 0f ? 1f : scale;
        float radius = Math.max(0f, Math.min(h * (style == CustomUiConfig.BADGE_SQUIRCLE ? 0.36f : 0.5f),
                CustomUiConfig.scaleRadiusPx(CustomUiConfig.getUnreadBadgeRadiusDp()) * safeScale));
        boolean sheenEnabled = CustomUiConfig.isEffectiveGlassSheen();
        boolean glassGlow = style == CustomUiConfig.BADGE_GLASS_GLOW;

        // Suppress wide outer drop shadow when a cutout stroke separates the badge from underlying artwork.
        if (outline == null) {
            drawContactShadow(canvas, bounds, radius, alpha, safeScale, glassGlow);
        }

        if (fillGradient != null) {
            applyUnitShader(fill, fillGradient, bounds, alpha);
            canvas.drawRoundRect(bounds, radius, radius, fill);
            fill.setShader(null);

            float sheenStrength;
            if (glassGlow) {
                sheenStrength = sheenEnabled ? (mutedTone ? 0.16f : 0.28f) : (mutedTone ? 0.08f : 0.14f);
            } else {
                sheenStrength = sheenEnabled ? (mutedTone ? 0.11f : 0.19f) : (mutedTone ? 0.04f : 0.08f);
            }
            if (sheenStrength > 0f) {
                drawTopSheen(canvas, bounds, radius, dpf2(0.55f) * safeScale, Math.round(alpha * sheenStrength));
            }
            float rimStrength = glassGlow
                    ? (sheenEnabled ? (mutedTone ? 0.28f : 0.44f) : (mutedTone ? 0.20f : 0.30f))
                    : (mutedTone ? 0.18f : 0.28f);
            drawInsetRim(canvas, bounds, radius, 0f, Math.max(0.75f, dpf2(0.60f) * safeScale), Math.round(alpha * rimStrength));
        } else {
            fill.setColor(ColorUtils.setAlphaComponent(background, alpha));
            canvas.drawRoundRect(bounds, radius, radius, fill);

            boolean outlined = style == CustomUiConfig.BADGE_OUTLINED;
            float strokeW = Math.max(0.8f, dpf2(outlined ? 1.1f : 0.72f) * safeScale);
            float inset = strokeW * 0.5f;
            tmpRect.set(bounds.left + inset, bounds.top + inset, bounds.right - inset, bounds.bottom - inset);
            if (tmpRect.right > tmpRect.left && tmpRect.bottom > tmpRect.top) {
                float innerRadius = Math.max(0f, radius - inset);
                rim.setShader(null);
                rim.setStrokeWidth(strokeW);
                float borderAlpha = outlined ? 1f : (darkSurface ? 0.48f : 0.38f);
                rim.setColor(ColorUtils.setAlphaComponent(border, Math.round(alpha * borderAlpha)));
                canvas.drawRoundRect(tmpRect, innerRadius, innerRadius, rim);

                if (h > strokeW * 4.5f) {
                    float specInset = strokeW + dpf2(0.35f) * safeScale;
                    float specAlpha = darkSurface ? (mutedTone ? 0.14f : 0.22f) : (mutedTone ? 0.20f : 0.30f);
                    if (sheenEnabled) specAlpha = Math.min(0.45f, specAlpha + 0.08f);
                    drawInsetRim(canvas, bounds, radius, specInset, Math.max(0.6f, dpf2(0.50f) * safeScale),
                            Math.round(alpha * specAlpha));
                    if (!outlined && sheenEnabled) {
                        drawTopSheen(canvas, bounds, radius, specInset,
                                Math.round(alpha * (darkSurface ? 0.10f : 0.16f)));
                    }
                }
            }
        }
        if (outline != null) canvas.drawRoundRect(bounds, radius, radius, outline);
        return ink;
    }
}
