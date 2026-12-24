package org.telegram.ui.Components;

import static org.telegram.messenger.AndroidUtilities.dp;
import static org.telegram.messenger.AndroidUtilities.dpf2;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.os.Build;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;

import androidx.annotation.NonNull;
import androidx.core.graphics.ColorUtils;

import org.telegram.messenger.LocaleController;
import org.telegram.messenger.SharedConfig;
import org.telegram.messenger.Utilities;
import org.telegram.ui.ActionBar.Theme;

/**
 * Native Telegram themed stepped slider with touch-intercept protection so dragging
 * never conflicts with fragment back-swipe gestures.
 */
public class GlassBlurHelper {

    public interface OnStepListener {
        void onStepChanged(int step);
    }

    public static class GlassSteppedSlider extends View {

        private final int maxStep;
        private final int minimum;
        private final int maximum;
        private final int interval;
        private int currentStep;
        private int currentValue;
        private float animatedStep;
        private float pressFactor;
        private final int touchSlop;
        private float downX, downY;
        private int pointerId = MotionEvent.INVALID_POINTER_ID;
        private boolean dragging;
        private final OnStepListener listener;
        private Utilities.Callback<Boolean> touchStateListener;
        private int accentColor;
        private int controlSurface, controlNeutral;

        private ValueAnimator slideAnim;
        private ValueAnimator pressAnim;

        private final Paint trackBgPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint activeFillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint dotPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint thumbHaloPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint thumbOuterPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint thumbInnerPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint focusPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF rect = new RectF();
        private final RectF fillRect = new RectF();

        public GlassSteppedSlider(Context context, int maxStep, int initialStep, OnStepListener listener) {
            this(context, 0, maxStep, 1, initialStep, listener, true);
        }

        /** Report values in the units shown by the editor, including a shorter last interval. */
        public GlassSteppedSlider(Context context, int min, int max, int step, int value, OnStepListener listener) {
            this(context, min, max, step, value, listener, false);
        }

        private GlassSteppedSlider(Context context, int min, int max, int step, int value, OnStepListener listener, boolean normalized) {
            super(context);
            touchSlop = ViewConfiguration.get(context).getScaledTouchSlop();
            minimum = min;
            maximum = Math.max(min + 1, max);
            interval = Math.max(1, step);
            maxStep = (maximum - minimum + interval - 1) / interval;
            currentValue = Math.max(minimum, Math.min(maximum, value));
            currentStep = stepForValue(currentValue);
            this.animatedStep = positionForValue(currentValue);
            this.listener = listener;
            setFocusable(true);
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) setDefaultFocusHighlightEnabled(false);
            focusPaint.setStyle(Paint.Style.STROKE);
            focusPaint.setStrokeWidth(dpf2(2));
            setAccessibilityDelegate(new FloatSeekBarAccessibilityDelegate(true) {
                @Override
                protected float getProgress() {
                    return normalized ? currentStep / (float) maxStep : currentValue;
                }

                @Override
                protected float getMinValue() {
                    return normalized ? 0f : minimum;
                }

                @Override
                protected float getMaxValue() {
                    return normalized ? 1f : maximum;
                }

                @Override
                protected void setProgress(float progress) {
                    changeStep(normalized ? Math.round(progress * maxStep) : stepForValue(progress));
                }

                @Override
                protected void doScroll(View host, boolean backward) {
                    changeAdjacentStep(backward);
                }
            });
            accentColor = Theme.getColor(Theme.key_featuredStickers_addButton);
            setLightMode(!Theme.isCurrentThemeDark());
        }

        private float positionForValue(float value) {
            return SliderStepPosition.position(minimum, maximum, interval, value);
        }

        private int stepForValue(float value) {
            return Math.round(positionForValue(value));
        }

        private boolean changeAdjacentStep(boolean backward) {
            return changeStep(SliderStepPosition.adjacent(positionForValue(currentValue), backward));
        }

        private int valueForStep(int step) {
            return Math.min(maximum, minimum + step * interval);
        }

        public void setOnTouchStateListener(Utilities.Callback<Boolean> cb) {
            touchStateListener = cb;
        }

        public void setLightMode(boolean light) {
            setSurfaceColors(accentColor, Theme.getColor(Theme.key_windowBackgroundWhite),
                    Theme.getColor(Theme.key_windowBackgroundWhiteGrayText4), light);
        }

