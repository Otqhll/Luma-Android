package org.telegram.ui.Components;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RadialGradient;
import android.graphics.Shader;
import android.os.SystemClock;
import android.view.View;

import androidx.core.graphics.ColorUtils;

import org.telegram.messenger.AndroidUtilities;

/** Lightweight, zero-allocation 3-layer ambient snowfall rendered behind UI text when winter mode is enabled. */
public final class LumaAmbientSnow {
    private static final int FLAKE_COUNT = 34;
    private static final long FRAME_INTERVAL_MS = 33L;

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private RadialGradient bokehWarmSoft;
    private RadialGradient bokehWarmCore;
    private RadialGradient bokehIcySoft;
    private RadialGradient bokehIcyCore;

    private final float[] baseX = new float[FLAKE_COUNT];
    private final float[] baseY = new float[FLAKE_COUNT];
    private final float[] depth = new float[FLAKE_COUNT];
    private final float[] swayAmp = new float[FLAKE_COUNT];
    private final float[] swaySpeed = new float[FLAKE_COUNT];
    private final float[] phase = new float[FLAKE_COUNT];
    private final float[] fallSpeed = new float[FLAKE_COUNT];
    private final float[] coreVariance = new float[FLAKE_COUNT];
    private long startTimeMs = -1L;

    public LumaAmbientSnow() {
        paint.setStrokeCap(Paint.Cap.ROUND);
        for (int i = 0; i < FLAKE_COUNT; i++) {
            float d = ((i * 19 + 7) % 37) / 36f;
            depth[i] = d;
            baseX[i] = ((i * 733 + 211) % 1009) / 1009f;
            baseY[i] = ((i * 467 + 97) % 1021) / 1021f;
            swayAmp[i] = 0.011f + 0.028f * d;
            swaySpeed[i] = 0.36f + 0.54f * ((i * 13) % 7) / 6f;
            phase[i] = i * 2.39996f;
            fallSpeed[i] = 0.014f + 0.042f * (0.35f + 0.65f * d);
            coreVariance[i] = ((i * 29 + 11) % 17) / 16f;
        }
    }

    private RadialGradient bokehShader(boolean icy, boolean crispCore) {
        if (icy) {
            if (crispCore) {
                if (bokehIcyCore == null) {
                    bokehIcyCore = new RadialGradient(0f, 0f, 1f,
                            new int[]{0xd4f4fdff, 0x7ea8ebff, 0x2c8cdbff, 0x008cdbff},
                            new float[]{0f, 0.28f, 0.68f, 1f}, Shader.TileMode.CLAMP);
                }
                return bokehIcyCore;
            }
            if (bokehIcySoft == null) {
                bokehIcySoft = new RadialGradient(0f, 0f, 1f,
                        new int[]{0x90e8f8ff, 0x64a0e4ff, 0x268cdbff, 0x008cdbff},
                        new float[]{0f, 0.48f, 0.80f, 1f}, Shader.TileMode.CLAMP);
            }
            return bokehIcySoft;
        }
        if (crispCore) {
            if (bokehWarmCore == null) {
                bokehWarmCore = new RadialGradient(0f, 0f, 1f,
                        new int[]{0xd0fffef8, 0x78eef6ff, 0x28dceaff, 0x00dceaff},
                        new float[]{0f, 0.28f, 0.68f, 1f}, Shader.TileMode.CLAMP);
            }
            return bokehWarmCore;
        }
        if (bokehWarmSoft == null) {
            bokehWarmSoft = new RadialGradient(0f, 0f, 1f,
                    new int[]{0x8cfffcf4, 0x5eeaf3ff, 0x22dceaff, 0x00dceaff},
                    new float[]{0f, 0.50f, 0.82f, 1f}, Shader.TileMode.CLAMP);
        }
        return bokehWarmSoft;
    }

    public void resetClock() {
        startTimeMs = -1L;
    }

