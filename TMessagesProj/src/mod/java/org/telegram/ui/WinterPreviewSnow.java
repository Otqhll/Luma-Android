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

    void draw(Canvas canvas, int width, int height) {
        if (startedAt < 0 || !canDisplay() || width <= 0 || height <= 0) return;
        long elapsed = SystemClock.uptimeMillis() - startedAt;
        if (elapsed < 0 || elapsed >= DURATION_MS) return;
        boolean moving = animate && LiveWallpaperRenderer.areMotionAnimationsEnabled();
        float fraction = moving ? (elapsed / FRAME_MS * FRAME_MS) / (float) DURATION_MS : 0f;
        float outside = AndroidUtilities.dpf2(3f);
        for (int i = 0; i < COUNT; i++) {
            float depth = ((i * 13 + 19) % 31) / 31f;
            float radius = AndroidUtilities.dpf2(.65f + depth * 1.4f);
            float x = ((i * 743 + 441) % 1277 / 1277f) * width;
            float drift = (i % 2 == 0 ? 1f : -1f) * fraction * outside * (1f + depth);
            float phase = ((i * 407 + 83) % 1301) / 1301f;
            float y = ((phase + fraction * (.16f + .33f * depth)) % 1f) * (height + outside * 2f) - outside;
            ink.setColor((i % 3 == 0 ? 0x42bce8ff : 0x36e6f6ff));
            canvas.drawCircle(x + drift, y, radius * 1.85f, ink);
            ink.setColor(depth > 0.55f ? 0xeef7fcff : 0xc2e2f2ff);
            canvas.drawCircle(x + drift, y, radius, ink);
        }
    }
}
