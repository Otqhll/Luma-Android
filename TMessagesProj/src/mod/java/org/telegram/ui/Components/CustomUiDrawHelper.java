package org.telegram.ui.Components;

import static org.telegram.messenger.AndroidUtilities.dp;
import static org.telegram.messenger.AndroidUtilities.dpf2;

import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.LayerDrawable;
import android.view.HapticFeedbackConstants;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.core.graphics.ColorUtils;

import org.telegram.lumamotion.PressMotion;
import org.telegram.lumastyle.AuraPalette;
import org.telegram.messenger.forkgram.CustomUiConfig;
import org.telegram.ui.ActionBar.Theme;

/**
 * High-precision, luminance-aware drawing & micro-interaction toolkit for all reconstructed
 * custom buttons, cards, badges, glass rims, and dock surfaces.
 *
 * Strictly derives base colors from Theme.getColor(...) + optional CustomUiConfig accent override,
 * ensuring clean readability across both Light and Dark Telegram themes.
 */
public class CustomUiDrawHelper {

    private static final Paint fillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private static final Paint sheenPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private static final Paint strokePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private static final Paint glowPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private static final Path tempPath = new Path();
    private static final RectF tempRect = new RectF();

    static {
        strokePaint.setStyle(Paint.Style.STROKE);
        glowPaint.setStyle(Paint.Style.FILL);
    }

    /** Keep text readable even when the user chooses a very bright or very dark accent. */
    public static int contrastText(int background) {
        int base = ColorUtils.setAlphaComponent(background, 255);
        if (ColorUtils.calculateContrast(Color.WHITE, base) >= 4.5) return Color.WHITE;
        int ink = 0xff102134;
        return ColorUtils.calculateContrast(ink, base) >= 4.5 ? ink : Color.BLACK;
    }

    /**
     * Preserve hue while deepening mid-bright saturated accents (red, blue, indigo, violet, orange, rose)
     * just enough for crisp white badge digits at WCAG AA 4.5:1. Very bright yellows/cyans/mints stay bright
     * so contrastText() picks deep navy ink cleanly.
     */
    public static int badgeFill(int accent) {
        int base = ColorUtils.setAlphaComponent(accent, 255);
        double whiteRatio = ColorUtils.calculateContrast(Color.WHITE, base);
        if (whiteRatio >= 4.5 || whiteRatio < 2.65) {
            return base;
        }
        float low = 0f, high = 0.45f;
        for (int i = 0; i < 8; i++) {
            float mid = (low + high) * 0.5f;
            int candidate = ColorUtils.blendARGB(base, Color.BLACK, mid);
            if (ColorUtils.calculateContrast(Color.WHITE, candidate) >= 4.5) high = mid;
            else low = mid;
        }
        return ColorUtils.blendARGB(base, Color.BLACK, high);
    }

    public static int readableText(int color, int surface) {
        return ensureContrast(color, surface, 4.5);
    }

    public static int ensureContrast(int color, int surface, double ratio) {
        int base = ColorUtils.setAlphaComponent(surface, 255);
        int solid = ColorUtils.compositeColors(color, base);
        if (ColorUtils.calculateContrast(solid, base) >= ratio) return solid;
        int target = contrastText(base);
        // Keep as much of the original hue as possible.
        float low = 0, high = 1;
        for (int i = 0; i < 8; i++) {
            float mid = (low + high) * 0.5f;
            int candidate = ColorUtils.blendARGB(solid, target, mid);
            if (ColorUtils.calculateContrast(candidate, base) >= ratio) high = mid;
            else low = mid;
        }
        return ColorUtils.blendARGB(solid, target, high);
    }

    /** Preserve custom accents. Use a deeper shade for light theme buttons with white labels. */
    public static int actionColor(int accent, int surface) {
        int color = ColorUtils.setAlphaComponent(accent, 255);
        if (!Theme.isCurrentThemeDark() && (!CustomUiConfig.isCustomMode() || CustomUiConfig.getAccentOverride() == 0)) {
            return readableText(color, Color.WHITE);
        }
        return ensureContrast(color, surface, 2.4);
    }

    /**
     * Resolves an effective corner radius in pixels for a given shape enum and bounds.
     */
    public static float resolveShapeCornerRadius(RectF bounds, int shapeType, float customRadiusDp) {
        float minDim = Math.min(bounds.width(), bounds.height());
        float half = minDim * 0.5f;
        switch (shapeType) {
            case CustomUiConfig.SHAPE_CIRCLE:
            case CustomUiConfig.SHAPE_SOFT_PILL:
                return half;
            case CustomUiConfig.SHAPE_SQUIRCLE:
                return Math.min(half, Math.max(minDim * 0.34f, CustomUiConfig.scaleRadiusPx(customRadiusDp)));
            case CustomUiConfig.SHAPE_ROUNDED_SQUARE:
                return Math.min(half * 0.65f, CustomUiConfig.scaleRadiusPx(Math.min(14f, customRadiusDp)));
            case CustomUiConfig.SHAPE_CUT_CORNER:
                return Math.min(half * 0.42f, CustomUiConfig.scaleRadiusPx(Math.min(11f, customRadiusDp)));
            default:
                return half;
        }
    }

