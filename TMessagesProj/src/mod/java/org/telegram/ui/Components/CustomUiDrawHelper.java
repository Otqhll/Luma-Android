package org.telegram.ui.Components;

import static org.telegram.messenger.AndroidUtilities.dp;
import static org.telegram.messenger.AndroidUtilities.dpf2;

import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;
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

/** Shared by the Studio preview and views drawn on the UI thread. */
public class CustomUiDrawHelper {

    private static final Paint fillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private static final Paint strokePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private static final Paint shadowPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private static final Path tempPath = new Path();
    private static final RectF tempRect = new RectF();
    private static final Matrix shaderMatrix = new Matrix();
    private static final float[] tempHsl = new float[3];
    private static final LinearGradient sheen = new LinearGradient(
            0, 0, 0, .48f, new int[]{Color.WHITE, 0x38FFFFFF, 0x00FFFFFF},
            new float[]{0f, .42f, 1f}, Shader.TileMode.CLAMP);
    private static LinearGradient prism, buttonGradient;
    private static int prismAccent, buttonAccent;
    private static boolean prismDark;
    private static int iconSurface, iconTint, iconInk;

    static {
        strokePaint.setStyle(Paint.Style.STROKE);
    }

    private static int surfaceAlpha(int opacityPct) {
        return (Math.max(0, Math.min(100, opacityPct)) * 255 + 50) / 100;
    }

    private static void solid(Paint paint, int color) {
        paint.setShader(null);
        paint.setColor(color);
    }

    // A shader inherits Paint alpha. Always replace the previous item's alpha, even for an opaque fill.
    private static void gradient(Paint paint, LinearGradient shader, RectF bounds, int alpha) {
        shaderMatrix.setScale(bounds.width(), bounds.height());
        shaderMatrix.postTranslate(bounds.left, bounds.top);
        shader.setLocalMatrix(shaderMatrix);
        paint.setColor(Color.WHITE);
        paint.setAlpha(alpha);
        paint.setShader(shader);
    }

    private static void glassEdge(RectF bounds, int accent, boolean dark, float alpha) {
        if (!CustomUiConfig.isEffectiveGlassPrismRim()) {
            solid(strokePaint, ColorUtils.setAlphaComponent(dark ? Color.WHITE : Color.BLACK,
                    Math.round((dark ? 36 : 22) * alpha)));
            return;
        }
        if (prism == null || prismAccent != accent || prismDark != dark) {
            prismAccent = accent;
            prismDark = dark;
            int spec = dark ? Color.WHITE : ColorUtils.blendARGB(Color.WHITE, accent, .28f);
            int mid = ColorUtils.setAlphaComponent(accent, dark ? 110 : 140);
            int tail = ColorUtils.setAlphaComponent(shiftHue(accent, 48f), dark ? 190 : 210);
            prism = new LinearGradient(0, 0, 1, 1, new int[]{spec, mid, mid, tail},
                    new float[]{0f, .3f, .7f, 1f}, Shader.TileMode.CLAMP);
        }
        gradient(strokePaint, prism, bounds, Math.round((dark ? 66 : 78) * alpha));
    }

    private static void drawGlassFinish(Canvas canvas, RectF bounds, float radius, int accent, boolean dark, float alpha) {
        if (CustomUiConfig.isEffectiveGlassSheen()) {
            gradient(fillPaint, sheen, bounds, Math.round((dark ? 24 : 22) * alpha));
            canvas.drawRoundRect(bounds, radius, radius, fillPaint);
        }
        glassEdge(bounds, accent, dark, alpha);
        drawEdge(canvas, bounds, radius, .55f);
    }

