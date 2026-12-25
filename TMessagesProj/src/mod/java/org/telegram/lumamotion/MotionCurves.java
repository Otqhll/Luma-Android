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

    static float safeScale(float scale) {
        return (!Float.isNaN(scale) && !Float.isInfinite(scale)) ? Math.max(0f, Math.min(4f, scale)) : 1f;
    }

    public static int duration(int style, boolean open, float scale) {
        int base = switch (style(style)) {
            case QUICK -> open ? 155 : 115;
            case SPRING -> open ? 290 : 230;
            default -> open ? 255 : 195;
        };
        return Math.max(90, Math.min(300, Math.round(base * safeScale(scale))));
    }

    /** A full tab change and a preview use the same timing. Shorten a reversal in progress. */
    static int tabDuration(int style, float scale, float distance) {
        int base = switch (style(style)) {
            case QUICK -> 160;
            case SPRING -> 330;
            default -> 270;
        };
        int full = Math.max(110, Math.min(390, Math.round(base * safeScale(scale))));
        float fraction = clampUnit(distance);
        return fraction == 0f ? 0 : Math.max(60, Math.round(full * (float) Math.sqrt(fraction)));
    }

    /** Reserve a quarter of the opening transition to stagger the first eight rows. */
    static int cascadeDuration(int transitionMs) {
        return transitionMs - transitionMs / 4;
    }

    static int cascadeDelay(int row, int transitionMs) {
        int lastDelay = transitionMs - cascadeDuration(transitionMs);
        return Math.round(lastDelay * (Math.max(0, Math.min(7, row)) / 7f));
    }

    /** Match a 64 dp button's edge travel on wider controls. */
    static float pressScale(float target, float longestSideDp) {
        if ((Float.isNaN(target) || Float.isInfinite(target)) || target <= 0f || target >= 1f
                || (Float.isNaN(longestSideDp) || Float.isInfinite(longestSideDp)) || longestSideDp <= 0f) return 1f;
        return 1f - (1f - target) * Math.min(1f, 64f / longestSideDp);
    }

    /** Scales a transition duration smoothly for partial progress reversals (0..1 fraction). */
    public static int scaledDuration(int style, boolean open, float fraction, float scale) {
        float clamped = (!Float.isNaN(fraction) && !Float.isInfinite(fraction)) ? Math.max(0f, Math.min(1f, fraction)) : 1f;
        int full = duration(style, open, scale);
        float factor = 0.42f + 0.58f * clamped;
        return Math.max(75, Math.min(300, Math.round(full * factor)));
    }

    /** Scales 3D folder snap timing by number of cards traversed so small nudges feel instant. */
    public static int carouselJumpDuration(int style, float cards, float scale) {
        float dist = (!Float.isNaN(cards) && !Float.isInfinite(cards)) ? Math.max(0f, Math.min(6f, cards)) : 1f;
        int full = duration(style, true, scale);
        float factor = Math.min(1.28f, 0.62f + 0.22f * dist);
        return Math.max(105, Math.min(330, Math.round(full * factor)));
    }

    private static float clampUnit(float t) {
        if ((Float.isNaN(t) || Float.isInfinite(t))) return t > 0f ? 1f : 0f;
        return t <= 0f ? 0f : Math.min(1f, t);
    }

    // Crisp start (initial velocity 2.5) with zero-velocity, zero-acceleration arrival for back/close transitions.
    public static float exitSmooth(float t) {
        t = clampUnit(t);
        float u = 1 - t;
        return 1 - u * u * u * (1 + 0.5f * t);
    }

    // Ease quickly into motion and arrive with zero speed and acceleration.
    public static float standard(float t) {
        t = clampUnit(t);
        float u = 1 - t;
        return 1 - u * u * u * (1 + 3 * t);
    }

    public static float decelerate(float t) {
        t = clampUnit(t);
        float u = 1 - t;
        return 1 - u * u * u;
    }

    public static float enter(float t) {
        t = clampUnit(t);
        float u = 1 - t;
        return 1 - u * u * u * u;
    }

    public static float quick(float t) {
        t = clampUnit(t);
        float u = 1 - t;
        return 1 - u * u * u * u * u;
    }

    // A fast launch with a long, bounded tail for translations, clipping and alpha.
    public static float settle(float t) {
        t = clampUnit(t);
        float u = 1 - t;
        float u3 = u * u * u;
        return 1 - u3 * u3 * (1 + 6 * t);
    }

    // Only use overshoot where the caller already permits it (scales and spring surfaces).
    public static float elastic(float t) {
        t = clampUnit(t);
        float u = 1 - t;
        return 1 - u * u * u * (1 - 3.2f * t);
    }

    public static float exit(float t) {
        t = clampUnit(t);
        return t * t * (2 - t);
    }

    public static float symmetric(float t) {
        t = clampUnit(t);
        return t * t * t * (t * (6 * t - 15) + 10);
    }

    // Subtle overshoot for surfaces that already use a spring.
    public static float spring(float t) {
        t = clampUnit(t);
        float u = 1 - t;
        return 1 - u * u * (1 - 2 * t);
    }
}