    /**
     * Populates {@code outPath} with the requested geometric button shape (including beveled cut-corner octagon).
     */
    public static void buildShapePath(@NonNull Path outPath, @NonNull RectF rect, int shapeType, float customRadiusDp) {
        outPath.rewind();
        if (shapeType == CustomUiConfig.SHAPE_CUT_CORNER) {
            float cut = resolveShapeCornerRadius(rect, shapeType, customRadiusDp);
            float l = rect.left;
            float t = rect.top;
            float r = rect.right;
            float b = rect.bottom;
            outPath.moveTo(l + cut, t);
            outPath.lineTo(r - cut, t);
            outPath.lineTo(r, t + cut);
            outPath.lineTo(r, b - cut);
            outPath.lineTo(r - cut, b);
            outPath.lineTo(l + cut, b);
            outPath.lineTo(l, b - cut);
            outPath.lineTo(l, t + cut);
            outPath.close();
        } else {
            float rad = resolveShapeCornerRadius(rect, shapeType, customRadiusDp);
            outPath.addRoundRect(rect, rad, rad, Path.Direction.CW);
        }
    }

    /**
     * Computes a harmonious lighter/darker gradient partner for any accent color.
     */
    public static int shiftLuminance(int color, float delta) {
        float[] hsl = new float[3];
        ColorUtils.colorToHSL(color, hsl);
        hsl[2] = Math.max(0.08f, Math.min(0.92f, hsl[2] + delta));
        hsl[0] = (hsl[0] + (delta > 0 ? -12f : 14f) + 360f) % 360f;
        return ColorUtils.setAlphaComponent(ColorUtils.HSLToColor(hsl), Color.alpha(color));
    }

    /**
     * Computes a luminous iridescent companion hue for Liquid Prism Glass refraction edges.
     */
    public static int shiftHue(int color, float hueDeltaDeg) {
        float[] hsl = new float[3];
        ColorUtils.colorToHSL(color, hsl);
        hsl[0] = (hsl[0] + hueDeltaDeg + 360f) % 360f;
        hsl[1] = Math.max(0.45f, Math.min(0.95f, hsl[1] + 0.08f));
        hsl[2] = Math.max(0.48f, Math.min(0.80f, hsl[2] + 0.06f));
        return ColorUtils.setAlphaComponent(ColorUtils.HSLToColor(hsl), Color.alpha(color));
    }

