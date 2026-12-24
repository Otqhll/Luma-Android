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
    private static final Matrix MATRIX = new Matrix();
    private static final float[] HSV = new float[3];
    private static final GradientCache IN = new GradientCache(), OUT = new GradientCache();

    static {
        STROKE.setStyle(Paint.Style.STROKE);
        STROKE.setStrokeJoin(Paint.Join.ROUND);
    }

    private ConversationBubbleRim() {}

    public static void draw(Canvas canvas, RectF bounds, Path silhouette, float radius,
                            int strength, boolean out, int accent, boolean dark, float alpha) {
        if (canvas == null || bounds == null || !(bounds.width() > 0f && bounds.height() > 0f) || !(alpha > 0f)) {
            return;
        }
        alpha = Math.min(1f, alpha);
        float safeRadius = radius > 0f ? radius : 0f;
        int color = CustomUiConfig.getEffectiveAccent(accent);
        STROKE.setShader(null);
        if (CustomUiConfig.isBubbleShadowGlow()) {
            int shadow = out ? ColorUtils.setAlphaComponent(color, dark ? 44 : 24)
                    : dark ? 0x30000000 : 0x20000000;
            STROKE.setColor(shadow);
            STROKE.setAlpha(Math.round(Color.alpha(shadow) * alpha));
            STROKE.setStrokeWidth(AndroidUtilities.dpf2(2.2f));
            int save = canvas.save();
            canvas.translate(0, AndroidUtilities.dpf2(.85f));
            shape(canvas, bounds, silhouette, safeRadius);
            canvas.restoreToCount(save);
        }
        if (!CustomUiConfig.isBubbleGlassRim()) return;
        strength = Math.min(5, Math.max(1, strength));
        STROKE.setStrokeWidth(AndroidUtilities.dpf2(.42f + .10f * strength));
        if (CustomUiConfig.isEffectiveGlassPrismRim()) {
            int first = ColorUtils.setAlphaComponent(Color.WHITE, 32 + 10 * strength);
            int last = ColorUtils.setAlphaComponent(color, 24 + 8 * strength);
            // Cache the shader; the same chat contains many differently-sized bubbles.
            GradientCache cache = out ? OUT : IN;
            if (cache.shader == null || cache.first != first || cache.last != last) {
                cache.first = first;
                cache.last = last;
                Color.colorToHSV(color, HSV);
                HSV[0] = (HSV[0] + 42f) % 360f;
                int refracted = Color.HSVToColor(Color.alpha(last), HSV);
                cache.shader = new LinearGradient(0f, 0f, 1f, 1f,
                        new int[] {first, last, refracted}, new float[] {0f, .55f, 1f},
                        Shader.TileMode.CLAMP);
            }
            MATRIX.setScale(bounds.width(), bounds.height());
            MATRIX.postTranslate(bounds.left, bounds.top);
            cache.shader.setLocalMatrix(MATRIX);
            STROKE.setColor(Color.WHITE);
            STROKE.setAlpha(Math.round(255 * alpha));
            STROKE.setShader(cache.shader);
        } else {
            int ink = dark ? Color.WHITE : 0xff293443;
            if (out) ink = ColorUtils.blendARGB(ink, color, .26f);
            STROKE.setColor(ink);
            STROKE.setAlpha(Math.round((16 + 8 * strength) * alpha));
        }
        shape(canvas, bounds, silhouette, safeRadius);
        STROKE.setShader(null);
    }

    private static void shape(Canvas canvas, RectF bounds, Path silhouette, float radius) {
        if (silhouette == null) canvas.drawRoundRect(bounds, radius, radius, STROKE); // Studio sample
        else canvas.drawPath(silhouette, STROKE);
    }

    private static final class GradientCache {
        int first, last;
        LinearGradient shader;
    }
}
