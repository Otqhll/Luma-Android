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
    private RadialGradient bokehWarm;
    private RadialGradient bokehIcy;

    private final float[] baseX = new float[FLAKE_COUNT];
    private final float[] baseY = new float[FLAKE_COUNT];
    private final float[] depth = new float[FLAKE_COUNT];
    private final float[] swayAmp = new float[FLAKE_COUNT];
    private final float[] swaySpeed = new float[FLAKE_COUNT];
    private final float[] phase = new float[FLAKE_COUNT];
    private final float[] fallSpeed = new float[FLAKE_COUNT];
    private long startTimeMs = -1L;

    public LumaAmbientSnow() {
        paint.setStrokeCap(Paint.Cap.ROUND);
        for (int i = 0; i < FLAKE_COUNT; i++) {
            float d = ((i * 19 + 7) % 37) / 36f;
            depth[i] = d;
            baseX[i] = ((i * 733 + 211) % 1009) / 1009f;
            baseY[i] = ((i * 467 + 97) % 1021) / 1021f;
            swayAmp[i] = 0.012f + 0.026f * d;
            swaySpeed[i] = 0.38f + 0.52f * ((i * 13) % 7) / 6f;
            phase[i] = i * 2.39996f;
            fallSpeed[i] = 0.015f + 0.038f * (0.4f + 0.6f * d);
        }
    }

    private RadialGradient bokehShader(boolean icy) {
        if (icy) {
            if (bokehIcy == null) {
                bokehIcy = new RadialGradient(0f, 0f, 1f,
                        new int[]{0xb8f0fbff, 0x70a2e8ff, 0x1e8cdbff, 0x008cdbff},
                        new float[]{0f, 0.36f, 0.72f, 1f}, Shader.TileMode.CLAMP);
            }
            return bokehIcy;
        }
        if (bokehWarm == null) {
            bokehWarm = new RadialGradient(0f, 0f, 1f,
                    new int[]{0xb0fffdf6, 0x6ceef6ff, 0x1adceaff, 0x00dceaff},
                    new float[]{0f, 0.38f, 0.74f, 1f}, Shader.TileMode.CLAMP);
        }
        return bokehWarm;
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
        float windShift = animated ? t * 0.006f : 0f;
        RadialGradient bokeh = bokehShader(icy);

        for (int i = 0; i < FLAKE_COUNT; i++) {
            float d = depth[i];
            float progressY = (baseY[i] + t * fallSpeed[i]) % 1f;
            float y = progressY * spanH - pad;
            // Compound sinusoidal horizontal sway + subtle depth-proportional breeze drift.
            float sway = (float) Math.sin(t * swaySpeed[i] + phase[i]) * swayAmp[i]
                    + (float) Math.sin(t * swaySpeed[i] * 2.13f + phase[i] * 1.4f) * (swayAmp[i] * 0.28f);
            float nx = (baseX[i] + windShift * (0.25f + 0.75f * d) + sway) % 1f;
            if (nx < 0f) nx += 1f;
            float x = nx * width;

            // Soft top/bottom wrap fade so flakes enter and exit seamlessly.
            float edgeFade = Math.min(1f, Math.min(progressY / 0.08f, (1f - progressY) / 0.08f));
            float twinkle = animated
                    ? 0.72f + 0.28f * (float) Math.sin(t * (1.05f + d * 1.25f) + phase[i] * 1.7f)
                    : 0.86f;
            float vis = edgeFade * twinkle;

            if (d >= 0.78f) {
                // Foreground soft out-of-focus bokeh orb (cached unit radial shader).
                float bokehR = AndroidUtilities.dpf2(2.6f + (d - 0.78f) * 8.2f);
                paint.setShader(bokeh);
                paint.setAlpha(Math.max(0, Math.min(255, Math.round(92f * vis))));
                canvas.save();
                canvas.translate(x, y);
                canvas.scale(bokehR, bokehR);
                canvas.drawCircle(0f, 0f, 1f, paint);
                canvas.restore();
                paint.setShader(null);
                paint.setAlpha(255);
            } else if (d >= 0.35f) {
                // Midground crisp snow crystal with soft halo and subtle glint on bright peaks.
                float r = AndroidUtilities.dpf2(0.95f + (d - 0.35f) * 1.85f);
                int haloAlpha = Math.max(0, Math.min(255, Math.round((26 + 28 * d) * vis)));
                int coreAlpha = Math.max(0, Math.min(255, Math.round((108 + 92 * d) * vis)));
                paint.setColor(ColorUtils.setAlphaComponent(haloColor, haloAlpha));
                canvas.drawCircle(x, y, r * 2.15f, paint);
                paint.setColor(ColorUtils.setAlphaComponent(coreColor, coreAlpha));
                canvas.drawCircle(x, y, r, paint);
                if (i % 4 == 0 && twinkle > 0.82f) {
                    float glint = Math.min(1f, (twinkle - 0.82f) / 0.18f);
                    float arm = r * (1.5f + 0.75f * glint);
                    paint.setStrokeWidth(Math.max(0.6f, r * 0.32f));
                    paint.setColor(ColorUtils.setAlphaComponent(coreColor, Math.round(coreAlpha * 0.62f * glint)));
                    canvas.drawLine(x - arm, y, x + arm, y, paint);
                    canvas.drawLine(x, y - arm, x, y + arm, paint);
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