    /**
     * Draws a flagship customizable Action Button surface (FAB or Send Button) supporting:
     * Solid Accent, Frosted Glass, Gradient Accent, Outlined Glass, and Glowing Accent,
     * with optional top-edge specular sheen and crisp border.
     */
    public static void drawStyledActionButton(
            @NonNull Canvas canvas,
            @NonNull RectF bounds,
            int shapeType,
            int btnStyle,
            float cornerRadiusDp,
            int accentColor,
            int alphaPct,
            float borderWidthDp,
            boolean isDark,
            boolean pressed
    ) {
        if (bounds.width() <= 0 || bounds.height() <= 0) {
            return;
        }
        int effectiveAccent = CustomUiConfig.getEffectiveAccent(accentColor);
        int prismCompanion = shiftHue(effectiveAccent, 52f);
        float alphaFrac = Math.max(0.3f, Math.min(1f, alphaPct / 100f));
        int surfaceBase = Theme.getColor(Theme.key_windowBackgroundWhite);

        // Subtle ambient glow behind glowing/gradient action buttons
        if (btnStyle == CustomUiConfig.BTN_STYLE_GLOWING || btnStyle == CustomUiConfig.BTN_STYLE_GRADIENT) {
            tempRect.set(bounds);
            tempRect.inset(-dpf2(3.4f), -dpf2(3.0f));
            tempRect.offset(0, dpf2(2.2f));
            buildShapePath(tempPath, tempRect, shapeType, cornerRadiusDp + 3f);
            glowPaint.setShader(null);
            glowPaint.setColor(ColorUtils.setAlphaComponent(effectiveAccent,
                    btnStyle == CustomUiConfig.BTN_STYLE_GLOWING ? (isDark ? 44 : 32) : (isDark ? 24 : 18)));
            canvas.drawPath(tempPath, glowPaint);

            tempRect.set(bounds);
            tempRect.inset(-dpf2(1.4f), -dpf2(1.2f));
            tempRect.offset(0, dpf2(1.2f));
            buildShapePath(tempPath, tempRect, shapeType, cornerRadiusDp + 1.2f);
            glowPaint.setColor(ColorUtils.setAlphaComponent(effectiveAccent,
                    btnStyle == CustomUiConfig.BTN_STYLE_GLOWING ? (isDark ? 76 : 56) : (isDark ? 40 : 30)));
            canvas.drawPath(tempPath, glowPaint);
        }

        buildShapePath(tempPath, bounds, shapeType, cornerRadiusDp);

        fillPaint.setShader(null);
        switch (btnStyle) {
            case CustomUiConfig.BTN_STYLE_GLASS: {
                int cTop = ColorUtils.blendARGB(surfaceBase, shiftLuminance(effectiveAccent, 0.14f), isDark ? 0.36f : 0.28f);
                int cBot = ColorUtils.blendARGB(surfaceBase, effectiveAccent, isDark ? 0.44f : 0.34f);
                int a = Math.round(255 * Math.min(0.94f, alphaFrac * (isDark ? 0.86f : 0.92f)));
                fillPaint.setShader(new LinearGradient(
                        bounds.left, bounds.top, bounds.right, bounds.bottom,
                        ColorUtils.setAlphaComponent(cTop, a),
                        ColorUtils.setAlphaComponent(cBot, a),
                        Shader.TileMode.CLAMP
                ));
                break;
            }
            case CustomUiConfig.BTN_STYLE_GRADIENT: {
                int cTop = shiftLuminance(effectiveAccent, 0.13f);
                int cMid = effectiveAccent;
                int cBot = ColorUtils.blendARGB(shiftLuminance(effectiveAccent, -0.10f), prismCompanion, 0.35f);
                int a = Math.round(255 * alphaFrac);
                fillPaint.setShader(new LinearGradient(
                        bounds.left, bounds.top, bounds.right, bounds.bottom,
                        new int[]{
                                ColorUtils.setAlphaComponent(cTop, a),
                                ColorUtils.setAlphaComponent(cMid, a),
                                ColorUtils.setAlphaComponent(cBot, a)
                        },
                        new float[]{0f, 0.52f, 1f},
                        Shader.TileMode.CLAMP
                ));
                break;
            }
            case CustomUiConfig.BTN_STYLE_OUTLINED_GLASS: {
                int blended = ColorUtils.blendARGB(surfaceBase, effectiveAccent, isDark ? 0.22f : 0.14f);
                int a = Math.round(255 * Math.min(0.86f, alphaFrac * 0.76f));
                fillPaint.setColor(ColorUtils.setAlphaComponent(blended, a));
                break;
            }
            case CustomUiConfig.BTN_STYLE_GLOWING: {
                int cTop = shiftLuminance(effectiveAccent, 0.17f);
                int cBot = ColorUtils.blendARGB(effectiveAccent, prismCompanion, 0.28f);
                int a = Math.round(255 * alphaFrac);
                fillPaint.setShader(new LinearGradient(
                        bounds.left, bounds.top, bounds.right, bounds.bottom,
                        ColorUtils.setAlphaComponent(cTop, a),
                        ColorUtils.setAlphaComponent(cBot, a),
                        Shader.TileMode.CLAMP
                ));
                break;
            }
            case CustomUiConfig.BTN_STYLE_SOLID:
            default: {
                int fill = pressed ? shiftLuminance(effectiveAccent, -0.06f) : effectiveAccent;
                fillPaint.setColor(ColorUtils.setAlphaComponent(fill, Math.round(255 * alphaFrac)));
                break;
            }
        }
        canvas.drawPath(tempPath, fillPaint);

        // Liquid lens specular crown + inner top-left caustic flare + tactile press flash
        if (CustomUiConfig.isEffectiveGlassSheen() || pressed) {
            canvas.save();
            canvas.clipPath(tempPath);
            if (CustomUiConfig.isEffectiveGlassSheen()) {
                int topWhite = isDark ? 0x2EFFFFFF : 0x4CFFFFFF;
                sheenPaint.setShader(new LinearGradient(
                        0, bounds.top, 0, bounds.top + bounds.height() * 0.44f,
                        new int[]{topWhite, isDark ? 0x0CFFFFFF : 0x16FFFFFF, 0x00FFFFFF},
                        new float[]{0f, 0.45f, 1f},
                        Shader.TileMode.CLAMP
                ));
                canvas.drawRect(bounds.left, bounds.top, bounds.right, bounds.top + bounds.height() * 0.46f, sheenPaint);

                sheenPaint.setShader(new RadialGradient(
                        bounds.left + bounds.width() * 0.28f,
                        bounds.top + bounds.height() * 0.18f,
                        Math.max(bounds.width(), bounds.height()) * 0.60f,
                        isDark ? 0x20FFFFFF : 0x34FFFFFF,
                        0x00FFFFFF,
                        Shader.TileMode.CLAMP
                ));
                canvas.drawRect(bounds, sheenPaint);
            }
            if (pressed) {
                sheenPaint.setShader(new RadialGradient(
                        bounds.centerX(), bounds.centerY(), Math.max(bounds.width(), bounds.height()) * 0.6f,
                        0x40FFFFFF, 0x00FFFFFF, Shader.TileMode.CLAMP
                ));
                canvas.drawRect(bounds, sheenPaint);
            }
            canvas.restore();
        }

        // Crisp Liquid Prism or Specular Crystal Rim
        float effBorder = borderWidthDp;
        if (btnStyle == CustomUiConfig.BTN_STYLE_OUTLINED_GLASS) {
            effBorder = Math.max(1.35f, effBorder);
        }
        if (effBorder > 0.05f) {
            float strokePx = dpf2(effBorder);
            tempRect.set(bounds);
            tempRect.inset(strokePx * 0.5f, strokePx * 0.5f);
            buildShapePath(tempPath, tempRect, shapeType, Math.max(2f, cornerRadiusDp - effBorder * 0.5f));
            strokePaint.setStrokeWidth(strokePx);
            if (btnStyle == CustomUiConfig.BTN_STYLE_OUTLINED_GLASS) {
                strokePaint.setShader(new LinearGradient(
                        tempRect.left, tempRect.top, tempRect.right, tempRect.bottom,
                        new int[]{
                                ColorUtils.setAlphaComponent(shiftLuminance(effectiveAccent, 0.16f), 210),
                                ColorUtils.setAlphaComponent(effectiveAccent, 185),
                                ColorUtils.setAlphaComponent(prismCompanion, 180)
                        },
                        new float[]{0f, 0.5f, 1f},
                        Shader.TileMode.CLAMP
                ));
            } else if (CustomUiConfig.isEffectiveGlassPrismRim()) {
                strokePaint.setShader(new LinearGradient(
                        tempRect.left, tempRect.top, tempRect.right, tempRect.bottom,
                        new int[]{
                                isDark ? 0x56FFFFFF : 0x78FFFFFF,
                                ColorUtils.setAlphaComponent(effectiveAccent, isDark ? 92 : 70),
                                ColorUtils.setAlphaComponent(prismCompanion, isDark ? 72 : 56)
                        },
                        new float[]{0f, 0.52f, 1f},
                        Shader.TileMode.CLAMP
                ));
            } else {
                int topRim = isDark ? 0x42FFFFFF : 0x60FFFFFF;
                int botRim = isDark ? 0x14FFFFFF : 0x20000000;
                strokePaint.setShader(new LinearGradient(
                        0, tempRect.top, 0, tempRect.bottom, topRim, botRim, Shader.TileMode.CLAMP
                ));
            }
            canvas.drawPath(tempPath, strokePaint);
        }
    }

