package org.telegram.ui;

import android.annotation.SuppressLint;
import android.content.Context;
import android.view.InputDevice;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.accessibility.AccessibilityManager;

import androidx.dynamicanimation.animation.DynamicAnimation;
import androidx.dynamicanimation.animation.SpringAnimation;
import androidx.dynamicanimation.animation.SpringForce;

import org.telegram.lumamotion.LumaMotion;
import org.telegram.messenger.LocaleController;
import org.telegram.ui.Components.CustomUiDrawHelper;

import java.util.function.Function;
import java.util.function.IntConsumer;

/** Optional one-finger track switch on the title. Ordinary taps belong to the native TextView. */
final class MusicTitleSwipe implements View.OnTouchListener {
    private static final float MAX_PULL_DP = 24f;
    private static final float DETENT_DP = 2.5f;
    private static final float MIN_DRAG_ALPHA = 0.72f;
    private static final float MIN_DRAG_SCALE = 0.975f;

    private final Function<View, Object> owner;
    private final IntConsumer skip;
    private Object track;
    private float startRawX, startRawY;
    private final MusicDragIntent intent = new MusicDragIntent();
    private int width, threshold, slop;
    private boolean rtl, dragVisual, thresholdCrossed, rejected;
    private long downTime;
    private View activeView;
    private SpringAnimation settle;

    private final View.OnAttachStateChangeListener detachGuard = new View.OnAttachStateChangeListener() {
        @Override public void onViewAttachedToWindow(View v) {}
        @Override public void onViewDetachedFromWindow(View v) {
            releaseVisual(true);
        }
    };

    MusicTitleSwipe(Function<View, Object> owner, IntConsumer skip) {
        this.owner = owner;
        this.skip = skip;
    }

    void interrupt() {
        // An immediately resumed music screen must not accept the end of the old gesture.
        if (track != null) intent.reject();
        rejected = true;
        releaseVisual(true);
    }

    private static boolean exploring(View v) {
        AccessibilityManager a = (AccessibilityManager) v.getContext().getSystemService(Context.ACCESSIBILITY_SERVICE);
        return a != null && a.isTouchExplorationEnabled();
    }

    private void attachVisual(View v) {
        if (activeView == v) return;
        releaseVisual(true);
        activeView = v;
        v.addOnAttachStateChangeListener(detachGuard);
    }

    private void releaseVisual(boolean immediate) {
        if (settle != null) {
            settle.cancel();
            settle = null;
        }
        View v = activeView;
        if (v != null) {
            v.removeOnAttachStateChangeListener(detachGuard);
            if (immediate) {
                v.setTranslationX(0f);
                v.setAlpha(1f);
                v.setScaleX(1f);
                v.setScaleY(1f);
                if (v instanceof MusicTextStack stack) stack.setSwipeCue(0f, false);
            }
            activeView = null;
        }
        dragVisual = false;
        thresholdCrossed = false;
    }

    private static float dragAlpha(float progress) {
        // Keep the title razor sharp during tiny drags, then soften gracefully near commitment.
        float p = Math.max(0f, Math.min(1f, progress));
        float eased = p * p * (1.8f - 0.8f * p);
        return 1f - (1f - MIN_DRAG_ALPHA) * eased;
    }

    private void settleBack(View v, int skipDirection) {
        if (settle != null) {
            settle.cancel();
            settle = null;
        }
        float current = v.getTranslationX();
        boolean animate = LumaMotion.canAnimateInteraction() && v.isAttachedToWindow()
                && !Float.isNaN(current) && !Float.isInfinite(current) && Math.abs(current) > 0.5f;
        if (!animate) {
            releaseVisual(true);
            return;
        }
        attachVisual(v);
        SpringAnimation anim = new SpringAnimation(v, DynamicAnimation.TRANSLATION_X, 0f);
        SpringForce force = anim.getSpring();
        force.setStiffness(skipDirection != 0 ? 440f : 380f);
        force.setDampingRatio(skipDirection != 0 ? 0.68f : 0.76f);
        final float maxPull = MAX_PULL_DP * v.getResources().getDisplayMetrics().density;
        final float startAbs = Math.max(1f, Math.abs(current));
        final float startSign = current >= 0f ? 1f : -1f;
        final float startCue = v instanceof MusicTextStack stack ? Math.abs(stack.swipeCue()) : 0f;
        final boolean armedAtRelease = skipDirection != 0;
        anim.addUpdateListener((animation, value, velocity) -> {
            if (Float.isNaN(value) || Float.isInfinite(value)) return;
            float progress = maxPull > 0f ? Math.min(1f, Math.abs(value) / maxPull) : 0f;
            float scale = 1f - (1f - MIN_DRAG_SCALE) * progress;
            v.setAlpha(dragAlpha(progress));
            v.setScaleX(scale);
            v.setScaleY(scale);
            if (v instanceof MusicTextStack stack) {
                float cueRatio = Math.max(0f, Math.min(1f, (value * startSign) / startAbs));
                float cue = startCue * cueRatio;
                stack.setSwipeCue(startSign * cue, armedAtRelease && cue > 0.25f);
            }
        });
        anim.addEndListener((animation, canceled, value, velocity) -> {
            if (settle == animation) {
                settle = null;
                if (!canceled) {
                    v.setTranslationX(0f);
                    v.setAlpha(1f);
                    v.setScaleX(1f);
                    v.setScaleY(1f);
                    if (v instanceof MusicTextStack stack) stack.setSwipeCue(0f, false);
                    if (activeView == v) {
                        v.removeOnAttachStateChangeListener(detachGuard);
                        activeView = null;
                    }
                }
            }
        });
        if (skipDirection != 0) {
            // Subtle velocity impulse reinforces the horizontal track transition.
            anim.setStartVelocity(current * 2.4f);
        }
        settle = anim;
        anim.start();
    }

