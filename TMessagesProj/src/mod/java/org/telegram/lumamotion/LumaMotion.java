package org.telegram.lumamotion;

import android.animation.Animator;
import android.animation.TimeInterpolator;
import android.view.View;
import android.view.ViewGroup;
import android.view.animation.Interpolator;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.forkgram.CustomUiConfig;
import org.telegram.ui.Components.CubicBezierInterpolator;
import org.telegram.ui.Components.LiveWallpaperRenderer;

/** Keep gesture tracking and synchronized custom curves intact. Never allocate curves per frame. */
public final class LumaMotion {
    private static final LumaMotion SMOOTH = new LumaMotion(MotionCurves::standard,
            MotionCurves::enter, MotionCurves::decelerate, MotionCurves::spring);
    private static final LumaMotion QUICK = new LumaMotion(MotionCurves::decelerate,
            MotionCurves::quick, MotionCurves::enter, MotionCurves::enter);
    private static final LumaMotion SPRING = new LumaMotion(MotionCurves::settle,
            MotionCurves::settle, MotionCurves::settle, MotionCurves::elastic);

    final Interpolator move, enter, slowDown, bounce;

    private LumaMotion(Interpolator move, Interpolator enter, Interpolator slowDown, Interpolator bounce) {
        this.move = move;
        this.enter = enter;
        this.slowDown = slowDown;
        this.bounce = bounce;
    }

    static LumaMotion forStyle(int style) {
        return switch (style) {
            case MotionCurves.QUICK -> QUICK;
            case MotionCurves.SPRING -> SPRING;
            default -> SMOOTH;
        };
    }

    private static boolean enabled() {
        return CustomUiConfig.useLumaMotion() && LiveWallpaperRenderer.areMotionAnimationsEnabled();
    }

    public static boolean isActive() {
        return enabled();
    }

    public static float springStiffness() {
        return LumaSpring.stiffness(CustomUiConfig.getMotionStyle(), CustomUiConfig.getUiAnimDurationScale());
    }

    public static float springDamping() {
        return LumaSpring.dampingRatio(CustomUiConfig.getMotionStyle());
    }

    /** GPU-composited staggered entrance for cards and rows. Auto-clears transforms on finish/cancel. */
    public static void cascadeChildren(ViewGroup container, int maxItems) {
        if (!enabled() || container == null) return;
        int count = Math.min(container.getChildCount(), Math.max(0, maxItems));
        int style = CustomUiConfig.getMotionStyle();
        long dur = Math.max(170L, Math.min(340L, Math.round((style == MotionCurves.QUICK ? 185 : style == MotionCurves.SPRING ? 300 : 255)
                * CustomUiConfig.getUiAnimDurationScale())));
        long stepMs = style == MotionCurves.QUICK ? 18L : 26L;
        Interpolator interp = style == MotionCurves.SPRING ? MotionCurves::spring : MotionCurves::settle;
        float offset = AndroidUtilities.dp(18);
        int animated = 0;
        for (int i = 0; i < count; i++) {
            View child = container.getChildAt(i);
            if (child == null || child.getVisibility() != View.VISIBLE) continue;
            child.animate().cancel();
            child.setAlpha(0f);
            child.setTranslationY(offset);
            child.setScaleX(0.965f);
            child.setScaleY(0.965f);
            long delay = Math.min(165L, animated * stepMs);
            animated++;
            child.animate()
                    .alpha(1f)
                    .translationY(0f)
                    .scaleX(1f)
                    .scaleY(1f)
                    .setStartDelay(delay)
                    .setDuration(dur)
                    .setInterpolator(interp)
                    .withEndAction(() -> {
                        child.setAlpha(1f);
                        child.setTranslationY(0f);
                        child.setScaleX(1f);
                        child.setScaleY(1f);
                    })
                    .start();
        }
    }

    private static LumaMotion current() {
        return forStyle(CustomUiConfig.getMotionStyle());
    }

    public static Interpolator replacement(CubicBezierInterpolator original) {
        if (!enabled()) return null;
        if (original == CubicBezierInterpolator.DEFAULT) return current().move;
        if (original == CubicBezierInterpolator.EASE_OUT) return current().slowDown;
        if (original == CubicBezierInterpolator.EASE_OUT_QUINT) return current().enter;
        if (original == CubicBezierInterpolator.EASE_IN) return MotionCurves::exit;
        if (original == CubicBezierInterpolator.EASE_BOTH) return MotionCurves::symmetric;
        if (original == CubicBezierInterpolator.EASE_OUT_BACK) return current().bounce;
        return null;
    }

