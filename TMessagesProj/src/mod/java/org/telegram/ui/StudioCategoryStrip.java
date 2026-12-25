package org.telegram.ui;

import static org.telegram.messenger.AndroidUtilities.dp;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.widget.LinearLayout;
import android.widget.TextView;

import org.telegram.lumamotion.LumaMotion;
import org.telegram.lumamotion.MotionCurves;

/** The underline follows measured tab edges, including RTL, font changes and interrupted moves. */
final class StudioCategoryStrip extends LinearLayout {
    private final Paint ink = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final ValueAnimator slide = ValueAnimator.ofFloat(0, 1);
    private TextView selected;
    private float startLeft, startRight, progress = 1f;

    StudioCategoryStrip(Context context) {
        super(context);
        setLayoutDirection(LAYOUT_DIRECTION_LTR);
        slide.addUpdateListener(value -> {
            progress = (float) value.getAnimatedValue();
            invalidate(0, Math.max(0, getHeight() - dp(6)), getWidth(), getHeight());
        });
    }

    void select(TextView tab) {
        if (selected == tab) {
            invalidate();
            return;
        }
        boolean animate = selected != null && tab.getWidth() > 0 && isShown()
                && LumaMotion.isActive() && LumaMotion.canAnimateInteraction();
        if (animate) {
            startLeft = left();
            startRight = right();
        }
        slide.cancel();
        selected = tab;
        progress = animate ? 0f : 1f;
        if (animate) {
            slide.setDuration(LumaMotion.tabDuration(200));
            // The underline follows the tab edges, which may coincide with the edge of the strip.
            slide.setInterpolator(LumaMotion.transition(MotionCurves::standard, true));
            slide.start();
        }
        invalidate();
    }

    private float left() {
        return startLeft + (selected.getLeft() - startLeft) * progress;
    }

    private float right() {
        return startRight + (selected.getRight() - startRight) * progress;
    }

    @Override protected void dispatchDraw(Canvas canvas) {
        super.dispatchDraw(canvas);
        if (selected == null || selected.getWidth() == 0) return;
        int color = selected.getCurrentTextColor();
        int h = getHeight();
        ink.setColor((color & 0x00FFFFFF) | 0x1A000000);
        canvas.drawRect(0, h - Math.max(1f, dp(.7f)), getWidth(), h, ink);
        float l = left();
        float r = right();
        float inset = Math.min(dp(11), Math.max(0f, (r - l) * 0.25f));
        ink.setColor(color);
        canvas.drawRoundRect(l + inset, h - dp(4), r - inset, h - dp(1), dp(1.5f), dp(1.5f), ink);
    }

    @Override protected void onDetachedFromWindow() {
        slide.cancel();
        progress = 1f;
        super.onDetachedFromWindow();
    }
}
