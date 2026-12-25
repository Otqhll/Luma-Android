package org.telegram.ui.Components;

/** Shared continuous wallpaper phase and camera snapshot across Chats, Settings and tool screens. */
public final class SharedWallpaperMotion {
    private static final float MAX_GAP_SECONDS = 0.08f;

    private static double timeSec;
    private static long lastFrameMs;
    private static float parallaxX;
    private static float parallaxY;

    private SharedWallpaperMotion() {}

    public static synchronized float currentTimeSec() {
        return (float) timeSec;
    }

    public static synchronized float parallaxX() {
        return parallaxX;
    }

    public static synchronized float parallaxY() {
        return parallaxY;
    }

    /** Advances the shared phase across screen handoffs without jumping after long idle pauses. */
    public static synchronized float syncTime(long nowMs, float speedScale) {
        if (nowMs <= 0L || nowMs < lastFrameMs) {
            return (float) timeSec;
        }
        if (lastFrameMs > 0L && nowMs > lastFrameMs) {
            float dt = Math.min(MAX_GAP_SECONDS, (nowMs - lastFrameMs) * 0.001f);
            float scale = (!Float.isNaN(speedScale) && !Float.isInfinite(speedScale)) ? Math.max(0f, Math.min(3f, speedScale)) : 1f;
            timeSec += (double) dt * scale;
        }
        lastFrameMs = nowMs;
        return (float) timeSec;
    }

    public static synchronized void publish(long nowMs, float currentTime, float px, float py) {
        if ((!Float.isNaN(currentTime) && !Float.isInfinite(currentTime)) && currentTime >= 0f) {
            timeSec = currentTime;
        }
        if (nowMs > 0L && nowMs >= lastFrameMs) {
            lastFrameMs = nowMs;
        }
        parallaxX = (!Float.isNaN(px) && !Float.isInfinite(px)) ? Math.max(-1f, Math.min(1f, px)) : 0f;
        parallaxY = (!Float.isNaN(py) && !Float.isInfinite(py)) ? Math.max(-1f, Math.min(1f, py)) : 0f;
    }

    public static synchronized void resetForTest() {
        timeSec = 0d;
        lastFrameMs = 0L;
        parallaxX = 0f;
        parallaxY = 0f;
    }
}