    private static void drawEdge(Canvas canvas, RectF bounds, float radius, float widthDp) {
        float width = Math.max(1f, dpf2(widthDp));
        float inset = width * .5f;
        float r = Math.max(0f, radius - inset);
        strokePaint.setStrokeWidth(width);
        canvas.drawRoundRect(bounds.left + inset, bounds.top + inset,
                bounds.right - inset, bounds.bottom - inset, r, r, strokePaint);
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
    private static int blendToContrast(int color, int target, int against, double ratio, float maxBlend) {
        float low = 0f, high = maxBlend;
        for (int i = 0; i < 8; i++) {
            float mid = (low + high) * 0.5f;
            int candidate = ColorUtils.blendARGB(color, target, mid);
            if (ColorUtils.calculateContrast(candidate, against) >= ratio) high = mid;
            else low = mid;
        }
        return ColorUtils.blendARGB(color, target, high);
    }

    public static int badgeFill(int accent) {
        int base = ColorUtils.setAlphaComponent(accent, 255);
        double whiteRatio = ColorUtils.calculateContrast(Color.WHITE, base);
        if (whiteRatio >= 4.5 || whiteRatio < 2.65) {
            return base;
        }
        return blendToContrast(base, Color.BLACK, Color.WHITE, 4.5, 0.45f);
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
        return blendToContrast(solid, target, base, ratio, 1f);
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

    public static int shiftHue(int color, float hueDeltaDeg) {
        ColorUtils.colorToHSL(color, tempHsl);
        tempHsl[0] = (tempHsl[0] + hueDeltaDeg + 360f) % 360f;
        tempHsl[1] = Math.max(0.45f, Math.min(0.95f, tempHsl[1] + 0.08f));
        tempHsl[2] = Math.max(0.48f, Math.min(0.80f, tempHsl[2] + 0.06f));
        return ColorUtils.setAlphaComponent(ColorUtils.HSLToColor(tempHsl), Color.alpha(color));
    }

    private static int buttonSurface(int style, int accent, boolean dark) {
        int base = Theme.getColor(Theme.key_windowBackgroundWhite);
        float tint = style == CustomUiConfig.BTN_STYLE_GLASS ? (dark ? .32f : .20f) : (dark ? .14f : .08f);
        return ColorUtils.blendARGB(base, accent, tint);
    }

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
        int accent = ColorUtils.setAlphaComponent(CustomUiConfig.getEffectiveAccent(accentColor), 255);
        int alpha = surfaceAlpha(alphaPct);
        boolean outlined = btnStyle == CustomUiConfig.BTN_STYLE_OUTLINED_GLASS;
        boolean glass = btnStyle == CustomUiConfig.BTN_STYLE_GLASS;

        if (btnStyle == CustomUiConfig.BTN_STYLE_GLOWING) {
            tempRect.set(bounds);
            tempRect.inset(-dpf2(4f), -dpf2(4f));
            buildShapePath(tempPath, tempRect, shapeType, cornerRadiusDp + 4f);
            shadowPaint.setColor(ColorUtils.setAlphaComponent(accent, isDark ? 24 : 16));
            canvas.drawPath(tempPath, shadowPaint);
            tempRect.set(bounds);
            tempRect.inset(-dpf2(1.8f), -dpf2(1.8f));
            buildShapePath(tempPath, tempRect, shapeType, cornerRadiusDp + 1.8f);
            shadowPaint.setColor(ColorUtils.setAlphaComponent(accent, isDark ? 44 : 30));
            canvas.drawPath(tempPath, shadowPaint);
        }

        buildShapePath(tempPath, bounds, shapeType, cornerRadiusDp);
        if (btnStyle == CustomUiConfig.BTN_STYLE_GRADIENT) {
            if (buttonGradient == null || buttonAccent != accent) {
                buttonAccent = accent;
                buttonGradient = new LinearGradient(0, 0, 1, 1,
                        ColorUtils.blendARGB(accent, Color.WHITE, .13f),
                        ColorUtils.blendARGB(accent, Color.BLACK, .15f), Shader.TileMode.CLAMP);
            }
            gradient(fillPaint, buttonGradient, bounds, alpha);
        } else {
            int base = glass || outlined ? buttonSurface(btnStyle, accent, isDark) : accent;
            solid(fillPaint, ColorUtils.setAlphaComponent(base, alpha));
        }
        canvas.drawPath(tempPath, fillPaint);

        if (CustomUiConfig.isEffectiveGlassSheen() && alpha > 0) {
            gradient(fillPaint, sheen, bounds, Math.round((isDark ? 30 : 34) * (alpha / 255f)));
            canvas.drawPath(tempPath, fillPaint);
        }
        if (pressed) {
            solid(fillPaint, isDark ? 0x20FFFFFF : 0x18000000);
            canvas.drawPath(tempPath, fillPaint);
        }

        float border = outlined ? Math.max(1f, borderWidthDp) : borderWidthDp;
        if (border > 0f) {
            float width = Math.max(1f, dpf2(border));
            tempRect.set(bounds);
            tempRect.inset(width * .5f, width * .5f);
            if (tempRect.isEmpty()) return;
            buildShapePath(tempPath, tempRect, shapeType, Math.max(0f, cornerRadiusDp - border * .5f));
            strokePaint.setStrokeWidth(width);
            if (outlined) {
                solid(strokePaint, ColorUtils.setAlphaComponent(accent, isDark ? 184 : 164));
            } else {
                glassEdge(tempRect, accent, isDark, 1f);
            }
            canvas.drawPath(tempPath, strokePaint);
        }
    }

    public static int resolveActionButtonIconColor(int btnStyle, int defaultIconColor, int accentColor, boolean isDark) {
        int accent = ColorUtils.setAlphaComponent(CustomUiConfig.getEffectiveAccent(accentColor), 255);
        boolean glass = btnStyle == CustomUiConfig.BTN_STYLE_OUTLINED_GLASS || btnStyle == CustomUiConfig.BTN_STYLE_GLASS;
        int surface = ColorUtils.setAlphaComponent(glass ? buttonSurface(btnStyle, accent, isDark) : accent, 255);
        int tint = glass ? accent : defaultIconColor;
        // The send button asks on every frame. Its price label uses the same ink as the icon.
        if (surface != iconSurface || tint != iconTint) {
            iconSurface = surface;
            iconTint = tint;
            iconInk = readableText(tint, surface);
        }
        return iconInk;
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

        if (iconBtnStyle == CustomUiConfig.ICON_BTN_SOFT_TINT) {
            int alpha = pressed ? (isDark ? 72 : 52) : (isDark ? 46 : 30);
            solid(fillPaint, ColorUtils.setAlphaComponent(effAccent, alpha));
            canvas.drawRoundRect(tempRect, rad, rad, fillPaint);
            return;
        }
        boolean outlined = iconBtnStyle == CustomUiConfig.ICON_BTN_OUTLINED_PILL;
        int alpha = outlined ? (isDark ? 80 : 120) : (isDark ? 105 : 155);
        solid(fillPaint, ColorUtils.setAlphaComponent(surface, Math.min(255, alpha + (pressed ? 42 : 0))));
        canvas.drawRoundRect(tempRect, rad, rad, fillPaint);
        if (outlined) {
            solid(strokePaint, ColorUtils.setAlphaComponent(effAccent, isDark ? 148 : 128));
            drawEdge(canvas, tempRect, rad, .9f);
        } else {
            drawGlassFinish(canvas, tempRect, rad, effAccent, isDark, 1f);
        }
    }

    public static void drawAvatarRing(Canvas canvas, RectF avatar, float radius, boolean unread,
                                      int accent, boolean dark, float scale) {
        if (avatar.isEmpty() || (!unread && CustomUiConfig.isRingUnreadOnly())) return;
        int color = unread ? accent : (dark ? Color.WHITE : Color.BLACK);
        int alpha = unread ? (dark ? 175 : 150) : (dark ? 34 : 24);
        solid(strokePaint, ColorUtils.setAlphaComponent(color, alpha));
        float width = dpf2(CustomUiConfig.getRingWidthDp()) * scale;
        strokePaint.setStrokeWidth(width);
        // Keep the gap between the picture and the inner edge constant as the stroke grows.
        float pad = dpf2(.9f) * scale + width * .5f;
        float corner = Math.min(avatar.width() * .5f, radius) + pad;
        canvas.drawRoundRect(avatar.left - pad, avatar.top - pad, avatar.right + pad, avatar.bottom + pad,
                corner, corner, strokePaint);
    }

    /** Shadows belong to chat rows, independent of panels sharing the same finish. */
    public static void drawChatRowSurface(
            @NonNull Canvas canvas,
            @NonNull RectF rect,
            float radiusPx,
            int fillColor,
            int opacityPct,
            boolean pinnedHighlight,
            int accentColor,
            boolean isDark,
            int rowStyle
    ) {
        if (rect.isEmpty()) return;
        if (CustomUiConfig.isChatRowShadow()) {
            float offset = dpf2(0.9f);
            shadowPaint.setColor(isDark ? 0x16000000 : 0x0B000000);
            canvas.drawRoundRect(rect.left, rect.top + offset, rect.right, rect.bottom + offset,
                    radiusPx, radiusPx, shadowPaint);
        }
        drawGlassCardSurface(canvas, rect, radiusPx, fillColor, opacityPct,
                false, pinnedHighlight, accentColor, isDark, rowStyle);
    }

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

    /** Draw one fill at the requested opacity. Only glass and outlined surfaces have an edge. */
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
        int accent = CustomUiConfig.getEffectiveAccent(accentColor);
        boolean contour = outlined || rowStyle == CustomUiConfig.ROW_STYLE_OUTLINED_CARDS;
        boolean tonal = CustomUiConfig.isCustomMode() && CustomUiConfig.isTonalCards();
        boolean soft = !contour && (rowStyle == CustomUiConfig.ROW_STYLE_SOFT_CARDS || (rowStyle < 0 && tonal));

        // A full-width tint also works in RTL and stays visible when the avatar touches the card edge.
        int surface = fillColor;
        if (soft && tonal) {
            surface = AuraPalette.surface(fillColor, accent, isDark, pinnedHighlight);
        } else if (pinnedHighlight) {
            surface = ColorUtils.blendARGB(fillColor, accent, isDark ? .17f : .11f);
        } else if (soft) {
            surface = ColorUtils.blendARGB(fillColor, accent, isDark ? .055f : .035f);
        }
        solid(fillPaint, ColorUtils.setAlphaComponent(surface, surfaceAlpha(opacityPct)));
        canvas.drawRoundRect(rect, radiusPx, radiusPx, fillPaint);
        if (soft) return;

        if (contour) {
            int edge = pinnedHighlight ? ColorUtils.setAlphaComponent(accent, isDark ? 140 : 112)
                    : (isDark ? 0x3CFFFFFF : 0x30000000);
            solid(strokePaint, edge);
            drawEdge(canvas, rect, radiusPx, .85f);
        } else {
            drawGlassFinish(canvas, rect, radiusPx, accent, isDark, 1f);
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
        int accent = CustomUiConfig.getEffectiveAccent(accentColor);
        alpha = Math.min(1f, alpha);
        if (styleMode == 3) {
            solid(fillPaint, ColorUtils.setAlphaComponent(accent, Math.round((isDark ? 34 : 24) * alpha)));
            canvas.drawRoundRect(rect, radiusPx, radiusPx, fillPaint);
            return;
        }

        if (styleMode == 2) {
            solid(strokePaint, ColorUtils.setAlphaComponent(accent, Math.round((isDark ? 138 : 110) * alpha)));
            drawEdge(canvas, rect, radiusPx, .85f);
        } else {
            drawGlassFinish(canvas, rect, radiusPx, accent, isDark, alpha);
        }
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
