package org.telegram.lumastyle;

import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Shader;

import androidx.core.graphics.ColorUtils;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.forkgram.CustomUiConfig;

/** Decoration only; the native drawable still owns the tail, fill, gradients and connected corners. */
public final class ConversationBubbleRim {
    // All drawing here (including Studio previews) is on the UI thread.
    private static final Paint STROKE = new Paint(Paint.ANTI_ALIAS_FLAG);
    private static final RectF INSET_RECT = new RectF();
    private static final Matrix MATRIX = new Matrix();
    private static final float[] HSV = new float[3];
    private static final int[] COLORS_4 = new int[4];
    private static final int[] COLORS_3 = new int[3];
    private static final float[] STOPS_RIM = {0f, 0.28f, 0.64f, 1f};
    private static final float[] STOPS_PRISM = {0f, 0.24f, 0.58f, 1f};
    private static final float[] STOPS_GLINT = {0f, 0.34f, 0.72f};
    private static final float[] STOPS_CAUSTIC = {0f, 0.36f, 0.78f};
    private static final GradientCache GLASS_IN = new GradientCache(), GLASS_OUT = new GradientCache();
    private static final GradientCache PRISM_IN = new GradientCache(), PRISM_OUT = new GradientCache();
    private static final GradientCache GLINT_IN = new GradientCache(), GLINT_OUT = new GradientCache();
    private static final GradientCache CAUSTIC_IN = new GradientCache(), CAUSTIC_OUT = new GradientCache();

    static {
        STROKE.setStyle(Paint.Style.STROKE);
        STROKE.setStrokeJoin(Paint.Join.ROUND);
        STROKE.setStrokeCap(Paint.Cap.ROUND);
    }

    private ConversationBubbleRim() {}

