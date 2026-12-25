package org.telegram.lumamotion;

import android.animation.Animator;
import android.animation.TimeInterpolator;
import android.animation.ValueAnimator;
import android.os.Build;
import android.view.View;
import android.view.ViewGroup;
import android.view.animation.Animation;
import android.view.animation.Interpolator;
import android.view.animation.Transformation;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.forkgram.CustomUiConfig;
import org.telegram.ui.Components.CubicBezierInterpolator;
import org.telegram.ui.Components.LiveWallpaperRenderer;

/** Keep gesture tracking and synchronized custom curves intact. Never allocate curves per frame. */
public final class LumaMotion {
    private static final Interpolator STANDARD = MotionCurves::standard;
    private static final Interpolator ENTER = MotionCurves::enter;
    private static final Interpolator DECELERATE = MotionCurves::decelerate;
    private static final Interpolator QUICK_CURVE = MotionCurves::quick;
    private static final Interpolator SETTLE = MotionCurves::settle;
    private static final Interpolator SPRING_CURVE = MotionCurves::spring;
    private static final Interpolator ELASTIC = MotionCurves::elastic;
    private static final Interpolator EXIT = MotionCurves::exit;
    private static final Interpolator EXIT_SMOOTH = MotionCurves::exitSmooth;
    private static final Interpolator SYMMETRIC = MotionCurves::symmetric;

    private static final LumaMotion SMOOTH = new LumaMotion(STANDARD, ENTER, DECELERATE, SPRING_CURVE);
    private static final LumaMotion QUICK = new LumaMotion(DECELERATE, QUICK_CURVE, ENTER, ENTER);
    private static final LumaMotion SPRING = new LumaMotion(SETTLE, SETTLE, SETTLE, ELASTIC);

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

    /** Check at gesture start only. Android 6 and 7 lack ValueAnimator.areAnimatorsEnabled(). */
    public static boolean canAnimateInteraction() {
        return LiveWallpaperRenderer.areMotionAnimationsEnabled()
                && (Build.VERSION.SDK_INT >= 26 || AndroidUtilities.getAnimatorDurationScale() > 0f);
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

    private static int scaleDuration(int base, int min, int max) {
        float safeScale = MotionCurves.safeScale(CustomUiConfig.getUiAnimDurationScale());
        return Math.max(min, Math.min(max, Math.round(base * safeScale)));
    }

    /** Draw-time transforms keep presses, item animations and recycled view properties independent. */
    public static void cascadeChildren(ViewGroup container, int maxItems) {
        // A sheet's parent may still be invisible. The first draw starts the animation.
        if (container == null || !container.isAttachedToWindow() || maxItems <= 0 || !enabled()) return;
        // View animations, unlike ValueAnimator, don't apply the system duration scale.
        float systemScale = Build.VERSION.SDK_INT >= 33
                ? ValueAnimator.getDurationScale() : AndroidUtilities.getAnimatorDurationScale();
        if ((Float.isNaN(systemScale) || Float.isInfinite(systemScale)) || systemScale <= 0f) return;
        int style = CustomUiConfig.getMotionStyle();
        int transitionMs = Math.round(systemScale * MotionCurves.duration(style, true, CustomUiConfig.getUiAnimDurationScale()));
        if (transitionMs == 0) return;
        int rowMs = MotionCurves.cascadeDuration(transitionMs);
        Interpolator enter = forStyle(style).enter;
        float offset = AndroidUtilities.dp(style == MotionCurves.QUICK ? 4 : 8);
        int animated = 0;
        for (int i = 0; i < container.getChildCount() && animated < maxItems; i++) {
            View child = container.getChildAt(i);
            if (child.getVisibility() != View.VISIBLE || child.getAnimation() != null) continue;
            Animation entrance = new Animation() {
                @Override protected void applyTransformation(float progress, Transformation t) {
                    t.setAlpha(.6f + .4f * progress);
                    t.getMatrix().setTranslate(0f, offset * (1f - progress));
                }
            };
            entrance.setInterpolator(enter);
            entrance.setDuration(rowMs);
            entrance.setStartOffset(MotionCurves.cascadeDelay(animated++, transitionMs));
            child.startAnimation(entrance);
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
        if (original == CubicBezierInterpolator.EASE_IN) return EXIT;
        if (original == CubicBezierInterpolator.EASE_BOTH) return SYMMETRIC;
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
        return CustomUiConfig.getMotionStyle() == MotionCurves.QUICK ? DECELERATE : EXIT_SMOOTH;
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
        return style == MotionCurves.SPRING ? ELASTIC : style == MotionCurves.SMOOTH ? SPRING_CURVE : current().enter;
    }

    public static Interpolator sheetOpen(Interpolator stock) {
        if (!enabled()) return stock;
        int style = CustomUiConfig.getMotionStyle();
        return style == MotionCurves.SPRING ? SPRING_CURVE : current().enter;
    }

    public static Interpolator sheetClose(Interpolator stock) {
        if (!enabled()) return stock;
        return CustomUiConfig.getMotionStyle() == MotionCurves.QUICK ? DECELERATE : EXIT_SMOOTH;
    }

    public static Interpolator popupScale() {
        return tabSelect(ENTER);
    }

    public static Interpolator tabSelect(Interpolator stock) {
        return enabled() ? tabCurve(CustomUiConfig.getMotionStyle()) : stock;
    }

    static Interpolator tabCurve(int style) {
        return switch (MotionCurves.style(style)) {
            case MotionCurves.QUICK -> QUICK_CURVE;
            case MotionCurves.SPRING -> ELASTIC;
            default -> SPRING_CURVE;
        };
    }

    public static int tabDuration(int stockMs) {
        if (!enabled()) return stockMs;
        return MotionCurves.tabDuration(CustomUiConfig.getMotionStyle(), CustomUiConfig.getUiAnimDurationScale(), 1f);
    }

    public static long pagerScrollDuration(long stockMs) {
        if (!enabled()) return stockMs;
        int style = CustomUiConfig.getMotionStyle();
        int base = style == MotionCurves.QUICK ? 190 : style == MotionCurves.SPRING ? 330 : 285;
        return scaleDuration(base, 120, 390);
    }

    public static Interpolator pagerScrollInterpolator(Interpolator stock) {
        if (!enabled()) return stock;
        return CustomUiConfig.getMotionStyle() == MotionCurves.QUICK ? QUICK_CURVE : SETTLE;
    }

    public static TimeInterpolator listDefault(TimeInterpolator explicit) {
        return explicit == null && enabled() ? current().move : explicit;
    }

    public static void tune(Animator animator, boolean opening) {
        if (animator != null && enabled()) animator.setInterpolator(opening ? current().enter : current().move);
    }

    public static Interpolator list(Interpolator stock) {
        return t -> {
            Interpolator interp = enabled() ? current().move : stock;
            return interp != null ? interp.getInterpolation(t) : t;
        };
    }
}
