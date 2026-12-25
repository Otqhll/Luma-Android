package org.telegram.lumamotion;

/**
 * Pure-Java damped harmonic oscillator catalog and exact closed-form solver.
 * Unconditionally stable and refresh-rate invariant across 60/90/120/144Hz displays.
 */
public final class LumaSpring {
    public static final float MAX_DT_SECONDS = 0.064f;
    private static final double CRITICAL_EPS = 1e-4;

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
        float clamped = MotionCurves.isFinite(durationScale) ? Math.max(0.5f, Math.min(1.8f, durationScale)) : 1f;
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

    /** Advances position & velocity toward target with the exact analytical damped oscillator solution. */
    public static void step(State state, float target, float stiffness, float dampingRatio, float dtSeconds) {
        if (state == null || !MotionCurves.isFinite(target)) return;
        if (!MotionCurves.isFinite(state.position)) {
            state.position = target;
            state.velocity = 0f;
            return;
        }
        if (!MotionCurves.isFinite(state.velocity)) {
            state.velocity = 0f;
        }
        if (!MotionCurves.isFinite(dtSeconds) || dtSeconds <= 0f) return;
        double dt = Math.min(MAX_DT_SECONDS, dtSeconds);
        double k = MotionCurves.isFinite(stiffness) ? Math.max(1.0, Math.min(20000.0, stiffness)) : 440.0;
        double zeta = MotionCurves.isFinite(dampingRatio) ? Math.max(0.1, Math.min(2.0, dampingRatio)) : 0.72;
        double omega = Math.sqrt(k);
        double x0 = (double) state.position - target;
        double v0 = state.velocity;
        double nextOffset;
        double nextVel;
        if (zeta < 1.0 - CRITICAL_EPS) {
            double wd = omega * Math.sqrt(1.0 - zeta * zeta);
            double a = zeta * omega;
            double decay = Math.exp(-a * dt);
            double cos = Math.cos(wd * dt);
            double sin = Math.sin(wd * dt);
            double b = (v0 + a * x0) / wd;
            nextOffset = decay * (x0 * cos + b * sin);
            nextVel = decay * (v0 * cos - (a * b + wd * x0) * sin);
        } else if (zeta > 1.0 + CRITICAL_EPS) {
            double gamma = omega * Math.sqrt(zeta * zeta - 1.0);
            double r1 = -zeta * omega + gamma;
            double r2 = -zeta * omega - gamma;
            double invSpan = 1.0 / (2.0 * gamma);
            double c1 = (v0 - r2 * x0) * invSpan;
            double c2 = (r1 * x0 - v0) * invSpan;
            double e1 = Math.exp(r1 * dt);
            double e2 = Math.exp(r2 * dt);
            nextOffset = c1 * e1 + c2 * e2;
            nextVel = c1 * r1 * e1 + c2 * r2 * e2;
        } else {
            double decay = Math.exp(-omega * dt);
            double b = v0 + omega * x0;
            nextOffset = decay * (x0 + b * dt);
            nextVel = decay * (v0 - omega * b * dt);
        }
        float outPos = (float) (target + nextOffset);
        float outVel = (float) nextVel;
        if (!MotionCurves.isFinite(outPos) || !MotionCurves.isFinite(outVel)) {
            state.position = target;
            state.velocity = 0f;
            return;
        }
        state.position = outPos;
        state.velocity = outVel;
    }

    public static boolean isSettled(State state, float target, float posEps, float velEps) {
        if (state == null || !MotionCurves.isFinite(target)
                || !MotionCurves.isFinite(state.position) || !MotionCurves.isFinite(state.velocity)) {
            return true;
        }
        float safePosEps = Float.isNaN(posEps) ? 0f : Math.max(0f, posEps);
        float safeVelEps = Float.isNaN(velEps) ? 0f : Math.max(0f, velEps);
        return Math.abs(target - state.position) <= safePosEps && Math.abs(state.velocity) <= safeVelEps;
    }
}