        /** Repaint the track in its actual host surface; never changes the draft value or fires a listener. */
        public void setSurfaceColors(int accent, int surface, int neutral, boolean light) {
            controlSurface = surface;
            controlNeutral = neutral;
            trackBgPaint.setColor(ColorUtils.setAlphaComponent(neutral, light ? 58 : 78));
            thumbInnerPaint.setColor(surface);
            setAccentColor(accent);
        }

        public void setAccentColor(int color) {
            accentColor = color;
            int fill = CustomUiDrawHelper.ensureContrast(color, controlSurface, 3);
            thumbOuterPaint.setColor(fill);
            activeFillPaint.setColor(fill);
            focusPaint.setColor(CustomUiDrawHelper.readableText(fill, controlSurface));
            invalidate();
        }

        public void setStep(int step, boolean animated) {
            int clamped = Math.max(0, Math.min(maxStep, step));
            currentValue = valueForStep(clamped);
            if (clamped == currentStep && Math.abs(animatedStep - clamped) < 0.001f) {
                return;
            }
            currentStep = clamped;
            if (slideAnim != null) {
                slideAnim.cancel();
            }
            if (animated && SharedConfig.animationsEnabled()) {
                slideAnim = ValueAnimator.ofFloat(animatedStep, currentStep);
                slideAnim.setDuration(200);
                slideAnim.setInterpolator(CubicBezierInterpolator.EASE_OUT_QUINT);
                slideAnim.addUpdateListener(a -> {
                    animatedStep = (float) a.getAnimatedValue();
                    invalidate();
                });
                slideAnim.start();
            } else {
                animatedStep = currentStep;
                invalidate();
            }
        }

        private void animatePress(boolean pressed) {
            if (pressAnim != null) {
                pressAnim.cancel();
            }
            if (!SharedConfig.animationsEnabled()) {
                pressFactor = pressed ? 1 : 0;
                invalidate();
                return;
            }
            pressAnim = ValueAnimator.ofFloat(pressFactor, pressed ? 1f : 0f);
            pressAnim.setDuration(pressed ? 110 : 200);
            pressAnim.setInterpolator(CubicBezierInterpolator.EASE_OUT);
            pressAnim.addUpdateListener(a -> {
                pressFactor = (float) a.getAnimatedValue();
                invalidate();
            });
            pressAnim.start();
        }

        private float getDotX(float step) {
            float pad = dp(17);
            float usable = Math.max(1f, getWidth() - pad * 2f);
            return pad + usable * (LocaleController.isRTL ? maxStep - step : step) / maxStep;
        }

        private void updateFromTouch(float x) {
            float pad = dp(17);
            float usable = Math.max(1f, getWidth() - pad * 2f);
            float ratio = Math.max(0f, Math.min(1f, (x - pad) / usable));
            if (changeStep(Math.round((LocaleController.isRTL ? 1f - ratio : ratio) * maxStep))) {
                CustomUiDrawHelper.performHaptic(this, false);
            }
        }

        private boolean changeStep(int step) {
            int next = Math.max(0, Math.min(maxStep, step));
            if (valueForStep(next) == currentValue || !isEnabled()) return false;
            setStep(next, !dragging);
            if (listener != null) listener.onStepChanged(currentValue);
            return true;
        }

        @Override
        public boolean onKeyDown(int keyCode, KeyEvent event) {
            int delta = LocaleController.isRTL ? -1 : 1;
            if (keyCode == KeyEvent.KEYCODE_DPAD_LEFT) return changeAdjacentStep(delta > 0);
            if (keyCode == KeyEvent.KEYCODE_DPAD_RIGHT) return changeAdjacentStep(delta < 0);
            if (keyCode == KeyEvent.KEYCODE_MOVE_HOME) return changeStep(0);
            if (keyCode == KeyEvent.KEYCODE_MOVE_END) return changeStep(maxStep);
            return super.onKeyDown(keyCode, event);
        }

