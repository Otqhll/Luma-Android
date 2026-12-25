package org.telegram.ui.Components.glass;

import static org.telegram.messenger.AndroidUtilities.dp;
import static org.telegram.messenger.AndroidUtilities.lerp;

import android.content.Context;
import android.graphics.RenderEffect;
import android.graphics.Shader;
import android.os.Build;
import android.view.MotionEvent;
import android.view.VelocityTracker;
import android.view.View;
import android.view.ViewConfiguration;
import android.widget.FrameLayout;

import androidx.core.math.MathUtils;
import androidx.dynamicanimation.animation.FloatValueHolder;
import androidx.dynamicanimation.animation.SpringAnimation;
import androidx.dynamicanimation.animation.SpringForce;

import org.telegram.lumamotion.LumaMotion;
import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.forkgram.ModTabs;
import org.telegram.ui.Components.CustomUiDrawHelper;
import org.telegram.ui.Components.LiveWallpaperRenderer;

/** Only takes a drag after vertical intent is clear. Tab taps and horizontal gestures stay with Telegram. */
public final class DockGestureLayout extends FrameLayout {
    private final int threshold;
    private final Runnable onMove;
    private final Runnable onDismiss;
    private float downX, downY, offset;
    private boolean tracking, dragging, settleRunning;
    private FloatValueHolder settleHolder;
    private SpringForce settleForce;
    private SpringAnimation settleSpring;
    private VelocityTracker velocityTracker;
    private float lastTabsBlurRadius;

    public DockGestureLayout(Context context, Runnable onMove, Runnable onDismiss) {
        super(context);
        this.onMove = onMove;
        this.onDismiss = onDismiss;
        threshold = Math.max(dp(18), 2 * ViewConfiguration.get(context).getScaledTouchSlop());
    }