    public static void draw(Canvas canvas, RectF bounds, Path silhouette, float radius,
                            int strength, boolean out, int accent, boolean dark, float alpha) {
        if (canvas == null || bounds == null || !(alpha > 0f)) {
            return;
        }
        float w = bounds.width();
        float h = bounds.height();
        if (!(w > 0f && h > 0f) || Float.isInfinite(w) || Float.isInfinite(h)) {
            return;
        }
        alpha = Math.min(1f, alpha);
        float safeRadius = radius > 0f ? radius : 0f;
        int color = CustomUiConfig.getEffectiveAccent(accent) | 0xff000000;
        STROKE.setShader(null);
        if (CustomUiConfig.isBubbleShadowGlow()) {
            drawElevation(canvas, bounds, silhouette, safeRadius, out, color, dark, alpha);
        }
        if (!CustomUiConfig.isBubbleGlassRim()) {
            STROKE.setAlpha(255);
            return;
        }
        strength = Math.min(5, Math.max(1, strength));
        float t = (strength - 1) * 0.25f;
        float eased = t * t * (3f - 2f * t);
        float strokeW = AndroidUtilities.dpf2(out ? 0.46f + 0.105f * strength : 0.38f + 0.085f * strength);

        // Cache shaders per side; the same chat renders many differently-sized bubbles.
        boolean prism = CustomUiConfig.isEffectiveGlassPrismRim();
        GradientCache cache;
        if (prism) {
            cache = out ? PRISM_OUT : PRISM_IN;
            int lead = out
                    ? ColorUtils.blendARGB(Color.WHITE, color, dark ? 0.14f : 0.18f)
                    : ColorUtils.blendARGB(Color.WHITE, 0xffd8f0ff, dark ? 0.22f : 0.10f);
            int c0 = ColorUtils.setAlphaComponent(lead,
                    clampByte((dark ? 44 : 38) + Math.round((dark ? 66f : 44f) * eased) + (dark ? 4 : 3) * strength));
            float prismScale = out ? 1.08f : 0.88f;
            int c1 = ColorUtils.setAlphaComponent(shiftedPrism(color, out ? -24f : -32f, dark, true),
                    clampByte(Math.round(((dark ? 20f : 18f) + (dark ? 52f : 40f) * eased) * prismScale)));
            int c2 = ColorUtils.setAlphaComponent(color,
                    clampByte(Math.round((dark ? 8f : 10f) + (dark ? 18f : 16f) * eased)));
            int c3 = ColorUtils.setAlphaComponent(shiftedPrism(color, out ? 44f : 56f, dark, false),
                    clampByte(Math.round(((dark ? 26f : 22f) + (dark ? 56f : 42f) * eased) * prismScale)));
            updateRimCache(cache, c0, c1, c2, c3, 0.92f, 1f, STOPS_PRISM);
        } else {
            cache = out ? GLASS_OUT : GLASS_IN;
            int c0, c1, c2, c3;
            if (out) {
                int topInk = ColorUtils.blendARGB(Color.WHITE, color, dark ? 0.16f : 0.22f);
                int midInk = ColorUtils.blendARGB(dark ? Color.WHITE : 0xff293443, color, dark ? 0.28f : 0.36f);
                int botInk = ColorUtils.blendARGB(color, dark ? Color.WHITE : 0xff1e2938, dark ? 0.18f : 0.15f);
                c0 = ColorUtils.setAlphaComponent(topInk, clampByte((dark ? 34 : 46) + 13 * strength));
                c1 = ColorUtils.setAlphaComponent(midInk, clampByte((dark ? 14 : 18) + (dark ? 6 : 5) * strength));
                c2 = ColorUtils.setAlphaComponent(color, clampByte((dark ? 6 : 8) + 3 * strength));
                int botAlpha = dark ? 18 + 6 * strength : Math.min(44, 20 + 6 * strength);
                c3 = ColorUtils.setAlphaComponent(botInk, clampByte(botAlpha));
            } else {
                int topAlpha = dark ? 36 + 13 * strength : Math.min(44, 18 + 6 * strength);
                int botAlpha = dark ? 14 + 5 * strength : Math.min(38, 15 + 5 * strength);
                c0 = ColorUtils.setAlphaComponent(dark ? Color.WHITE : 0xff3b4b5f, clampByte(topAlpha));
                c1 = ColorUtils.setAlphaComponent(dark ? 0xffeef5ff : 0xff324154,
                        clampByte((dark ? 12 : 10) + (dark ? 5 : 3) * strength));
                c2 = ColorUtils.setAlphaComponent(dark ? 0xffd6e4f5 : 0xff293443,
                        clampByte((dark ? 5 : 6) + 2 * strength));
                c3 = ColorUtils.setAlphaComponent(dark ? 0xffc4d8f2 : 0xff1e2938, clampByte(botAlpha));
            }
            updateRimCache(cache, c0, c1, c2, c3, 0.85f, 1f, STOPS_RIM);
        }

        MATRIX.setScale(w, h);
        MATRIX.postTranslate(bounds.left, bounds.top);
        cache.shader.setLocalMatrix(MATRIX);
        STROKE.setStrokeWidth(strokeW);
        STROKE.setColor(Color.WHITE);
        STROKE.setAlpha(Math.round(255 * alpha));
        STROKE.setShader(cache.shader);
        drawInsetShape(canvas, bounds, silhouette, safeRadius, strokeW);

        // Crisp directional catchlight along the top/leading edge at strength >= 2.
        if (strength >= 2) {
            GradientCache glint = out ? GLINT_OUT : GLINT_IN;
            int peakAlpha = out
                    ? clampByte((dark ? 26 : 34) + Math.round((dark ? 12f : 16f) * eased) + (dark ? 4 : 5) * strength)
                    : clampByte((dark ? 22 : 18) + Math.round(10f * eased) + (dark ? 3 : 0) * strength);
            int peakColor = ColorUtils.setAlphaComponent(Color.WHITE, peakAlpha);
            int tailColor = ColorUtils.setAlphaComponent(Color.WHITE, peakAlpha / 3);
            updateGlintCache(glint, peakColor, tailColor);
            glint.shader.setLocalMatrix(MATRIX);
            float highBoost = strength >= 4 ? (strength - 3) : 0f;
            float glintW = AndroidUtilities.dpf2(out ? 0.58f + 0.08f * highBoost : 0.48f + 0.06f * highBoost);
            STROKE.setStrokeWidth(glintW);
            STROKE.setColor(Color.WHITE);
            STROKE.setAlpha(Math.round(255 * alpha));
            STROKE.setShader(glint.shader);
            drawInsetShape(canvas, bounds, silhouette, safeRadius, glintW);
        }

        // Opposite-corner caustic bounce only at high strength (strength >= 4).
        if (strength >= 4) {
            float causticScale = strength == 5 ? 1f : 0.64f;
            int causticTint;
            if (prism) {
                int shifted = shiftedPrism(color, out ? 38f : 48f, dark, false);
                causticTint = ColorUtils.blendARGB(shifted, Color.WHITE, dark ? 0.56f : 0.40f);
            } else if (dark) {
                causticTint = out ? ColorUtils.blendARGB(Color.WHITE, color, 0.16f) : 0xffeef6ff;
            } else {
                causticTint = out ? ColorUtils.blendARGB(Color.WHITE, color, 0.24f) : 0xff465970;
            }
            int causticPeakAlpha = clampByte(Math.round((out ? (dark ? 62f : 52f) : (dark ? 44f : 32f)) * causticScale));
            int causticPeak = ColorUtils.setAlphaComponent(causticTint, causticPeakAlpha);
            int causticTail = ColorUtils.setAlphaComponent(causticTint, Math.round(causticPeakAlpha * 0.34f));
            GradientCache caustic = out ? CAUSTIC_OUT : CAUSTIC_IN;
            updateCausticCache(caustic, causticPeak, causticTail);
            caustic.shader.setLocalMatrix(MATRIX);
            float causticW = AndroidUtilities.dpf2(out ? 0.62f : 0.50f);
            STROKE.setStrokeWidth(causticW);
            STROKE.setColor(Color.WHITE);
            STROKE.setAlpha(Math.round(255 * alpha));
            STROKE.setShader(caustic.shader);
            drawInsetShape(canvas, bounds, silhouette, safeRadius, causticW);
        }

        STROKE.setShader(null);
        STROKE.setAlpha(255);
    }