    public static float screenDuration(float stock, boolean open) {
        if (!enabled()) return stock;
        return MotionCurves.duration(CustomUiConfig.getMotionStyle(), open, CustomUiConfig.getUiAnimDurationScale());
    }

    public static Interpolator transition(Interpolator stock, boolean opening) {
        if (!enabled()) return stock;
        if (opening) return current().enter;
        return CustomUiConfig.getMotionStyle() == MotionCurves.QUICK ? MotionCurves::decelerate : MotionCurves::exitSmooth;
    }

    public static int partialDuration(int stockMs, boolean opening, float fraction) {
        if (!enabled()) return stockMs;
        return MotionCurves.scaledDuration(CustomUiConfig.getMotionStyle(), opening, fraction, CustomUiConfig.getUiAnimDurationScale());
    }

    public static int carouselSnapDuration(int stockMs, float cards) {
        if (!enabled()) return stockMs;
        return MotionCurves.carouselJumpDuration(CustomUiConfig.getMotionStyle(), cards, CustomUiConfig.getUiAnimDurationScale());
    }

    public static Interpolator carouselSnap(Interpolator stock) {
        if (!enabled()) return stock;
        int style = CustomUiConfig.getMotionStyle();
        return style == MotionCurves.SPRING ? MotionCurves::elastic : style == MotionCurves.SMOOTH ? MotionCurves::spring : current().enter;
    }

    public static Interpolator sheetOpen(Interpolator stock) {
        if (!enabled()) return stock;
        int style = CustomUiConfig.getMotionStyle();
        return style == MotionCurves.SPRING ? MotionCurves::spring : current().enter;
    }

    public static Interpolator sheetClose(Interpolator stock) {
        if (!enabled()) return stock;
        return CustomUiConfig.getMotionStyle() == MotionCurves.QUICK ? MotionCurves::decelerate : MotionCurves::exitSmooth;
    }

    public static Interpolator popupScale() {
        if (!enabled()) return MotionCurves::enter;
        int style = CustomUiConfig.getMotionStyle();
        return style == MotionCurves.SPRING ? MotionCurves::elastic : style == MotionCurves.SMOOTH ? MotionCurves::spring : MotionCurves::quick;
    }

    public static Interpolator tabSelect(Interpolator stock) {
        if (!enabled()) return stock;
        int style = CustomUiConfig.getMotionStyle();
        return style == MotionCurves.SPRING ? MotionCurves::elastic : style == MotionCurves.SMOOTH ? MotionCurves::spring : MotionCurves::quick;
    }

    public static int tabDuration(int stockMs) {
        if (!enabled()) return stockMs;
        int style = CustomUiConfig.getMotionStyle();
        int base = style == MotionCurves.QUICK ? 160 : style == MotionCurves.SPRING ? 330 : 270;
        return Math.max(110, Math.min(390, Math.round(base * CustomUiConfig.getUiAnimDurationScale())));
    }

    public static long pagerScrollDuration(long stockMs) {
        if (!enabled()) return stockMs;
        int style = CustomUiConfig.getMotionStyle();
        int base = style == MotionCurves.QUICK ? 190 : style == MotionCurves.SPRING ? 330 : 285;
        return Math.max(120, Math.min(390, Math.round(base * CustomUiConfig.getUiAnimDurationScale())));
    }

    public static Interpolator pagerScrollInterpolator(Interpolator stock) {
        if (!enabled()) return stock;
        return CustomUiConfig.getMotionStyle() == MotionCurves.QUICK ? MotionCurves::quick : MotionCurves::settle;
    }

    public static TimeInterpolator listDefault(TimeInterpolator explicit) {
        return explicit == null && enabled() ? current().move : explicit;
    }

    public static void tune(Animator animator, boolean opening) {
        if (enabled()) animator.setInterpolator(opening ? current().enter : current().move);
    }

    public static Interpolator list(Interpolator stock) {
        return t -> (enabled() ? current().move : stock).getInterpolation(t);
    }
}
