package org.telegram.ui.Components;

/** Bounded, frame-rate independent camera path. Keep the user's drag in control at the edges. */
public final class WallpaperMotion {
    private WallpaperMotion() {}

    public static float x(float time, float drag) {
        return mix(drag, .30f * (float) Math.sin(time * .53f) + .12f * (float) Math.sin(time * .97f));
    }

    public static float y(float time, float drag) {
        return mix(drag, .23f * (float) Math.sin(time * .41f) - .13f * (float) Math.sin(time * .83f));
    }

    private static float mix(float drag, float idle) {
        float clamped = Math.max(-1, Math.min(1, drag));
        return clamped + idle * (1 - Math.abs(clamped));
    }

    public static float release(float previous, float movement, long elapsedMs) {
        if (elapsedMs <= 0 || elapsedMs > 120) return 0;
        float speed = Math.max(-4, Math.min(4, 1000f * movement / elapsedMs));
        float follow = 1f - (float) Math.exp(-elapsedMs / 29f);
        return previous + (speed - previous) * follow;
    }
}
