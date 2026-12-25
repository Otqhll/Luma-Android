package org.telegram.ui.Components;

import static org.telegram.messenger.AndroidUtilities.dp;
import static org.telegram.messenger.AndroidUtilities.dpf2;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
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
        private int activeFillColor, disabledFillColor;
        private int controlSurface, controlNeutral;
        private int trackBaseAlpha, disabledTrackAlpha;
        private int activeDotColor, idleDotColor;
        private int disabledActiveDotColor, disabledIdleDotColor;
        private int enabledRimColor, disabledRimColor;
        private boolean lightSurface;

        private ValueAnimator slideAnim;
        private ValueAnimator pressAnim;

        private final Paint trackBgPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint trackStrokePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint activeFillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint trackSnapGlowPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RadialGradient trackSnapGlow = new RadialGradient(0f, 0f, 1f,
                new int[]{0xFFFFFFFF, 0x70FFFFFF, 0x00FFFFFF},
                new float[]{0f, 0.46f, 1f}, Shader.TileMode.CLAMP);
        private final Matrix snapGlowMatrix = new Matrix();
        private final Paint dotPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint thumbShadowPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint thumbHaloPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint thumbOuterPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint thumbRimPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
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
            trackStrokePaint.setStyle(Paint.Style.STROKE);
            trackSnapGlowPaint.setColor(Color.WHITE);
            trackSnapGlowPaint.setShader(trackSnapGlow);
            thumbRimPaint.setStyle(Paint.Style.STROKE);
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
            lightSurface = light;
            trackBaseAlpha = light ? 62 : 82;
            disabledTrackAlpha = Math.round(trackBaseAlpha * 0.56f);
            trackBgPaint.setColor(ColorUtils.setAlphaComponent(neutral, trackBaseAlpha));
            trackStrokePaint.setColor(ColorUtils.setAlphaComponent(light ? Color.BLACK : Color.WHITE, light ? 20 : 28));
            idleDotColor = ColorUtils.setAlphaComponent(neutral, 158);
            disabledIdleDotColor = ColorUtils.setAlphaComponent(neutral, 108);
            thumbShadowPaint.setColor(light ? 0x26000000 : 0x48000000);
            enabledRimColor = ColorUtils.setAlphaComponent(Color.WHITE, light ? 116 : 92);
            disabledRimColor = ColorUtils.setAlphaComponent(light ? Color.BLACK : Color.WHITE, light ? 24 : 30);
            thumbRimPaint.setColor(enabledRimColor);
            thumbInnerPaint.setColor(surface);
            setAccentColor(accent);
        }

        public void setAccentColor(int color) {
            accentColor = color;
            activeFillColor = CustomUiDrawHelper.ensureContrast(color, controlSurface, 3);
            int surfaceOpaque = ColorUtils.setAlphaComponent(controlSurface, 255);
            int disabledTint = ColorUtils.blendARGB(ColorUtils.setAlphaComponent(controlNeutral, 255), activeFillColor, 0.28f);
            disabledFillColor = ColorUtils.blendARGB(surfaceOpaque, disabledTint, 0.58f);
            thumbOuterPaint.setColor(activeFillColor);
            activeFillPaint.setColor(activeFillColor);
            thumbHaloPaint.setColor(activeFillColor);
            activeDotColor = ColorUtils.setAlphaComponent(CustomUiDrawHelper.contrastText(activeFillColor), 158);
            disabledActiveDotColor = ColorUtils.setAlphaComponent(CustomUiDrawHelper.contrastText(disabledFillColor), 116);
            focusPaint.setColor(CustomUiDrawHelper.readableText(activeFillColor, controlSurface));
            invalidate();
        }

        public void setStep(int step, boolean animated) {
            int clamped = Math.max(0, Math.min(maxStep, step));
            currentValue = valueForStep(clamped);
            if (clamped == currentStep && Math.abs(animatedStep - clamped) < 0.001f) {
                return;
            }
            currentStep = clamped;
            if (animated && SharedConfig.animationsEnabled()) {
                if (slideAnim == null) {
                    slideAnim = new ValueAnimator();
                    slideAnim.setDuration(200);
                    slideAnim.setInterpolator(CubicBezierInterpolator.EASE_OUT_QUINT);
                    slideAnim.addUpdateListener(a -> {
                        animatedStep = (float) a.getAnimatedValue();
                        invalidate();
                    });
                } else {
                    slideAnim.cancel();
                }
                slideAnim.setFloatValues(animatedStep, currentStep);
                slideAnim.start();
            } else {
                if (slideAnim != null) slideAnim.cancel();
                animatedStep = currentStep;
                invalidate();
            }
        }

        private void animatePress(boolean pressed) {
            if (!SharedConfig.animationsEnabled()) {
                if (pressAnim != null) pressAnim.cancel();
                pressFactor = pressed ? 1f : 0f;
                invalidate();
                return;
            }
            if (pressAnim == null) {
                pressAnim = new ValueAnimator();
                pressAnim.setInterpolator(CubicBezierInterpolator.EASE_OUT);
                pressAnim.addUpdateListener(a -> {
                    pressFactor = (float) a.getAnimatedValue();
                    invalidate();
                });
            } else {
                pressAnim.cancel();
            }
            pressAnim.setDuration(pressed ? 110 : 200);
            pressAnim.setFloatValues(pressFactor, pressed ? 1f : 0f);
            pressAnim.start();
        }

        private float trackPad(float width) {
            return Math.min(width * 0.5f, dpf2(17f));
        }

        private void updateFromTouch(float x) {
            float pad = trackPad(getWidth());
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
            if (!enabled) {
                finishTouch(true);
                if (pressAnim != null) pressAnim.cancel();
                pressFactor = 0f;
            }
            invalidate();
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
            boolean enabled = isEnabled();
            if (enabled && isFocused() && hasWindowFocus() && !isInTouchMode()) {
                float inset = dpf2(2);
                canvas.drawRoundRect(inset, inset, w - inset, h - inset, dpf2(12), dpf2(12), focusPaint);
            }
            float pad = trackPad(w);
            float usable = Math.max(0f, w - pad * 2f);
            boolean rtl = LocaleController.isRTL;
            float invMax = 1f / maxStep;
            float start = pad + (rtl ? usable : 0f);
            float end = pad + (rtl ? 0f : usable);
            float thumbX = pad + usable * (rtl ? maxStep - animatedStep : animatedStep) * invMax;
            float cy = h * 0.5f;
            float radius = Math.min(dpf2(3.6f), Math.min(h * 0.35f, Math.max(1f, pad)));
            float left = Math.min(start, end) - radius;
            float right = Math.max(start, end) + radius;

            trackBgPaint.setAlpha(enabled ? trackBaseAlpha : disabledTrackAlpha);
            rect.set(left, cy - radius, right, cy + radius);
            canvas.drawRoundRect(rect, radius, radius, trackBgPaint);

            float trackStroke = Math.max(1f, dpf2(0.6f));
            float strokeHalf = trackStroke * 0.5f;
            trackStrokePaint.setStrokeWidth(trackStroke);
            trackStrokePaint.setAlpha(enabled ? (lightSurface ? 20 : 28) : (lightSurface ? 14 : 20));
            canvas.drawRoundRect(left + strokeHalf, cy - radius + strokeHalf,
                    right - strokeHalf, cy + radius - strokeHalf,
                    Math.max(0f, radius - strokeHalf), Math.max(0f, radius - strokeHalf), trackStrokePaint);

            float snapPulse = 0f;
            if (enabled && pressFactor > 0.01f) {
                float snapDist = Math.abs(animatedStep - Math.round(animatedStep));
                snapPulse = Math.max(0f, 1f - snapDist / 0.28f);
            }

            if (animatedStep > 0.001f) {
                activeFillPaint.setColor(enabled ? activeFillColor : disabledFillColor);
                fillRect.set(Math.min(start, thumbX) - radius, cy - radius, Math.max(start, thumbX) + radius, cy + radius);
                canvas.drawRoundRect(fillRect, radius, radius, activeFillPaint);
                if (enabled && pressFactor > 0.01f) {
                    float glowReach = Math.max(dpf2(20f), Math.min(dpf2(34f), usable * invMax * 0.72f));
                    float snapBoost = 0.65f + 0.35f * snapPulse;
                    snapGlowMatrix.setScale(glowReach, Math.max(1f, radius * 2.4f));
                    snapGlowMatrix.postTranslate(thumbX, cy);
                    trackSnapGlow.setLocalMatrix(snapGlowMatrix);
                    int glowAlpha = Math.round((lightSurface ? 88f : 108f) * pressFactor * snapBoost);
                    if (glowAlpha > 0) {
                        trackSnapGlowPaint.setAlpha(glowAlpha);
                        canvas.drawRoundRect(fillRect, radius, radius, trackSnapGlowPaint);
                    }
                }
            }

            if (usable * invMax >= dp(14)) {
                float dotRadius = dpf2(1.65f);
                int onDot = enabled ? activeDotColor : disabledActiveDotColor;
                int offDot = enabled ? idleDotColor : disabledIdleDotColor;
                int baseDotAlpha = enabled ? 158 : 112;
                for (int i = 0; i <= maxStep; i++) {
                    float dist = Math.abs(i - animatedStep);
                    if (dist <= 0.30f) continue;
                    float fade = Math.min(1f, (dist - 0.30f) / 0.42f);
                    dotPaint.setColor(i < animatedStep ? onDot : offDot);
                    dotPaint.setAlpha(Math.round(baseDotAlpha * fade));
                    float dotX = pad + usable * (rtl ? maxStep - i : i) * invMax;
                    canvas.drawCircle(dotX, cy, dotRadius, dotPaint);
                }
            }

            float outerRadius = dpf2(10.5f + (enabled ? 1.2f * pressFactor : 0f));
            if (enabled) {
                thumbShadowPaint.setAlpha(lightSurface ? 38 : 72);
                canvas.drawCircle(thumbX, cy + dpf2(1.1f), outerRadius + dpf2(0.6f), thumbShadowPaint);

                int haloAlpha = Math.round(18f + 42f * pressFactor + 14f * pressFactor * snapPulse);
                thumbHaloPaint.setAlpha(Math.min(255, haloAlpha));
                canvas.drawCircle(thumbX, cy, dpf2(13f + 4.5f * pressFactor + 1.4f * pressFactor * snapPulse), thumbHaloPaint);
            }

            thumbOuterPaint.setColor(enabled ? activeFillColor : disabledFillColor);
            canvas.drawCircle(thumbX, cy, outerRadius, thumbOuterPaint);

            float rimStroke = Math.max(1f, dpf2(0.85f));
            thumbRimPaint.setStrokeWidth(rimStroke);
            thumbRimPaint.setColor(enabled ? enabledRimColor : disabledRimColor);
            canvas.drawCircle(thumbX, cy, Math.max(0f, outerRadius - rimStroke * 0.5f), thumbRimPaint);

            thumbInnerPaint.setAlpha(255);
            canvas.drawCircle(thumbX, cy, Math.max(0f, outerRadius - dpf2(3.2f)), thumbInnerPaint);
        }
    }
}