    /**
     * Resolves high-contrast icon tint for a custom styled action button.
     */
    public static int resolveActionButtonIconColor(int btnStyle, int defaultIconColor, int accentColor, boolean isDark) {
        if (btnStyle == CustomUiConfig.BTN_STYLE_OUTLINED_GLASS) {
            return CustomUiConfig.getEffectiveAccent(accentColor);
        }
        if (btnStyle == CustomUiConfig.BTN_STYLE_GLASS) {
            return isDark ? 0xFFFFFFFF : CustomUiConfig.getEffectiveAccent(accentColor);
        }
        if (btnStyle == CustomUiConfig.BTN_STYLE_SOLID && CustomUiConfig.getAccentOverride() != 0) {
            return contrastText(CustomUiConfig.getEffectiveAccent(accentColor));
        }
        return defaultIconColor;
    }

    /**
     * Draws a glass/squircle/outlined pill container behind icon buttons in ActionBar or Chat Composer.
     */
    public static void drawIconButtonBackdrop(
            @NonNull Canvas canvas,
            float cx,
            float cy,
            float sizePx,
            int iconBtnStyle,
            float radiusDp,
            int accentColor,
            boolean isDark,
            boolean pressed
    ) {
        if (iconBtnStyle == CustomUiConfig.ICON_BTN_BARE || sizePx <= 0) {
            return;
        }
        float half = sizePx * 0.5f;
        tempRect.set(cx - half, cy - half, cx + half, cy + half);

        float rad;
        if (iconBtnStyle == CustomUiConfig.ICON_BTN_CIRCLE_GLASS) {
            rad = half;
        } else if (iconBtnStyle == CustomUiConfig.ICON_BTN_SQUIRCLE_GLASS) {
            rad = Math.min(half, CustomUiConfig.scaleRadiusPx(Math.min(13f, radiusDp)));
        } else {
            rad = Math.min(half, CustomUiConfig.scaleRadiusPx(radiusDp));
        }

        int surface = Theme.getColor(Theme.key_windowBackgroundWhite);
        int effAccent = CustomUiConfig.getEffectiveAccent(accentColor);

        fillPaint.setShader(null);
        if (iconBtnStyle == CustomUiConfig.ICON_BTN_SOFT_TINT) {
            int alpha = pressed ? (isDark ? 72 : 52) : (isDark ? 46 : 30);
            fillPaint.setColor(ColorUtils.setAlphaComponent(effAccent, alpha));
        } else if (iconBtnStyle == CustomUiConfig.ICON_BTN_OUTLINED_PILL) {
            int alpha = pressed ? (isDark ? 120 : 155) : (isDark ? 80 : 120);
            fillPaint.setColor(ColorUtils.setAlphaComponent(surface, alpha));
        } else {
            // Circular Glass or Squircle Glass
            int alpha = pressed ? (isDark ? 155 : 195) : (isDark ? 105 : 155);
            fillPaint.setColor(ColorUtils.setAlphaComponent(surface, alpha));
        }
        canvas.drawRoundRect(tempRect, rad, rad, fillPaint);

        if (CustomUiConfig.isEffectiveGlassSheen() && iconBtnStyle != CustomUiConfig.ICON_BTN_SOFT_TINT) {
            sheenPaint.setShader(new LinearGradient(
                    0, tempRect.top, 0, tempRect.top + sizePx * 0.42f,
                    isDark ? 0x1CFFFFFF : 0x32FFFFFF, 0x00FFFFFF, Shader.TileMode.CLAMP
            ));
            canvas.drawRoundRect(tempRect, rad, rad, sheenPaint);
        }

        // Border
        float strokePx = dpf2(iconBtnStyle == CustomUiConfig.ICON_BTN_OUTLINED_PILL ? 1.15f : 0.75f);
        tempRect.inset(strokePx * 0.5f, strokePx * 0.5f);
        strokePaint.setStrokeWidth(strokePx);
        if (iconBtnStyle == CustomUiConfig.ICON_BTN_OUTLINED_PILL) {
            strokePaint.setShader(null);
            strokePaint.setColor(ColorUtils.setAlphaComponent(effAccent, isDark ? 165 : 145));
        } else {
            strokePaint.setShader(new LinearGradient(
                    0, tempRect.top, 0, tempRect.bottom,
                    isDark ? 0x3CFFFFFF : 0x52FFFFFF,
                    isDark ? 0x12FFFFFF : 0x1E000000,
                    Shader.TileMode.CLAMP
            ));
        }
        canvas.drawRoundRect(tempRect, Math.max(1f, rad - strokePx * 0.5f), Math.max(1f, rad - strokePx * 0.5f), strokePaint);
    }

