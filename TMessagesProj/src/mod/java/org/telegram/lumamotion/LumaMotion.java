package org.telegram.lumamotion;

import android.animation.Animator;
import android.animation.TimeInterpolator;
import android.view.animation.Interpolator;

import org.telegram.messenger.forkgram.CustomUiConfig;
import org.telegram.ui.Components.CubicBezierInterpolator;
import org.telegram.ui.Components.LiveWallpaperRenderer;

/** Shared UI transitions. Bespoke curves (keyboard, gesture tracking, etc.) retain their timing. */
public final class LumaMotion {
    private LumaMotion() {}

    private static boolean enabled() {
        return CustomUiConfig.useLumaMotion() && LiveWallpaperRenderer.areMotionAnimationsEnabled();
    }

    public static Interpolator replacement(CubicBezierInterpolator original) {
        if (!enabled()) return null;
        if (original == CubicBezierInterpolator.DEFAULT) return MotionCurves::standard;
        if (original == CubicBezierInterpolator.EASE_OUT) return MotionCurves::decelerate;
        if (original == CubicBezierInterpolator.EASE_OUT_QUINT) return MotionCurves::enter;
        if (original == CubicBezierInterpolator.EASE_IN) return MotionCurves::exit;
        if (original == CubicBezierInterpolator.EASE_BOTH) return MotionCurves::symmetric;
        if (original == CubicBezierInterpolator.EASE_OUT_BACK) return MotionCurves::spring;
        return null;
    }

    public static float screenDuration(float stock, boolean open) {
        if (!enabled()) return stock;
        return Math.min(300f, (open ? 235f : 190f) * CustomUiConfig.getUiAnimDurationScale());
    }

    public static Interpolator transition(Interpolator stock, boolean opening) {
        if (!enabled()) return stock;
        return opening ? MotionCurves::enter : MotionCurves::standard;
    }

    /** Respect explicit interpolators on synchronized list animations. */
    public static TimeInterpolator listDefault(TimeInterpolator explicit) {
        return explicit == null && enabled() ? MotionCurves::standard : explicit;
    }

    /** Leave framework defaults untouched when the switch is off. */
    public static void tune(Animator animator, boolean opening) {
        if (enabled()) animator.setInterpolator(opening ? MotionCurves::enter : MotionCurves::standard);
    }

    public static Interpolator list(Interpolator stock) {
        return t -> enabled() ? MotionCurves.standard(t) : stock.getInterpolation(t);
    }
}