    public void draw(Canvas canvas, View host, int width, int height, boolean active) {
        if (canvas == null || !active || !LumaWinterLights.isEnabled() || host == null || width <= 0 || height <= 0
                || !host.isAttachedToWindow() || !host.isShown() || host.getWindowVisibility() != View.VISIBLE) {
            return;
        }
        boolean animated = LiveWallpaperRenderer.areMotionAnimationsEnabled();
        long now = SystemClock.uptimeMillis();
        if (startTimeMs < 0L || now < startTimeMs) startTimeMs = now;
        float t = animated ? (now - startTimeMs) * 0.001f : 0f;

        boolean icy = LumaWinterLights.isIcy();
        int haloColor = icy ? 0xff9be6ff : 0xffeef6ff;
        int coreColor = icy ? 0xfff0fbff : 0xfffffcf5;
        float pad = AndroidUtilities.dpf2(12f);
        float spanH = height + pad * 2f;
        float windBase = animated ? t * 0.0055f : 0f;
        RadialGradient bokehSoft = bokehShader(icy, false);
        RadialGradient bokehCore = bokehShader(icy, true);

        for (int i = 0; i < FLAKE_COUNT; i++) {
            float d = depth[i];
            float d2 = d * d;
            float progressY = (baseY[i] + t * fallSpeed[i]) % 1f;
            float y = progressY * spanH - pad;
            // Bounded organic wind gusts lag across depth so near flakes ride gusts while distant snow stays serene.
            float gustResponse = 0.14f + 0.86f * d2;
            float gust = animated
                    ? (0.022f * (float) Math.sin(t * 0.29f - d * 0.85f)
                            + 0.011f * (float) Math.sin(t * 0.67f + 1.4f - d * 0.45f)) * gustResponse
                    : 0f;
            float sway = (float) Math.sin(t * swaySpeed[i] + phase[i]) * swayAmp[i]
                    + (float) Math.sin(t * swaySpeed[i] * 2.13f + phase[i] * 1.4f) * (swayAmp[i] * 0.28f);
            float nx = (baseX[i] + windBase * (0.20f + 0.80f * d2) + gust + sway) % 1f;
            if (nx < 0f) nx += 1f;
            float x = nx * width;

            // Soft top/bottom wrap fade so flakes enter and exit seamlessly.
            float edgeFade = Math.min(1f, Math.min(progressY / 0.08f, (1f - progressY) / 0.08f));
            float twinkle = animated
                    ? 0.72f + 0.28f * (float) Math.sin(t * (1.05f + d * 1.25f) + phase[i] * 1.7f)
                    : 0.86f;
            float vis = edgeFade * twinkle;

            if (d >= 0.78f) {
                // Foreground soft out-of-focus bokeh orb with per-flake core crispness variance.
                float cVar = coreVariance[i];
                float bokehR = AndroidUtilities.dpf2(2.6f + (d - 0.78f) * 8.4f + (cVar - 0.5f) * 1.1f);
                paint.setShader((i & 1) == 0 ? bokehCore : bokehSoft);
                paint.setAlpha(Math.max(0, Math.min(255, Math.round((80f + 26f * cVar) * vis))));
                int save = canvas.save();
                canvas.translate(x, y);
                canvas.scale(bokehR, bokehR);
                canvas.drawCircle(0f, 0f, 1f, paint);
                canvas.restoreToCount(save);
                paint.setShader(null);
                paint.setAlpha(255);
                if (cVar > 0.35f) {
                    float coreR = Math.max(0.55f, bokehR * (0.16f + 0.14f * cVar));
                    int coreAlpha = Math.max(0, Math.min(255, Math.round((34f + 48f * cVar) * vis)));
                    paint.setColor(ColorUtils.setAlphaComponent(coreColor, coreAlpha));
                    canvas.drawCircle(x - bokehR * 0.10f, y - bokehR * 0.10f, coreR, paint);
                }
            } else if (d >= 0.35f) {
                // Midground crisp snow crystal with soft halo and subtle glint on bright peaks.
                float r = AndroidUtilities.dpf2(0.95f + (d - 0.35f) * 1.85f) * (0.90f + 0.20f * coreVariance[i]);
                int haloAlpha = Math.max(0, Math.min(255, Math.round((26 + 28 * d) * vis)));
                int coreAlpha = Math.max(0, Math.min(255, Math.round((108 + 92 * d) * vis)));
                paint.setColor(ColorUtils.setAlphaComponent(haloColor, haloAlpha));
                canvas.drawCircle(x, y, r * 2.15f, paint);
                paint.setColor(ColorUtils.setAlphaComponent(coreColor, coreAlpha));
                canvas.drawCircle(x, y, r, paint);
                if (i % 4 == 0 && twinkle > 0.78f) {
                    float glint = Math.min(1f, (twinkle - 0.78f) / 0.22f);
                    float smoothGlint = glint * glint * (3f - 2f * glint);
                    float arm = r * (1.55f + 0.90f * smoothGlint);
                    float spinDir = (i & 4) == 0 ? 1f : -1f;
                    float angle = phase[i] * 0.5f
                            + (animated ? t * (0.34f + 0.58f * d) * spinDir + gust * (6.5f + 4.5f * d) : 0f);
                    float ca = (float) Math.cos(angle);
                    float sa = (float) Math.sin(angle);
                    float ax = ca * arm;
                    float ay = sa * arm;
                    paint.setStyle(Paint.Style.STROKE);
                    paint.setStrokeWidth(Math.max(0.6f, r * 0.30f));
                    paint.setColor(ColorUtils.setAlphaComponent(coreColor, Math.round(coreAlpha * 0.72f * smoothGlint)));
                    canvas.drawLine(x - ax, y - ay, x + ax, y + ay, paint);
                    canvas.drawLine(x + ay, y - ax, x - ay, y + ax, paint);
                    if (smoothGlint > 0.38f) {
                        float diag = arm * 0.44f;
                        float dx = (ca - sa) * 0.7071f * diag;
                        float dy = (sa + ca) * 0.7071f * diag;
                        paint.setStrokeWidth(Math.max(0.5f, r * 0.18f));
                        paint.setColor(ColorUtils.setAlphaComponent(haloColor, Math.round(coreAlpha * 0.45f * smoothGlint)));
                        canvas.drawLine(x - dx, y - dy, x + dx, y + dy, paint);
                        canvas.drawLine(x + dy, y - dx, x - dy, y + dx, paint);
                    }
                    paint.setStyle(Paint.Style.FILL);
                }
            } else {
                // Distant fine snow dust pinpoints.
                float r = AndroidUtilities.dpf2(0.55f + d * 1.0f);
                int dustAlpha = Math.max(0, Math.min(255, Math.round((56 + 62 * d) * vis)));
                paint.setColor(ColorUtils.setAlphaComponent(haloColor, Math.round(dustAlpha * 0.38f)));
                canvas.drawCircle(x, y, r * 1.6f, paint);
                paint.setColor(ColorUtils.setAlphaComponent(coreColor, dustAlpha));
                canvas.drawCircle(x, y, r, paint);
            }
        }

        if (animated) {
            host.postInvalidateDelayed(FRAME_INTERVAL_MS);
        }
    }
}
