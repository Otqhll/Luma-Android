package org.telegram.ui.Components;

/** Bounded, frame-rate independent camera path. Keep the user's drag in control at the edges. */
public final class WallpaperMotion {
    private WallpaperMotion() {}

    public static float x(float time, float drag) {
        float t = Float.isFinite(time) ? time : 0f;
        return mix(drag, .30f * (float) Math.sin(t * .53f) + .12f * (float) Math.sin(t * .97f));
    }

    public static float y(float time, float drag) {
        float t = Float.isFinite(time) ? time : 0f;
        return mix(drag, .23f * (float) Math.sin(t * .41f) - .13f * (float) Math.sin(t * .83f));
    }

    private static float mix(float drag, float idle) {
        float clamped = Float.isFinite(drag) ? Math.max(-1f, Math.min(1f, drag)) : 0f;
        float safeIdle = Float.isFinite(idle) ? idle : 0f;
        return clamped + safeIdle * (1f - Math.abs(clamped));
    }

    public static float release(float previous, float movement, long elapsedMs) {
        if (elapsedMs <= 0 || elapsedMs > 120 || !Float.isFinite(movement)) return 0f;
        float safePrevious = Float.isFinite(previous) ? previous : 0f;
        float speed = Math.max(-4f, Math.min(4f, 1000f * movement / elapsedMs));
        float follow = 1f - (float) Math.exp(-elapsedMs / 29f);
        return safePrevious + (speed - safePrevious) * follow;
    }
}
