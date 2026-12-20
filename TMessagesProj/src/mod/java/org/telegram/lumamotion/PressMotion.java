package org.telegram.lumamotion;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ValueAnimator;
import android.view.View;

import org.telegram.messenger.R;
import org.telegram.messenger.forkgram.CustomUiConfig;
import org.telegram.ui.Components.CubicBezierInterpolator;
import org.telegram.ui.Components.LiveWallpaperRenderer;

/** Own only the press animation. Never cancel a simultaneous view fade or translation. */
public final class PressMotion extends AnimatorListenerAdapter {
    private final View view;
    private final float initialX, initialY;
    private final ValueAnimator animator = new ValueAnimator();
    private boolean pressed;

    private PressMotion(View view) {
        this.view = view;
        initialX = view.getScaleX();
        initialY = view.getScaleY();
        animator.addUpdateListener(a -> {
            float scale = (float) a.getAnimatedValue();
            view.setScaleX(initialX * scale);
            view.setScaleY(initialY * scale);
        });
    }

    public static void update(View view, boolean pressed) {
        PressMotion motion = (PressMotion) view.getTag(R.id.luma_press_motion);
        if (!pressed && motion == null) return;
        float target = CustomUiConfig.getEffectivePressScale();
        if (target == 1f || !LiveWallpaperRenderer.areMotionAnimationsEnabled()) {
            if (motion != null) {
                motion.animator.cancel();
                motion.reset();
            }
            return;
        }
        if (motion == null) {
            if (view.getScaleX() == 0 || view.getScaleY() == 0) return;
            motion = new PressMotion(view);
            view.setTag(R.id.luma_press_motion, motion);
        }
        if (motion.pressed != pressed) motion.animate(pressed, pressed ? target : 1f);
    }

    private void animate(boolean down, float target) {
        // A release can arrive before the first frame of the press has been drawn.
        animator.removeListener(this);
        animator.cancel();
        pressed = down;
        animator.addListener(this);
        float from = initialX == 0f ? 1f : view.getScaleX() / initialX;
        if (!Float.isFinite(from) || (!down && Math.abs(from - 1f) < .001f)) {
            reset();
            return;
        }
        float speed = CustomUiConfig.getUiAnimDurationScale();
        boolean bounce = CustomUiConfig.getPressBounceLevel() >= CustomUiConfig.BOUNCE_SNAPPY;
        if (CustomUiConfig.useLumaMotion()) {
            int style = CustomUiConfig.getMotionStyle();
            LumaMotion curves = LumaMotion.forStyle(style);
            int duration = MotionCurves.duration(style, true, speed);
            float travel = Math.abs(1f - from) / Math.max(0.01f, Math.abs(1f - CustomUiConfig.getEffectivePressScale()));
            animator.setDuration(down
                    ? Math.max(42, Math.min(72, duration / 4))
                    : MotionCurves.scaledDuration(style, true, travel, speed));
            animator.setInterpolator(down ? curves.slowDown : bounce || style == MotionCurves.SPRING
                    ? curves.bounce : curves.enter);
        } else {
            int release = CustomUiConfig.getPressBounceLevel() == CustomUiConfig.BOUNCE_ELASTIC ? 260 : 190;
            animator.setDuration(Math.round((down ? 95 : release) * speed));
            animator.setInterpolator(down ? CubicBezierInterpolator.EASE_OUT
                    : bounce ? CubicBezierInterpolator.EASE_OUT_BACK : CubicBezierInterpolator.EASE_OUT_QUINT);
        }
        animator.setFloatValues(from, target);
        animator.start();
    }

    @Override public void onAnimationEnd(Animator animation) {
        if (!pressed) reset();
    }

    private void reset() {
        view.setScaleX(initialX);
        view.setScaleY(initialY);
        view.setTag(R.id.luma_press_motion, null);
    }
}
