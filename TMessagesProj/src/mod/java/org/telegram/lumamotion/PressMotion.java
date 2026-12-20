package org.telegram.lumamotion;

import android.view.View;

import androidx.dynamicanimation.animation.FloatValueHolder;
import androidx.dynamicanimation.animation.SpringAnimation;
import androidx.dynamicanimation.animation.SpringForce;

import org.telegram.messenger.R;
import org.telegram.messenger.forkgram.CustomUiConfig;
import org.telegram.ui.Components.LiveWallpaperRenderer;

/** Own only the press spring. Velocity is preserved across rapid taps and release-on-scroll. */
public final class PressMotion {
    private static final float SCALE_PRECISION = 1000f;

    private final View view;
    private final float initialX, initialY;
    private final FloatValueHolder holder = new FloatValueHolder(SCALE_PRECISION);
    private final SpringAnimation spring;
    private boolean pressed;

    private PressMotion(View view) {
        this.view = view;
        initialX = view.getScaleX();
        initialY = view.getScaleY();
        spring = new SpringAnimation(holder);
        spring.setSpring(new SpringForce(SCALE_PRECISION));
        spring.addUpdateListener((animation, value, velocity) -> {
            float scale = value / SCALE_PRECISION;
            if (!Float.isFinite(scale) || scale <= 0.1f) return;
            view.setScaleX(initialX * scale);
            view.setScaleY(initialY * scale);
        });
        spring.addEndListener((animation, canceled, value, velocity) -> {
            if (!canceled && !pressed) reset();
        });
    }

    public static void update(View view, boolean pressed) {
        PressMotion motion = (PressMotion) view.getTag(R.id.luma_press_motion);
        if (!pressed && motion == null) return;
        float target = CustomUiConfig.getEffectivePressScale();
        if (target == 1f || !LiveWallpaperRenderer.areMotionAnimationsEnabled()) {
            if (motion != null) {
                motion.spring.cancel();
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
        pressed = down;
        float from = initialX == 0f ? 1f : view.getScaleX() / initialX;
        if (!Float.isFinite(from) || (!down && !spring.isRunning() && Math.abs(from - 1f) < .001f)) {
            spring.cancel();
            reset();
            return;
        }
        float speed = CustomUiConfig.getUiAnimDurationScale();
        int style = CustomUiConfig.useLumaMotion() ? CustomUiConfig.getMotionStyle() : MotionCurves.SMOOTH;
        boolean bounce = CustomUiConfig.getPressBounceLevel() >= CustomUiConfig.BOUNCE_SNAPPY;
        SpringForce force = spring.getSpring();
        if (down) {
            force.setStiffness(Math.min(1800f, LumaSpring.stiffness(MotionCurves.QUICK, speed) * 1.45f));
            force.setDampingRatio(0.88f);
        } else {
            force.setStiffness(LumaSpring.stiffness(style, speed));
            float damping = LumaSpring.dampingRatio(style);
            if (bounce) damping = Math.min(damping, 0.56f);
            force.setDampingRatio(damping);
        }
        if (!spring.isRunning()) holder.setValue(from * SCALE_PRECISION);
        spring.animateToFinalPosition(target * SCALE_PRECISION);
    }

    private void reset() {
        view.setScaleX(initialX);
        view.setScaleY(initialY);
        view.setTag(R.id.luma_press_motion, null);
    }
}