    /**
     * Draws a reconstructed glass card surface (for DialogCell rows, floating header island, studio cards).
     */
    public static void drawGlassCardSurface(
            @NonNull Canvas canvas,
            @NonNull RectF rect,
            float radiusPx,
            int fillColor,
            int opacityPct,
            boolean outlined,
            boolean pinnedHighlight,
            int accentColor,
            boolean isDark
    ) {
        drawGlassCardSurface(canvas, rect, radiusPx, fillColor, opacityPct, outlined, pinnedHighlight, accentColor, isDark, -1);
    }

    /**
     * Draws a refined chat-row or glass card surface tuned specifically for {@code rowStyle}.
     */
    public static void drawGlassCardSurface(
            @NonNull Canvas canvas,
            @NonNull RectF rect,
            float radiusPx,
            int fillColor,
            int opacityPct,
            boolean outlined,
            boolean pinnedHighlight,
            int accentColor,
            boolean isDark,
            int rowStyle
    ) {
        if (rect.width() <= 0 || rect.height() <= 0) {
            return;
        }
        int effAccent = CustomUiConfig.getEffectiveAccent(accentColor);
        float userFrac = Math.max(0.15f, Math.min(1f, opacityPct / 100f));

        // Dedicated ultra-clean chat-row styles that harmonize with wallpapers instead of looking boxy.
        if (rowStyle == CustomUiConfig.ROW_STYLE_SOFT_CARDS
                || rowStyle == CustomUiConfig.ROW_STYLE_OUTLINED_CARDS
                || rowStyle == CustomUiConfig.ROW_STYLE_FLOATING_GLASS) {
            boolean soft = rowStyle == CustomUiConfig.ROW_STYLE_SOFT_CARDS;
            boolean contour = rowStyle == CustomUiConfig.ROW_STYLE_OUTLINED_CARDS;
            boolean frosted = rowStyle == CustomUiConfig.ROW_STYLE_FLOATING_GLASS;

            int baseFill = pinnedHighlight
                    ? ColorUtils.blendARGB(fillColor, effAccent, isDark ? 0.14f : 0.08f)
                    : fillColor;

            // Keep cards translucent and airy while preserving subtitle readability over bright wallpaper patches.
            int cardAlpha;
            if (contour) {
                cardAlpha = Math.round(255 * (isDark ? (0.18f + 0.34f * userFrac) : (0.26f + 0.42f * userFrac)));
            } else if (soft) {
                cardAlpha = Math.round(255 * (isDark ? (0.26f + 0.38f * userFrac) : (0.40f + 0.42f * userFrac)));
            } else {
                cardAlpha = Math.round(255 * (isDark ? (0.24f + 0.38f * userFrac) : (0.36f + 0.44f * userFrac)));
            }

            if (frosted && CustomUiConfig.isChatRowShadow()) {
                tempRect.set(rect.left + dpf2(0.8f), rect.top + dpf2(1.8f), rect.right - dpf2(0.8f), rect.bottom + dpf2(2.6f));
                glowPaint.setShader(null);
                glowPaint.setColor(isDark ? 0x1A000000 : 0x0C000000);
                canvas.drawRoundRect(tempRect, radiusPx, radiusPx, glowPaint);
            }

            if (soft) {
                int tone = CustomUiConfig.isCustomMode() && CustomUiConfig.isTonalCards()
                        ? AuraPalette.surface(fillColor, effAccent, isDark, pinnedHighlight)
                        : ColorUtils.blendARGB(baseFill, effAccent, pinnedHighlight ? (isDark ? 0.12f : 0.08f) : (isDark ? 0.04f : 0.025f));
                fillPaint.setShader(null);
                fillPaint.setColor(ColorUtils.setAlphaComponent(tone, cardAlpha));
                canvas.drawRoundRect(rect, radiusPx, radiusPx, fillPaint);
            } else if (contour) {
                fillPaint.setShader(null);
                fillPaint.setColor(ColorUtils.setAlphaComponent(baseFill, cardAlpha));
                canvas.drawRoundRect(rect, radiusPx, radiusPx, fillPaint);

                float strokePx = dpf2(0.72f);
                tempRect.set(rect);
                tempRect.inset(strokePx * 0.5f, strokePx * 0.5f);
                strokePaint.setStrokeWidth(strokePx);
                strokePaint.setShader(null);
                int borderColor = pinnedHighlight
                        ? ColorUtils.setAlphaComponent(effAccent, isDark ? 120 : 96)
                        : (isDark ? 0x2CFFFFFF : 0x22000000);
                strokePaint.setColor(borderColor);
                canvas.drawRoundRect(tempRect, Math.max(1f, radiusPx - strokePx * 0.5f), Math.max(1f, radiusPx - strokePx * 0.5f), strokePaint);
            } else {
                // Frosted Glass: delicate luminance falloff + whisper-thin top-lit rim, zero plastic sheen band.
                int topTint = isDark
                        ? ColorUtils.blendARGB(baseFill, Color.WHITE, 0.055f)
                        : ColorUtils.blendARGB(baseFill, Color.WHITE, 0.24f);
                int botTint = isDark
                        ? ColorUtils.blendARGB(baseFill, Color.BLACK, 0.04f)
                        : ColorUtils.blendARGB(baseFill, effAccent, 0.02f);
                fillPaint.setShader(new LinearGradient(
                        0, rect.top, 0, rect.bottom,
                        ColorUtils.setAlphaComponent(topTint, Math.min(255, cardAlpha + (isDark ? 10 : 14))),
                        ColorUtils.setAlphaComponent(botTint, cardAlpha),
                        Shader.TileMode.CLAMP
                ));
                canvas.drawRoundRect(rect, radiusPx, radiusPx, fillPaint);

                float strokePx = dpf2(0.62f);
                tempRect.set(rect);
                tempRect.inset(strokePx * 0.5f, strokePx * 0.5f);
                strokePaint.setStrokeWidth(strokePx);
                int rimTop = pinnedHighlight
                        ? ColorUtils.setAlphaComponent(effAccent, isDark ? 105 : 85)
                        : (isDark ? 0x2CFFFFFF : 0x7AFFFFFF);
                int rimMid = isDark ? 0x10FFFFFF : 0x24FFFFFF;
                int rimBot = isDark ? 0x06FFFFFF : 0x14000000;
                strokePaint.setShader(new LinearGradient(
                        0, tempRect.top, 0, tempRect.bottom,
                        new int[]{rimTop, rimMid, rimBot},
                        new float[]{0f, 0.38f, 1f},
                        Shader.TileMode.CLAMP
                ));
                canvas.drawRoundRect(tempRect, Math.max(1f, radiusPx - strokePx * 0.5f), Math.max(1f, radiusPx - strokePx * 0.5f), strokePaint);
            }

            if (pinnedHighlight) {
                float barW = dpf2(2.2f);
                float barH = Math.min(dp(22), rect.height() * 0.38f);
                float barTop = rect.centerY() - barH * 0.5f;
                float barLeft = rect.left + dpf2(3f);
                glowPaint.setShader(null);
                glowPaint.setColor(ColorUtils.setAlphaComponent(effAccent, isDark ? 210 : 190));
                canvas.drawRoundRect(barLeft, barTop, barLeft + barW, barTop + barH, barW * 0.5f, barW * 0.5f, glowPaint);
            }
            return;
        }

        int baseAlpha = Math.round(255 * userFrac);
        if (!outlined && CustomUiConfig.isCustomMode() && CustomUiConfig.isTonalCards()) {
            int color = AuraPalette.surface(fillColor, effAccent, isDark, pinnedHighlight);
            fillPaint.setShader(null);
            fillPaint.setColor(ColorUtils.setAlphaComponent(color, baseAlpha));
            canvas.drawRoundRect(rect, radiusPx, radiusPx, fillPaint);
            return;
        }
        int prismCol = shiftHue(effAccent, 48f);

        // Soft elevation shadow behind floating glass cards (header island, dock, menus)
        if (CustomUiConfig.isChatRowShadow()) {
            tempRect.set(rect.left + dpf2(0.8f), rect.top + dpf2(2.0f), rect.right - dpf2(0.8f), rect.bottom + dpf2(2.8f));
            glowPaint.setShader(null);
            glowPaint.setColor(isDark ? 0x1E000000 : 0x10000000);
            canvas.drawRoundRect(tempRect, radiusPx, radiusPx, glowPaint);
        }

        int surface = pinnedHighlight
                ? ColorUtils.blendARGB(fillColor, effAccent, isDark ? 0.14f : 0.08f)
                : fillColor;

        int topSurface = isDark
                ? ColorUtils.blendARGB(surface, Color.WHITE, 0.05f)
                : ColorUtils.blendARGB(surface, Color.WHITE, 0.20f);
        int botSurface = isDark
                ? ColorUtils.blendARGB(surface, effAccent, 0.03f)
                : ColorUtils.blendARGB(surface, effAccent, 0.02f);
        fillPaint.setShader(new LinearGradient(
                0, rect.top, 0, rect.bottom,
                ColorUtils.setAlphaComponent(topSurface, Math.min(255, baseAlpha + 6)),
                ColorUtils.setAlphaComponent(botSurface, baseAlpha),
                Shader.TileMode.CLAMP
        ));
        canvas.drawRoundRect(rect, radiusPx, radiusPx, fillPaint);

        if (CustomUiConfig.isEffectiveGlassSheen()) {
            // Subtle shallow top edge highlight instead of a thick glossy band
            sheenPaint.setShader(new LinearGradient(
                    0, rect.top, 0, rect.top + Math.min(dp(16), rect.height() * 0.28f),
                    isDark ? 0x1AFFFFFF : 0x36FFFFFF, 0x00FFFFFF, Shader.TileMode.CLAMP
            ));
            canvas.drawRoundRect(rect, radiusPx, radiusPx, sheenPaint);
        }

        // Refined contour rim
        float strokePx = dpf2(outlined ? 0.95f : 0.65f);
        tempRect.set(rect);
        tempRect.inset(strokePx * 0.5f, strokePx * 0.5f);
        strokePaint.setStrokeWidth(strokePx);
        if (outlined) {
            strokePaint.setShader(new LinearGradient(
                    tempRect.left, tempRect.top, tempRect.right, tempRect.bottom,
                    new int[]{
                            ColorUtils.setAlphaComponent(shiftLuminance(effAccent, 0.12f), isDark ? 145 : 120),
                            ColorUtils.setAlphaComponent(prismCol, isDark ? 92 : 76),
                            ColorUtils.setAlphaComponent(isDark ? 0xFFFFFFFF : 0xFF000000, isDark ? 42 : 30)
                    },
                    new float[]{0f, 0.55f, 1f},
                    Shader.TileMode.CLAMP
            ));
        } else if (CustomUiConfig.isEffectiveGlassPrismRim()) {
            strokePaint.setShader(new LinearGradient(
                    tempRect.left, tempRect.top, tempRect.right, tempRect.bottom,
                    new int[]{
                            isDark ? 0x3AFFFFFF : 0x6CFFFFFF,
                            ColorUtils.setAlphaComponent(effAccent, isDark ? 46 : 32),
                            ColorUtils.setAlphaComponent(prismCol, isDark ? 34 : 22)
                    },
                    new float[]{0f, 0.55f, 1f},
                    Shader.TileMode.CLAMP
            ));
        } else {
            strokePaint.setShader(new LinearGradient(
                    0, tempRect.top, 0, tempRect.bottom,
                    isDark ? 0x2EFFFFFF : 0x56FFFFFF,
                    isDark ? 0x0CFFFFFF : 0x16000000,
                    Shader.TileMode.CLAMP
            ));
        }
        float innerRad = Math.max(1f, radiusPx - strokePx * 0.5f);
        canvas.drawRoundRect(tempRect, innerRad, innerRad, strokePaint);

        if (pinnedHighlight) {
            float barW = dpf2(2.4f);
            float barH = Math.min(dp(22), rect.height() * 0.40f);
            float barTop = rect.centerY() - barH * 0.5f;
            float barLeft = rect.left + dpf2(3f);
            glowPaint.setShader(null);
            glowPaint.setColor(ColorUtils.setAlphaComponent(effAccent, isDark ? 215 : 195));
            canvas.drawRoundRect(barLeft, barTop, barLeft + barW, barTop + barH, barW * 0.5f, barW * 0.5f, glowPaint);
        }
    }

