package org.telegram.lumamotion;

/** Unit-time UI curves. No allocations or iterative Bézier inversion per frame. */
public final class MotionCurves {
    private MotionCurves() {}

    public static final int SMOOTH = 0;
    public static final int QUICK = 1;
    public static final int SPRING = 2;

    public static int style(int value) {
        return value >= SMOOTH && value <= SPRING ? value : SMOOTH;
    }

    public static int duration(int style, boolean open, float scale) {
        int base = switch (style) {
            case QUICK -> open ? 170 : 140;
            case SPRING -> open ? 275 : 220;
            default -> open ? 235 : 190;
        };
        return Math.max(90, Math.min(300, Math.round(base * scale)));
    }

    /** Scales a transition duration smoothly for partial progress reversals (0..1 fraction). */
    public static int scaledDuration(int style, boolean open, float fraction, float scale) {
        float clamped = Float.isFinite(fraction) ? Math.max(0f, Math.min(1f, fraction)) : 1f;
        int full = duration(style, open, scale);
        float factor = 0.42f + 0.58f * clamped;
        return Math.max(75, Math.min(300, Math.round(full * factor)));
    }

    /** Scales 3D folder snap timing by number of cards traversed so small nudges feel instant. */
    public static int carouselJumpDuration(int style, float cards, float scale) {
        float dist = Float.isFinite(cards) ? Math.max(0f, Math.min(6f, cards)) : 1f;
        int full = duration(style, true, scale);
        float factor = Math.min(1.28f, 0.62f + 0.22f * dist);
        return Math.max(105, Math.min(330, Math.round(full * factor)));
    }

    // Crisp start (initial velocity 2.5) with zero-velocity, zero-acceleration arrival for back/close transitions.
    public static float exitSmooth(float t) {
        float u = 1 - t;
        return 1 - u * u * u * (1 + 0.5f * t);
    }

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

    public static float quick(float t) {
        float u = 1 - t;
        return 1 - u * u * u * u * u;
    }

    // A fast launch with a long, bounded tail for translations, clipping and alpha.
    public static float settle(float t) {
        float u = 1 - t;
        float u3 = u * u * u;
        return 1 - u3 * u3 * (1 + 6 * t);
    }

    // Only use overshoot where the caller already permits it (scales and spring surfaces).
    public static float elastic(float t) {
        float u = 1 - t;
        return 1 - u * u * u * (1 - 3.2f * t);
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