    public void updatePosition(View tabsView, int updateLayoutHeight, int navigationBarHeight,
                               boolean visible, float rawFactor) {
        if (tabsView == null) return;
        final float factor = Float.isNaN(rawFactor) || Float.isInfinite(rawFactor)
                ? (rawFactor == Float.POSITIVE_INFINITY ? 1f : 0f)
                : MathUtils.clamp(rawFactor, 0f, 1f);
        if (Float.isNaN(offset) || Float.isInfinite(offset)) offset = 0f;
        final int extraLift = dp(ModTabs.liftDp());
        final int normalY = -(updateLayoutHeight + extraLift);
        final int hiddenY = normalY + dp(88) + Math.min(dp(24), Math.max(0, navigationBarHeight) / 2);

        setEnabled(visible);
        final float dragNorm = MathUtils.clamp(offset / dp(96), 0f, 1f);
        final float visualFactor = MathUtils.clamp(factor * (1f - dragNorm * 0.85f), 0f, 1f);

        final float scale = lerp(0.80f, 1f, visualFactor);
        final float alpha = MathUtils.clamp((visualFactor - 0.06f) / 0.94f, 0f, 1f);

        setTranslationY(lerp(hiddenY, normalY, factor) + offset);
        if (getWidth() > 0 && getHeight() > 0) {
            setPivotX(getWidth() * 0.5f);
            setPivotY(getHeight());
        }
        setScaleX(scale);
        setScaleY(scale);
        boolean interactive = visible && factor > .5f && offset < dp(12);
        tabsView.setClickable(interactive);
        tabsView.setEnabled(interactive);
        int accessibility = interactive ? IMPORTANT_FOR_ACCESSIBILITY_AUTO : IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS;
        if (tabsView.getImportantForAccessibility() != accessibility) tabsView.setImportantForAccessibility(accessibility);
        tabsView.setAlpha(alpha);
        setVisibility(factor > 0.005f ? VISIBLE : INVISIBLE);

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            float rawBlur = (visualFactor > 0.02f && visualFactor < 0.985f)
                    ? AndroidUtilities.dpf2(7.5f) * (1f - visualFactor) * (1f - visualFactor)
                    : 0f;
            float targetBlur = rawBlur > 0.5f ? rawBlur : 0f;
            if (Math.abs(targetBlur - lastTabsBlurRadius) > 0.25f || (targetBlur == 0f && lastTabsBlurRadius != 0f)) {
                lastTabsBlurRadius = targetBlur;
                setRenderEffect(targetBlur > 0f
                        ? RenderEffect.createBlurEffect(targetBlur, targetBlur, Shader.TileMode.CLAMP)
                        : null);
            }
        }
    }

    public float getDragOffset() {
        return offset;
    }

    @Override
    public boolean dispatchTouchEvent(MotionEvent event) {
        if (event.getActionMasked() == MotionEvent.ACTION_DOWN) {
            // The wrapper spans the whole window plus navigation insets. Only the dock owns
            // this gesture; an empty gutter or a bottom system inset belongs to the page/OS.
            if (!isEnabled() || getChildCount() == 0) return false;
            View dock = getChildAt(0);
            float x = event.getX() - dock.getX(), y = event.getY() - dock.getY();
            if (dock.getVisibility() != VISIBLE || !dock.isEnabled() || x < 0 || y < 0
                    || x >= dock.getWidth() || y >= dock.getHeight()) return false;
        }
        return super.dispatchTouchEvent(event);
    }

    @Override
    public boolean onInterceptTouchEvent(MotionEvent event) {
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                tracking = isEnabled() && getChildCount() != 0 && getChildAt(0).getVisibility() == VISIBLE;
                downX = event.getRawX();
                downY = event.getRawY();
                break;
            case MotionEvent.ACTION_MOVE:
                if (!tracking) break;
                float dx = Math.abs(event.getRawX() - downX);
                float dy = event.getRawY() - downY;
                if (dx > threshold && dx > Math.abs(dy)) {
                    tracking = false;
                } else if (dy > threshold && dy > dx * 1.65f) {
                    if (settleSpring != null) settleSpring.cancel();
                    if (velocityTracker == null) velocityTracker = VelocityTracker.obtain();
                    else velocityTracker.clear();
                    velocityTracker.addMovement(event);
                    dragging = true;
                    updateOffset(dy);
                    return true;
                }
                break;
            case MotionEvent.ACTION_POINTER_DOWN:
            case MotionEvent.ACTION_CANCEL:
            case MotionEvent.ACTION_UP:
                tracking = false;
                break;
        }
        return super.onInterceptTouchEvent(event);
    }

    private void updateOffset(float dy) {
        if (Float.isNaN(dy) || Float.isInfinite(dy)) return;
        float next = Math.min(dp(86), Math.max(0f, (dy - threshold) * .85f));
        if (Float.compare(next, offset) == 0) return;
        offset = next;
        if (onMove != null) onMove.run();
    }

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        if (!dragging) return super.onTouchEvent(event);
        int action = event.getActionMasked();
        if (velocityTracker != null) velocityTracker.addMovement(event);
        if (action == MotionEvent.ACTION_MOVE) {
            updateOffset(event.getRawY() - downY);
        } else if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL
                || action == MotionEvent.ACTION_POINTER_DOWN) {
            tracking = dragging = false;
            float dy = event.getRawY() - downY;
            float vy = 0f;
            if (velocityTracker != null) {
                velocityTracker.computeCurrentVelocity(1000);
                vy = velocityTracker.getYVelocity();
                velocityTracker.recycle();
                velocityTracker = null;
            }
            boolean finiteDy = !Float.isNaN(dy) && !Float.isInfinite(dy);
            boolean finiteVy = !Float.isNaN(vy) && !Float.isInfinite(vy);
            float safeVy = finiteVy ? vy : 0f;
            long elapsed = Math.max(1, event.getEventTime() - event.getDownTime());
            boolean flickDown = finiteDy && dy > threshold && (dy * 1000f / elapsed > dp(360) || safeVy > dp(380));
            boolean pullDismiss = finiteDy && dy > dp(30);
            if (action == MotionEvent.ACTION_UP && safeVy >= -dp(320) && (pullDismiss || flickDown)) {
                CustomUiDrawHelper.performHaptic(this, false);
                if (onDismiss != null) onDismiss.run();
            }
            if (!isAttachedToWindow() || !LiveWallpaperRenderer.areMotionAnimationsEnabled()
                    || (Math.abs(offset) < 0.5f && Math.abs(safeVy) < 40f)) {
                boolean changed = offset != 0f;
                offset = 0f;
                if (changed && onMove != null) onMove.run();
                return true;
            }
            if (settleSpring == null) {
                settleHolder = new FloatValueHolder(offset);
                settleForce = new SpringForce(0f);
                settleSpring = new SpringAnimation(settleHolder);
                settleSpring.setSpring(settleForce);
                settleSpring.addUpdateListener((anim, value, velocity) -> {
                    if (!settleRunning) return;
                    offset = Math.max(-dp(10), Math.min(dp(86), value));
                    if (onMove != null) onMove.run();
                });
                settleSpring.addEndListener((anim, canceled, value, velocity) -> {
                    settleRunning = false;
                    if (!canceled) {
                        offset = 0f;
                        if (onMove != null) onMove.run();
                    }
                });
            } else if (settleRunning) {
                settleSpring.cancel();
            }
            settleForce.setStiffness(LumaMotion.springStiffness());
            settleForce.setDampingRatio(LumaMotion.springDamping());
            settleHolder.setValue(offset);
            settleSpring.setStartValue(offset);
            settleSpring.setStartVelocity(Math.max(-2400f, Math.min(2400f, safeVy * 0.85f)));
            settleRunning = true;
            settleSpring.start();
        }
        return true;
    }

    @Override
    protected void onDetachedFromWindow() {
        if (settleSpring != null && settleRunning) {
            settleRunning = false;
            settleSpring.cancel();
        }
        if (velocityTracker != null) {
            velocityTracker.recycle();
            velocityTracker = null;
        }
        offset = 0;
        tracking = dragging = false;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && lastTabsBlurRadius != 0f) {
            lastTabsBlurRadius = 0f;
            setRenderEffect(null);
        }
        super.onDetachedFromWindow();
    }
}