    /**
     * Draws independently enabled glow and specular rim around a chat message bubble.
     */
    public static void drawBubbleDecoration(
            @NonNull Canvas canvas,
            @NonNull RectF rect,
            float radiusPx,
            int strength,
            boolean isOut,
            int accentColor,
            boolean isDark
    ) {
        org.telegram.lumastyle.ConversationBubbleRim.draw(canvas, rect, null, radiusPx,
                strength, isOut, accentColor, isDark, 1f);
    }

    /**
     * Draws a crisp specular glass rim, accent outline, or soft tint highlight over any rounded surface
     * (Profile buttons, Reaction pills, Service/Date pills, Popup frames).
     */
    public static void drawSurfaceRimOverlay(
            @NonNull Canvas canvas,
            @NonNull RectF rect,
            float radiusPx,
            int styleMode,
            int accentColor,
            boolean isDark,
            float alpha
    ) {
        if (alpha <= 0.02f || rect.width() <= dp(4) || rect.height() <= dp(4)) {
            return;
        }
        int effAccent = CustomUiConfig.getEffectiveAccent(accentColor);
        float aClamped = Math.max(0f, Math.min(1f, alpha));

        if (styleMode == 3) {
            // Soft Pill / Capsule sheen + tinted wash
            fillPaint.setShader(null);
            fillPaint.setColor(ColorUtils.setAlphaComponent(effAccent, Math.round((isDark ? 34 : 24) * aClamped)));
            canvas.drawRoundRect(rect, radiusPx, radiusPx, fillPaint);
        }

        if (CustomUiConfig.isEffectiveGlassSheen() && (styleMode == 1 || styleMode == 3)) {
            sheenPaint.setShader(new LinearGradient(
                    0, rect.top, 0, rect.top + Math.min(dp(16), rect.height() * 0.38f),
                    ColorUtils.setAlphaComponent(0xFFFFFFFF, Math.round((isDark ? 22 : 42) * aClamped)),
                    0x00FFFFFF,
                    Shader.TileMode.CLAMP
            ));
            canvas.drawRoundRect(rect, radiusPx, radiusPx, sheenPaint);
        }

        float strokePx = dpf2(styleMode == 2 ? 0.95f : 0.65f);
        tempRect.set(rect);
        tempRect.inset(strokePx * 0.5f, strokePx * 0.5f);
        strokePaint.setStrokeWidth(strokePx);
        if (styleMode == 2) {
            // Outlined accent contour
            strokePaint.setShader(new LinearGradient(
                    tempRect.left, tempRect.top, tempRect.right, tempRect.bottom,
                    ColorUtils.setAlphaComponent(shiftLuminance(effAccent, 0.10f), Math.round((isDark ? 152 : 132) * aClamped)),
                    ColorUtils.setAlphaComponent(effAccent, Math.round((isDark ? 92 : 80) * aClamped)),
                    Shader.TileMode.CLAMP
            ));
        } else {
            strokePaint.setShader(new LinearGradient(
                    0, tempRect.top, 0, tempRect.bottom,
                    ColorUtils.setAlphaComponent(0xFFFFFFFF, Math.round((isDark ? 42 : 68) * aClamped)),
                    ColorUtils.setAlphaComponent(isDark ? 0xFFFFFFFF : 0xFF000000, Math.round((isDark ? 12 : 20) * aClamped)),
                    Shader.TileMode.CLAMP
            ));
        }
        float innerRad = Math.max(dpf2(2), radiusPx - strokePx * 0.5f);
        canvas.drawRoundRect(tempRect, innerRad, innerRad, strokePaint);
    }