        @Override
        public boolean onTouchEvent(MotionEvent event) {
            int action = event.getActionMasked();
            if (action == MotionEvent.ACTION_DOWN && isEnabled()) {
                if (pointerId != MotionEvent.INVALID_POINTER_ID) finishTouch(true);
                pointerId = event.getPointerId(0);
                downX = event.getX();
                downY = event.getY();
                // Block fragment back swipes, but let a vertical scroll intercept this touch.
                if (touchStateListener != null) touchStateListener.run(true);
                return true;
            }
            if (pointerId == MotionEvent.INVALID_POINTER_ID) return false;
            int index = event.findPointerIndex(pointerId);
            if (!isEnabled() || index < 0 || action == MotionEvent.ACTION_CANCEL
                    || (action == MotionEvent.ACTION_POINTER_UP && index == event.getActionIndex())) {
                finishTouch(true);
                return true;
            }
            if (action != MotionEvent.ACTION_MOVE && action != MotionEvent.ACTION_UP) return true;

            float x = event.getX(index);
            if (!dragging) {
                float dx = Math.abs(x - downX);
                float dy = Math.abs(event.getY(index) - downY);
                if (dy > touchSlop && dy >= dx) {
                    finishTouch(true);
                    return true;
                }
                if (dx > touchSlop) {
                    dragging = true;
                    if (getParent() != null) getParent().requestDisallowInterceptTouchEvent(true);
                    animatePress(true);
                }
            }
            // A tap commits once on release. No preference write on DOWN or vertical scroll.
            if (dragging || action == MotionEvent.ACTION_UP) updateFromTouch(x);
            if (action == MotionEvent.ACTION_UP) finishTouch(false);
            return true;
        }

        // Staged controls can drop an unconfirmed MOVE before the host ends its gesture.
        protected void onTouchInterrupted() {}

        private void finishTouch(boolean interrupted) {
            if (pointerId == MotionEvent.INVALID_POINTER_ID) return;
            pointerId = MotionEvent.INVALID_POINTER_ID;
            if (dragging) {
                dragging = false;
                if (getParent() != null) getParent().requestDisallowInterceptTouchEvent(false);
                animatePress(false);
            }
            if (interrupted) onTouchInterrupted();
            if (touchStateListener != null) touchStateListener.run(false);
        }

        @Override
        public void onCancelPendingInputEvents() {
            super.onCancelPendingInputEvents();
            finishTouch(true);
        }

        @Override
        public void onWindowFocusChanged(boolean hasWindowFocus) {
            super.onWindowFocusChanged(hasWindowFocus);
            if (!hasWindowFocus) finishTouch(true);
        }

        @Override
        public void setEnabled(boolean enabled) {
            super.setEnabled(enabled);
            if (!enabled) finishTouch(true);
        }

        @Override
        protected void onDetachedFromWindow() {
            finishTouch(true);
            if (slideAnim != null) slideAnim.cancel();
            if (pressAnim != null) pressAnim.cancel();
            animatedStep = positionForValue(currentValue);
            pressFactor = 0;
            super.onDetachedFromWindow();
        }

        @Override
        protected void drawableStateChanged() {
            super.drawableStateChanged();
            invalidate();
        }

        @Override
        protected void onDraw(@NonNull Canvas canvas) {
            float w = getWidth();
            float h = getHeight();
            if (w <= 0 || h <= 0) {
                return;
            }
            if (isEnabled() && isFocused() && hasWindowFocus() && !isInTouchMode()) {
                float inset = dpf2(2);
                canvas.drawRoundRect(inset, inset, w - inset, h - inset, dpf2(12), dpf2(12), focusPaint);
            }
            float thumbX = getDotX(animatedStep);
            float cy = h * 0.5f;
            float radius = dpf2(3.5f);
            float start = getDotX(0);
            float end = getDotX(maxStep);
            rect.set(Math.min(start, end) - radius, cy - radius, Math.max(start, end) + radius, cy + radius);
            canvas.drawRoundRect(rect, radius, radius, trackBgPaint);
            fillRect.set(Math.min(start, thumbX) - radius, cy - radius, Math.max(start, thumbX) + radius, cy + radius);
            canvas.drawRoundRect(fillRect, radius, radius, activeFillPaint);

            if (Math.abs(end - start) / maxStep >= dp(14)) {
                int idle = controlNeutral;
                int active = CustomUiDrawHelper.contrastText(activeFillPaint.getColor());
                for (int i = 0; i <= maxStep; i++) {
                    if (Math.abs(i - animatedStep) > 0.35f) {
                        dotPaint.setColor(ColorUtils.setAlphaComponent(i < animatedStep ? active : idle, 158));
                        canvas.drawCircle(getDotX(i), cy, dpf2(1.6f), dotPaint);
                    }
                }
            }

            float outerRadius = dpf2(10.5f + pressFactor);
            thumbHaloPaint.setColor(ColorUtils.setAlphaComponent(activeFillPaint.getColor(),
                    Math.round(24 + 32 * pressFactor)));
            canvas.drawCircle(thumbX, cy, dpf2(14 + 2.5f * pressFactor), thumbHaloPaint);
            canvas.drawCircle(thumbX, cy, outerRadius, thumbOuterPaint);
            canvas.drawCircle(thumbX, cy, outerRadius - dpf2(3), thumbInnerPaint);
        }
    }
}
