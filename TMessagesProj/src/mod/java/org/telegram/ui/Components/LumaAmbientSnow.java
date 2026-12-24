package org.telegram.ui.Components;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.os.SystemClock;
import android.view.View;

import androidx.core.graphics.ColorUtils;

import org.telegram.messenger.AndroidUtilities;

/** Lightweight, zero-allocation ambient snowfall rendered behind UI text when winter mode is enabled. */
public final class LumaAmbientSnow {
    private static final int FLAKE_COUNT = 26;
    private static final long FRAME_INTERVAL_MS = 33L;

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final float[] baseX = new float[FLAKE_COUNT];
    private final float[] baseY = new float[FLAKE_COUNT];
    private final float[] depth = new float[FLAKE_COUNT];
    private final float[] swayAmp = new float[FLAKE_COUNT];
    private final float[] swaySpeed = new float[FLAKE_COUNT];
    private final float[] phase = new float[FLAKE_COUNT];
    private final float[] fallSpeed = new float[FLAKE_COUNT];
    private long startTimeMs = -1L;

    public LumaAmbientSnow() {
        for (int i = 0; i < FLAKE_COUNT; i++) {
            float d = ((i * 17 + 11) % 29) / 29f;
            depth[i] = d;
            baseX[i] = ((i * 733 + 211) % 1009) / 1009f;
            baseY[i] = ((i * 467 + 97) % 1021) / 1021f;
            swayAmp[i] = 0.014f + 0.022f * d;
            swaySpeed[i] = 0.45f + 0.55f * ((i * 13) % 7) / 6f;
            phase[i] = (i * 2.39996f);
            fallSpeed[i] = 0.020f + 0.036f * d;
        }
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
        float pad = AndroidUtilities.dpf2(8f);
        float spanH = height + pad * 2f;

        for (int i = 0; i < FLAKE_COUNT; i++) {
            float d = depth[i];
            float y = ((baseY[i] + t * fallSpeed[i]) % 1f) * spanH - pad;
            float x = (baseX[i] + (float) Math.sin(t * swaySpeed[i] + phase[i]) * swayAmp[i]) * width;
            float r = AndroidUtilities.dpf2(0.70f + d * 1.25f);
            float twinkle = animated
                    ? 0.72f + 0.28f * (float) Math.sin(t * (1.2f + d * 1.1f) + phase[i] * 1.7f)
                    : 0.85f;
            int haloAlpha = Math.round((20 + 22 * d) * twinkle);
            int coreAlpha = Math.round((80 + 100 * d) * twinkle);

            paint.setColor(ColorUtils.setAlphaComponent(haloColor, haloAlpha));
            canvas.drawCircle(x, y, r * 1.85f, paint);

            paint.setColor(ColorUtils.setAlphaComponent(coreColor, coreAlpha));
            canvas.drawCircle(x, y, r, paint);
        }

        if (animated) {
            host.postInvalidateDelayed(FRAME_INTERVAL_MS);
        }
    }
}
