package org.telegram.lumamotion;

import android.view.View;

import androidx.dynamicanimation.animation.FloatValueHolder;
import androidx.dynamicanimation.animation.SpringAnimation;
import androidx.dynamicanimation.animation.SpringForce;

import org.telegram.messenger.R;
import org.telegram.messenger.forkgram.CustomUiConfig;

/** Own only the press spring. Velocity is preserved across rapid taps and release-on-scroll. */
public final class PressMotion implements View.OnAttachStateChangeListener {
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
            if ((Float.isNaN(scale) || Float.isInfinite(scale)) || scale <= 0.1f) return;
            float sx = initialX * scale;
            float sy = initialY * scale;
            if ((!Float.isNaN(sx) && !Float.isInfinite(sx)) && (!Float.isNaN(sy) && !Float.isInfinite(sy))) {
                view.setScaleX(sx);
                view.setScaleY(sy);
            }
        });
        spring.addEndListener((animation, canceled, value, velocity) -> {
            if (!canceled && !pressed) reset();
        });
        view.addOnAttachStateChangeListener(this);
    }

    public static void update(View view, boolean pressed) {
        if (view == null) return;
        Object tag = view.getTag(R.id.luma_press_motion);
        PressMotion motion = tag instanceof PressMotion ? (PressMotion) tag : null;
        if (!pressed && motion == null) return;
        float sizeDp = Math.max(view.getWidth(), view.getHeight()) / view.getResources().getDisplayMetrics().density;
        float target = MotionCurves.pressScale(CustomUiConfig.getEffectivePressScale(), sizeDp);
        if (target == 1f || !view.isAttachedToWindow() || !LumaMotion.canAnimateInteraction()) {
            if (motion != null) {
                motion.spring.cancel();
                motion.reset();
            }
            return;
        }
        if (motion == null) {
            float sx = view.getScaleX();
            float sy = view.getScaleY();
            if ((Float.isNaN(sx) || Float.isInfinite(sx)) || (Float.isNaN(sy) || Float.isInfinite(sy)) || sx == 0f || sy == 0f) return;
            motion = new PressMotion(view);
            view.setTag(R.id.luma_press_motion, motion);
        }
        if (motion.pressed != pressed) motion.animate(pressed, pressed ? target : 1f);
    }

    private void animate(boolean down, float target) {
        pressed = down;
        float from = initialX == 0f ? 1f : view.getScaleX() / initialX;
        if ((Float.isNaN(from) || Float.isInfinite(from)) || from <= 0f || (Float.isNaN(target) || Float.isInfinite(target)) || target <= 0.1f
                || (!down && !spring.isRunning() && Math.abs(from - 1f) < .001f)) {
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
        pressed = false;
        view.removeOnAttachStateChangeListener(this);
        view.setScaleX(initialX);
        view.setScaleY(initialY);
        view.setTag(R.id.luma_press_motion, null);
    }

    @Override public void onViewAttachedToWindow(View v) {}

    @Override public void onViewDetachedFromWindow(View v) {
        spring.cancel();
        reset();
    }
}