    private static void drawElevation(Canvas canvas, RectF bounds, Path silhouette, float radius,
                                      boolean out, int color, boolean dark, float alpha) {
        int outerColor, innerColor;
        float outerW, innerW, outerDy, innerDy;
        if (out) {
            int tinted = ColorUtils.blendARGB(color, Color.BLACK, dark ? 0.18f : 0.28f);
            outerColor = ColorUtils.setAlphaComponent(tinted, dark ? 22 : 13);
            innerColor = ColorUtils.setAlphaComponent(color, dark ? 36 : 20);
            outerW = AndroidUtilities.dpf2(dark ? 3.4f : 3.0f);
            innerW = AndroidUtilities.dpf2(1.55f);
            outerDy = AndroidUtilities.dpf2(1.25f);
            innerDy = AndroidUtilities.dpf2(0.55f);
        } else {
            outerColor = dark ? 0x20000000 : 0x13000000;
            innerColor = dark ? 0x2b000000 : 0x18000000;
            outerW = AndroidUtilities.dpf2(dark ? 2.8f : 2.5f);
            innerW = AndroidUtilities.dpf2(1.25f);
            outerDy = AndroidUtilities.dpf2(1.05f);
            innerDy = AndroidUtilities.dpf2(0.45f);
        }

        int save = canvas.save();
        canvas.translate(0f, outerDy);
        STROKE.setColor(outerColor);
        STROKE.setAlpha(Math.round(Color.alpha(outerColor) * alpha));
        STROKE.setStrokeWidth(outerW);
        shape(canvas, bounds, silhouette, radius);
        canvas.restoreToCount(save);

        save = canvas.save();
        canvas.translate(0f, innerDy);
        STROKE.setColor(innerColor);
        STROKE.setAlpha(Math.round(Color.alpha(innerColor) * alpha));
        STROKE.setStrokeWidth(innerW);
        shape(canvas, bounds, silhouette, radius);
        canvas.restoreToCount(save);
    }