    private void applyPull(View v, float dx, boolean armed) {
        if (Float.isNaN(dx) || Float.isInfinite(dx)) return;
        float density = v.getResources().getDisplayMetrics().density;
        float maxPull = MAX_PULL_DP * density;
        float absDx = Math.abs(dx);
        float pulled = maxPull * (1f - 1f / (1f + absDx / (maxPull * 2.2f)));
        if (armed) pulled += DETENT_DP * density;
        float tx = dx < 0f ? -pulled : pulled;
        float progress = Math.min(1f, absDx / Math.max(1f, threshold));
        float scale = 1f - (1f - MIN_DRAG_SCALE) * progress;
        v.setTranslationX(tx);
        v.setAlpha(dragAlpha(progress));
        v.setScaleX(scale);
        v.setScaleY(scale);
        if (v instanceof MusicTextStack stack) {
            stack.setSwipeCue(dx < 0f ? -progress : progress, armed);
        }
    }

    @SuppressLint("ClickableViewAccessibility") // Only a drag is consumed. TextView handles taps/performClick.
    @Override public boolean onTouch(View v, MotionEvent e) {
        int action = e.getActionMasked();
        if (action == MotionEvent.ACTION_DOWN) {
            releaseVisual(true);
            track = null;
            if (!v.isClickable() || !e.isFromSource(InputDevice.SOURCE_TOUCHSCREEN)
                    || e.getToolType(0) != MotionEvent.TOOL_TYPE_FINGER || exploring(v)) return false;
            track = owner.apply(v);
            if (track == null) return false;
            startRawX = e.getRawX();
            startRawY = e.getRawY();
            downTime = e.getDownTime();
            width = v.getWidth();
            // Telegram opts out of Android RTL mirroring and resolves direction per app language.
            rtl = LocaleController.isRTL;
            slop = ViewConfiguration.get(v.getContext()).getScaledTouchSlop();
            threshold = Math.max(3 * slop, Math.round(36f * v.getResources().getDisplayMetrics().density));
            intent.begin(slop, threshold);
            thresholdCrossed = false;
            dragVisual = false;
            rejected = false;
            return false;
        }
        if (track == null) return false;
        if (action == MotionEvent.ACTION_CANCEL) {
            track = null;
            rejected = true;
            settleBack(v, 0);
            return false; // Let the title reset its own native press state.
        }
        if (action == MotionEvent.ACTION_POINTER_DOWN || action == MotionEvent.ACTION_POINTER_UP
                || e.getPointerCount() != 1 || e.getDownTime() != downTime) {
            intent.reject();
            rejected = true;
            if (dragVisual) {
                dragVisual = false;
                settleBack(v, 0);
            }
        }
        final float dx = e.getRawX() - startRawX, dy = e.getRawY() - startRawY;
        if (intent.observe(dx, dy)) {
            MotionEvent cancel = MotionEvent.obtain(e);
            try {
                cancel.setAction(MotionEvent.ACTION_CANCEL);
                v.onTouchEvent(cancel); // Cancel the normal click without re-entering this listener.
            } finally {
                cancel.recycle();
            }
        }
        if (action == MotionEvent.ACTION_MOVE && intent.moved() && !rejected
                && !Float.isNaN(dx) && !Float.isInfinite(dx) && !Float.isNaN(dy) && !Float.isInfinite(dy)) {
            float absX = Math.abs(dx), absY = Math.abs(dy);
            if (!rejected && absX >= threshold && absX >= 2f * absY && !thresholdCrossed
                    && v.isClickable() && !exploring(v) && track == owner.apply(v)) {
                thresholdCrossed = true;
                CustomUiDrawHelper.performHaptic(v, false);
            } else if (absX < threshold * 0.78f) {
                thresholdCrossed = false;
            }
            if (absY > slop && absY >= absX) {
                rejected = true;
                if (dragVisual) {
                    dragVisual = false;
                    settleBack(v, 0);
                }
            } else if (absX > absY * 1.15f && e.getPointerCount() == 1 && LumaMotion.canAnimateInteraction()) {
                attachVisual(v);
                dragVisual = true;
                applyPull(v, dx, !rejected && thresholdCrossed);
            } else if (dragVisual && absY > absX) {
                dragVisual = false;
                settleBack(v, 0);
            }
        }
        if (action == MotionEvent.ACTION_UP) {
            Object pressed = track;
            track = null;
            int direction = intent.direction(dx, dy, rtl);
            boolean canSkip = !rejected && direction != 0
                    && v.isClickable() && v.getWidth() == width && LocaleController.isRTL == rtl
                    && !exploring(v) && pressed == owner.apply(v);
            boolean buzzed = thresholdCrossed;
            dragVisual = false;
            thresholdCrossed = false;
            rejected = false;
            settleBack(v, canSkip ? direction : 0);
            if (canSkip) {
                if (!buzzed) CustomUiDrawHelper.performHaptic(v, false);
                skip.accept(direction);
            }
        }
        return intent.moved();
    }
}
