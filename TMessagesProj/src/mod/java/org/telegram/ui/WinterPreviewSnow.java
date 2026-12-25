package org.telegram.ui;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.os.SystemClock;
import android.view.View;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.ui.Components.LiveWallpaperRenderer;

/** A short, manually requested decoration for the editor preview. Never persists or edits wallpaper. */
final class WinterPreviewSnow {
    static final long DURATION_MS = 2400L;
    static final long FRAME_MS = 42L;
    private static final int COUNT = 35;
    private static final float TWO_PI = (float) (Math.PI * 2.0);
    private static final float[] X_NORM = new float[COUNT];
    private static final float[] PHASE = new float[COUNT];
    private static final float[] RADIUS_DP = new float[COUNT];
    private static final float[] HALO_SCALE = new float[COUNT];
    private static final float[] FALL_SPEED = new float[COUNT];
    private static final float[] SWAY_AMP_DP = new float[COUNT];
    private static final float[] SWAY_FREQ = new float[COUNT];
    private static final float[] SWAY_PHASE = new float[COUNT];
    private static final float[] WIND_BIAS = new float[COUNT];
    private static final int[] HALO_RGB = new int[COUNT];
    private static final int[] CORE_RGB = new int[COUNT];
    private static final int[] HALO_ALPHA = new int[COUNT];
    private static final int[] CORE_ALPHA = new int[COUNT];

    static {
        for (int i = 0; i < COUNT; i++) {
            // Non-linear depth ramp: abundant fine background mist with fewer lush foreground flakes.
            float depth = ((i * 13 + 19) % 31) / 31f;
            float near = depth * depth;
            X_NORM[i] = ((i * 743 + 441) % 1277) / 1277f;
            PHASE[i] = ((i * 407 + 83) % 1301) / 1301f;
            RADIUS_DP[i] = 0.55f + 0.45f * depth + 1.25f * near;
            HALO_SCALE[i] = depth > 0.68f ? 2.45f : (depth > 0.34f ? 2.05f : 1.75f);
            FALL_SPEED[i] = 0.14f + 0.14f * depth + 0.24f * near;
            SWAY_AMP_DP[i] = 2.0f + 5.5f * depth;
            SWAY_FREQ[i] = 0.75f + ((i * 7) % 11) * 0.11f;
            SWAY_PHASE[i] = ((i * 29) % 62) * 0.1f;
            WIND_BIAS[i] = ((i % 2 == 0) ? 1f : -0.45f) * (1.2f + 2.8f * depth);
            if (depth > 0.68f) {
                HALO_RGB[i] = 0x00cceeff;
                CORE_RGB[i] = 0x00f8fdff;
                HALO_ALPHA[i] = 0x48;
                CORE_ALPHA[i] = 0xf0;
            } else if (i % 3 == 0) {
                HALO_RGB[i] = 0x00a8e2ff;
                CORE_RGB[i] = 0x00e6f6ff;
                HALO_ALPHA[i] = 0x3c;
                CORE_ALPHA[i] = 0xd4;
            } else {
                HALO_RGB[i] = 0x00d8f4ff;
                CORE_RGB[i] = 0x00cbe6f5;
                HALO_ALPHA[i] = 0x30;
                CORE_ALPHA[i] = 0xb8;
            }
        }
    }

    private final View preview;
    private final Paint ink = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Runnable tick = this::onTick;
    private long startedAt = -1;
    private boolean animate;

    WinterPreviewSnow(View preview) {
        this.preview = preview;
    }

    void startPreview() {
        if (!canDisplay()) return;
        stopPreview();
        startedAt = SystemClock.uptimeMillis();
        animate = LiveWallpaperRenderer.areMotionAnimationsEnabled();
        preview.invalidate();
        preview.postDelayed(tick, animate ? FRAME_MS : DURATION_MS);
    }

    void stopPreview() {
        if (startedAt < 0) return;
        startedAt = -1;
        preview.removeCallbacks(tick);
        preview.invalidate();
    }

    private boolean canDisplay() {
        return preview.isAttachedToWindow() && preview.isShown()
                && preview.getWindowVisibility() == View.VISIBLE;
    }

    private void onTick() {
        if (startedAt < 0) return;
        long remaining = DURATION_MS - (SystemClock.uptimeMillis() - startedAt);
        if (!canDisplay() || remaining <= 0) {
            stopPreview();
            return;
        }
        // Once disabled during a preview, never restart motion without a new explicit tap.
        animate = animate && LiveWallpaperRenderer.areMotionAnimationsEnabled();
        preview.invalidate();
        preview.postDelayed(tick, animate ? Math.min(FRAME_MS, remaining) : remaining);
    }

    private static float smoothstep(float edge0, float edge1, float value) {
        float t = (value - edge0) / (edge1 - edge0);
        if (t <= 0f) return 0f;
        if (t >= 1f) return 1f;
        return t * t * (3f - 2f * t);
    }

    private static int withAlpha(int rgb, int alpha) {
        int clamped = alpha < 0 ? 0 : (alpha > 255 ? 255 : alpha);
        return (clamped << 24) | rgb;
    }

    void draw(Canvas canvas, int width, int height) {
        if (startedAt < 0 || !canDisplay() || width <= 0 || height <= 0) return;
        long elapsed = SystemClock.uptimeMillis() - startedAt;
        if (elapsed < 0 || elapsed >= DURATION_MS) return;
        boolean moving = animate && LiveWallpaperRenderer.areMotionAnimationsEnabled();
        float fraction = moving ? (elapsed / FRAME_MS * FRAME_MS) / (float) DURATION_MS : 0f;
        float envelope = moving
                ? (0.58f + 0.42f * smoothstep(0f, 0.10f, fraction))
                * (1f - smoothstep(0.78f, 1.0f, fraction))
                : 1f;
        float outside = AndroidUtilities.dpf2(5f);
        float spanX = width + outside * 2f;
        float spanY = height + outside * 2f;
        float edgeFade = Math.max(AndroidUtilities.dpf2(18f), height * 0.08f);
        for (int i = 0; i < COUNT; i++) {
            float radius = AndroidUtilities.dpf2(RADIUS_DP[i]);
            float sway = moving
                    ? (float) Math.sin(fraction * TWO_PI * SWAY_FREQ[i] + SWAY_PHASE[i])
                    * AndroidUtilities.dpf2(SWAY_AMP_DP[i])
                    + fraction * AndroidUtilities.dpf2(WIND_BIAS[i])
                    : 0f;
            float x = (X_NORM[i] * width + sway + outside) % spanX;
            if (x < 0f) x += spanX;
            x -= outside;
            float y = ((PHASE[i] + fraction * FALL_SPEED[i]) % 1f) * spanY - outside;
            float vFade = 1f;
            if (y < edgeFade) vFade = Math.max(0.15f, y / edgeFade);
            else if (y > height - edgeFade) vFade = Math.max(0.15f, (height - y) / edgeFade);
            float shimmer = moving
                    ? 0.85f + 0.15f * (float) Math.sin(fraction * TWO_PI * (1.2f + SWAY_FREQ[i] * 0.5f) + SWAY_PHASE[i])
                    : 1f;
            float alpha = envelope * vFade * shimmer;
            ink.setColor(withAlpha(HALO_RGB[i], Math.round(HALO_ALPHA[i] * alpha)));
            canvas.drawCircle(x, y, radius * HALO_SCALE[i], ink);
            ink.setColor(withAlpha(CORE_RGB[i], Math.round(CORE_ALPHA[i] * alpha)));
            canvas.drawCircle(x, y, radius, ink);
        }
    }
}
