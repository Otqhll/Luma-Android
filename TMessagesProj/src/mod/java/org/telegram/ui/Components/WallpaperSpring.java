package org.telegram.ui.Components;

/**
 * One axis of wallpaper camera motion in normalized coordinates. The exact solution of the
 * underdamped spring keeps the feel independent of refresh rate without integration substeps.
 */
public final class WallpaperSpring {
    private static final double DECAY = 5.25;
    private static final double OMEGA = Math.sqrt(54 - DECAY * DECAY);
    private static final float MAX_POSITION = 1.35f;
    private static final float MAX_VELOCITY = 8f;
    private float position, velocity;

    public float position() { return position; }
    public float velocity() { return velocity; }

    /** Freeze background time across lifecycle gaps and don't advance on a duplicate frame. */
    public static float frameSeconds(long previousMs, long nowMs) {
        return previousMs <= 0 || nowMs <= previousMs ? 0f : Math.min(.05f, (nowMs - previousMs) * .001f);
    }

    private static boolean finite(float value) {
        return !Float.isNaN(value) && !Float.isInfinite(value);
    }

    public void addVelocity(float impulse) {
        if (!finite(velocity)) velocity = 0f;
        if (finite(impulse)) {
            velocity = Math.max(-MAX_VELOCITY, Math.min(MAX_VELOCITY, velocity + impulse));
        }
    }

    public void step(float target, float seconds, boolean spring) {
        if (!finite(position)) position = 0f;
        if (!finite(velocity)) velocity = 0f;
        if (!finite(target) || !finite(seconds) || seconds <= 0f) return;
        target = Math.max(-MAX_POSITION, Math.min(MAX_POSITION, target));
        if (spring) {
            double displacement = position - target;
            double quadrature = (velocity + DECAY * displacement) / OMEGA;
            double phase = OMEGA * seconds;
            double sin = Math.sin(phase), cos = Math.cos(phase);
            double term = displacement * cos + quadrature * sin;
            double attenuation = Math.exp(-DECAY * seconds);
            position = (float) (target + attenuation * term);
            velocity = (float) (attenuation * (OMEGA * (-displacement * sin + quadrature * cos) - DECAY * term));
        } else {
            position = target + (position - target) * (float) Math.exp(-9 * seconds);
            velocity *= (float) Math.exp(-13.4 * seconds);
        }
        if (!finite(position) || !finite(velocity)) {
            position = target;
            velocity = 0f;
            return;
        }
        if (position > MAX_POSITION) {
            position = MAX_POSITION;
            velocity = Math.min(velocity, 0f);
        } else if (position < -MAX_POSITION) {
            position = -MAX_POSITION;
            velocity = Math.max(velocity, 0f);
        }
        if (!isMoving(target)) {
            position = target;
            velocity = 0f;
        }
    }

    public boolean isMoving(float target) {
        if (!finite(position) || !finite(velocity)) return false;
        if (!finite(target)) return Math.abs(velocity) > .004f;
        return Math.abs(position - target) > .002f || Math.abs(velocity) > .004f;
    }

    public void reset() {
        position = velocity = 0f;
    }
}
