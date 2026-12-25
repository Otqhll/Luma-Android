package org.telegram.lumamotion;

/**
 * Pure-Java damped harmonic oscillator catalog and stable sub-stepped solver.
 * Shared by JVM unit tests and Android 120Hz SpringAnimation surfaces.
 */
public final class LumaSpring {
    public static final float MAX_DT_SECONDS = 0.064f;
    private static final float SUBSTEP_SECONDS = 0.004f;

    public static final class State {
        public float position;
        public float velocity;

        public State(float position, float velocity) {
            this.position = position;
            this.velocity = velocity;
        }
    }

    private LumaSpring() {}

    public static float baseStiffness(int style) {
        return switch (MotionCurves.style(style)) {
            case MotionCurves.QUICK -> 780f;
            case MotionCurves.SPRING -> 340f;
            default -> 440f;
        };
    }

    /** Duration scale > 1 means slower motion, so stiffness scales inversely with durationScale^2. */
    public static float stiffness(int style, float durationScale) {
        float clamped = (!Float.isNaN(durationScale) && !Float.isInfinite(durationScale)) ? Math.max(0.5f, Math.min(1.8f, durationScale)) : 1f;
        float inv = 1f / clamped;
        return Math.max(120f, Math.min(1800f, baseStiffness(style) * inv * inv));
    }

    public static float dampingRatio(int style) {
        return switch (MotionCurves.style(style)) {
            case MotionCurves.QUICK -> 0.86f;
            case MotionCurves.SPRING -> 0.60f;
            default -> 0.72f;
        };
    }

    /** Advances position & velocity toward target using symplectic sub-steps. Safe on extreme dt spikes. */
    public static void step(State state, float target, float stiffness, float dampingRatio, float dtSeconds) {
        if (state == null || (Float.isNaN(target) || Float.isInfinite(target))) return;
        if ((Float.isNaN(state.position) || Float.isInfinite(state.position))) {
            state.position = target;
            state.velocity = 0f;
            return;
        }
        if ((Float.isNaN(state.velocity) || Float.isInfinite(state.velocity))) {
            state.velocity = 0f;
        }
        if ((Float.isNaN(dtSeconds) || Float.isInfinite(dtSeconds)) || dtSeconds <= 0f) return;
        float remaining = Math.min(MAX_DT_SECONDS, dtSeconds);
        float k = (!Float.isNaN(stiffness) && !Float.isInfinite(stiffness)) ? Math.max(1f, Math.min(20000f, stiffness)) : 440f;
        float zeta = (!Float.isNaN(dampingRatio) && !Float.isInfinite(dampingRatio)) ? Math.max(0.1f, Math.min(2f, dampingRatio)) : 0.72f;
        float c = 2f * zeta * (float) Math.sqrt(k);
        while (remaining > 0f) {
            float h = Math.min(SUBSTEP_SECONDS, remaining);
            float accel = k * (target - state.position) - c * state.velocity;
            state.velocity += accel * h;
            state.position += state.velocity * h;
            if ((Float.isNaN(state.position) || Float.isInfinite(state.position)) || (Float.isNaN(state.velocity) || Float.isInfinite(state.velocity))) {
                state.position = target;
                state.velocity = 0f;
                return;
            }
            remaining -= h;
        }
    }

    public static boolean isSettled(State state, float target, float posEps, float velEps) {
        if (state == null || (Float.isNaN(target) || Float.isInfinite(target))
                || (Float.isNaN(state.position) || Float.isInfinite(state.position)) || (Float.isNaN(state.velocity) || Float.isInfinite(state.velocity))) {
            return true;
        }
        float safePosEps = Float.isNaN(posEps) ? 0f : Math.max(0f, posEps);
        float safeVelEps = Float.isNaN(velEps) ? 0f : Math.max(0f, velEps);
        return Math.abs(target - state.position) <= safePosEps && Math.abs(state.velocity) <= safeVelEps;
    }
}