    private static int shiftedPrism(int color, float hueDelta, boolean dark, boolean coolLift) {
        Color.colorToHSV(color, HSV);
        HSV[0] = (HSV[0] + hueDelta + 360f) % 360f;
        HSV[1] = Math.min(coolLift ? 0.60f : 0.72f, Math.max(0.30f, HSV[1]));
        HSV[2] = dark ? Math.max(coolLift ? 0.90f : 0.86f, HSV[2])
                : Math.min(0.88f, Math.max(0.58f, HSV[2]));
        return Color.HSVToColor(HSV);
    }

    private static int clampByte(int value) {
        return Math.max(0, Math.min(255, value));
    }

    private static void updateRimCache(GradientCache cache, int c0, int c1, int c2, int c3,
                                       float endX, float endY, float[] stops) {
        if (cache.shader != null && cache.c0 == c0 && cache.c1 == c1 && cache.c2 == c2 && cache.c3 == c3) {
            return;
        }
        cache.c0 = c0;
        cache.c1 = c1;
        cache.c2 = c2;
        cache.c3 = c3;
        COLORS_4[0] = c0;
        COLORS_4[1] = c1;
        COLORS_4[2] = c2;
        COLORS_4[3] = c3;
        cache.shader = new LinearGradient(0f, 0f, endX, endY, COLORS_4, stops, Shader.TileMode.CLAMP);
    }

    private static void updateGlintCache(GradientCache cache, int peak, int tail) {
        if (cache.shader != null && cache.c0 == peak && cache.c1 == tail) {
            return;
        }
        cache.c0 = peak;
        cache.c1 = tail;
        COLORS_3[0] = peak;
        COLORS_3[1] = tail;
        COLORS_3[2] = 0x00ffffff;
        cache.shader = new LinearGradient(0f, 0f, 0.58f, 0.38f, COLORS_3, STOPS_GLINT, Shader.TileMode.CLAMP);
    }

    private static void updateCausticCache(GradientCache cache, int peak, int tail) {
        if (cache.shader != null && cache.c0 == peak && cache.c1 == tail) {
            return;
        }
        cache.c0 = peak;
        cache.c1 = tail;
        COLORS_3[0] = peak;
        COLORS_3[1] = tail;
        COLORS_3[2] = peak & 0x00ffffff;
        cache.shader = new LinearGradient(1f, 1f, 0.44f, 0.58f, COLORS_3, STOPS_CAUSTIC, Shader.TileMode.CLAMP);
    }

    private static void drawInsetShape(Canvas canvas, RectF bounds, Path silhouette, float radius, float strokeW) {
        float half = strokeW * 0.5f;
        if (silhouette == null) {
            INSET_RECT.set(bounds);
            INSET_RECT.inset(half, half);
            if (INSET_RECT.width() > 0f && INSET_RECT.height() > 0f) {
                float r = Math.max(0f, radius - half);
                canvas.drawRoundRect(INSET_RECT, r, r, STROKE);
            }
            return;
        }
        float w = bounds.width();
        float h = bounds.height();
        if (w <= strokeW * 2f || h <= strokeW * 2f) {
            canvas.drawPath(silhouette, STROKE);
            return;
        }
        float cx = bounds.centerX();
        float cy = bounds.centerY();
        int save = canvas.save();
        canvas.translate(cx, cy);
        canvas.scale((w - strokeW) / w, (h - strokeW) / h);
        canvas.translate(-cx, -cy);
        canvas.drawPath(silhouette, STROKE);
        canvas.restoreToCount(save);
    }

    private static void shape(Canvas canvas, RectF bounds, Path silhouette, float radius) {
        if (silhouette == null) canvas.drawRoundRect(bounds, radius, radius, STROKE); // Studio sample
        else canvas.drawPath(silhouette, STROKE);
    }

    private static final class GradientCache {
        int c0, c1, c2, c3;
        LinearGradient shader;
    }
}
