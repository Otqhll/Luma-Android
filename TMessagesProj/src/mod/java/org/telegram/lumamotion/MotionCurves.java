package org.telegram.lumamotion;

/** Unit-time UI curves. No allocations or iterative Bézier inversion per frame. */
public final class MotionCurves {
    private MotionCurves() {}

    // Ease quickly into motion and arrive with zero speed and acceleration.
    public static float standard(float t) {
        float u = 1 - t;
        return 1 - u * u * u * (1 + 3 * t);
    }

    public static float decelerate(float t) {
        float u = 1 - t;
        return 1 - u * u * u;
    }

    public static float enter(float t) {
        float u = 1 - t;
        return 1 - u * u * u * u;
    }

    public static float exit(float t) {
        return t * t * (2 - t);
    }

    public static float symmetric(float t) {
        return t * t * t * (t * (6 * t - 15) + 10);
    }

    // Subtle overshoot for surfaces that already use a spring.
    public static float spring(float t) {
        float u = 1 - t;
        return 1 - u * u * (1 - 2 * t);
    }
}