    /**
     * Builds a styled rounded pill drawable for AlertDialog action buttons with ripple touch feedback.
     */
    public static Drawable createAlertButtonBackground(int alertBtnStyle, int buttonColor, boolean isPositive, boolean isDark) {
        float rad = CustomUiConfig.scaleRadiusPx(alertBtnStyle == CustomUiConfig.ALERT_BTN_OUTLINED ? 12f : 18f);
        GradientDrawable bg = new GradientDrawable();
        bg.setCornerRadius(rad);
        if (alertBtnStyle == CustomUiConfig.ALERT_BTN_FILLED_PILL && isPositive) {
            bg.setColor(buttonColor);
            bg.setStroke(Math.max(1, dp(0.65f)), ColorUtils.setAlphaComponent(0xFFFFFFFF, isDark ? 40 : 56));
        } else if (alertBtnStyle == CustomUiConfig.ALERT_BTN_OUTLINED) {
            bg.setColor(ColorUtils.setAlphaComponent(buttonColor, isDark ? 22 : 14));
            bg.setStroke(Math.max(1, dp(1.0f)), ColorUtils.setAlphaComponent(buttonColor, isDark ? 160 : 138));
        } else {
            // Soft Tint Pill (or non-positive button in Filled Pill mode)
            bg.setColor(ColorUtils.setAlphaComponent(buttonColor, isPositive ? (isDark ? 42 : 28) : (isDark ? 22 : 14)));
            bg.setStroke(Math.max(1, dp(0.6f)), ColorUtils.setAlphaComponent(buttonColor, isDark ? 52 : 36));
        }
        Drawable ripple = Theme.getRoundRectSelectorDrawable((int) rad, buttonColor);
        return new LayerDrawable(new Drawable[]{bg, ripple});
    }

    /**
     * Applies smooth spring-like press bounce scaling to any button View when Custom Mode bounce is enabled.
     */
    public static void applyPressBounce(@NonNull View view, boolean pressed) {
        PressMotion.update(view, pressed);
    }

    /**
     * Performs optional tactile click feedback matching the user's CustomUiConfig haptic level.
     */
    public static void performHaptic(@NonNull View view, boolean strong) {
        int lvl = CustomUiConfig.getHapticLevel();
        if (lvl <= 0) {
            return;
        }
        try {
            int constant = (strong || lvl >= 2)
                    ? HapticFeedbackConstants.KEYBOARD_TAP
                    : HapticFeedbackConstants.CLOCK_TICK;
            view.performHapticFeedback(constant);
        } catch (Throwable ignored) {
        }
    }
}
