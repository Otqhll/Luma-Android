package org.telegram.ui;

import static org.telegram.messenger.AndroidUtilities.dp;
import static org.telegram.messenger.AndroidUtilities.dpf2;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Shader;
import android.text.TextUtils;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.core.graphics.ColorUtils;

import org.telegram.lumamotion.LumaMotion;
import org.telegram.lumamotion.MotionCurves;

/** The indicator capsule aligns to measured tab text widths and scrolls edge tabs toward center. */
final class StudioCategoryStrip extends LinearLayout {
    private static final float[] GLOW_STOPS = {0f, 0.56f, 1f};

    private final Paint ink = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint glowPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF capsuleRect = new RectF();
    private final RectF glowRect = new RectF();
    private final int[] glowColors = new int[3];
    private final ValueAnimator slide = ValueAnimator.ofFloat(0f, 1f);
    private LinearGradient glowShader;
    private int glowColor;
    private int glowHeight = -1;
    private int hairlineColor;
    private boolean hasHairlineColor;
    private TextView selected;
    private TextView cachedTab;
    private CharSequence cachedText;
    private float cachedTextSize;
    private int cachedTabLeft = -1, cachedTabRight = -1;
    private float startLeft, startRight, targetLeft, targetRight, progress = 1f;

    StudioCategoryStrip(Context context) {
        super(context);
        setLayoutDirection(LAYOUT_DIRECTION_LTR);
        slide.addUpdateListener(value -> {
            progress = (float) value.getAnimatedValue();
            invalidate(0, Math.max(0, getHeight() - dp(17)), getWidth(), getHeight());
        });
    }

    void select(TextView tab) {
        if (tab == null) return;
        if (selected == tab) {
            invalidate();
            return;
        }
        boolean hadSelection = selected != null;
        boolean animate = hadSelection && tab.getWidth() > 0 && isShown()
                && LumaMotion.isActive() && LumaMotion.canAnimateInteraction();
        if (animate) {
            syncTargetBounds();
            startLeft = currentLeft();
            startRight = currentRight();
        }
        slide.cancel();
        selected = tab;
        cachedTab = null;
        syncTargetBounds();
        progress = animate ? 0f : 1f;
        if (animate) {
            slide.setDuration(LumaMotion.tabDuration(200));
            // The indicator follows the active label edges, which may sit beside the strip edge.
            slide.setInterpolator(LumaMotion.transition(MotionCurves::standard, true));
            slide.start();
        }
        if (hadSelection && tab.getWidth() > 0) {
            scrollTabToCenter(tab, true);
        }
        invalidate();
    }

    private void scrollTabToCenter(TextView tab, boolean animated) {
        if (!(getParent() instanceof HorizontalScrollView scroll)) return;
        int visible = scroll.getWidth() - scroll.getPaddingLeft() - scroll.getPaddingRight();
        if (visible <= 0 || tab.getWidth() <= 0) return;
        int maxScroll = Math.max(0, getWidth() - visible);
        int target = Math.max(0, Math.min(maxScroll, tab.getLeft() - (visible - tab.getWidth()) / 2));
        if (scroll.getScrollX() == target) return;
        if (animated && LumaMotion.canAnimateInteraction()) {
            scroll.smoothScrollTo(target, 0);
        } else {
            scroll.scrollTo(target, 0);
        }
    }

    private void syncTargetBounds() {
        if (selected == null || selected.getWidth() <= 0) return;
        int tabLeft = selected.getLeft();
        int tabRight = selected.getRight();
        float textSize = selected.getTextSize();
        CharSequence text = selected.getText();
        if (cachedTab == selected && cachedTabLeft == tabLeft && cachedTabRight == tabRight
                && cachedTextSize == textSize && TextUtils.equals(cachedText, text)) {
            return;
        }
        float textWidth = (text == null || text.length() == 0)
                ? 0f : selected.getPaint().measureText(text, 0, text.length());
        float halfWidth = selected.getWidth() * 0.5f;
        float cx = (tabLeft + tabRight) * 0.5f;
        float maxHalf = Math.max(0f, halfWidth - dp(9));
        float minHalf = Math.min(maxHalf, dp(10));
        float capsuleHalf = Math.max(minHalf, Math.min(maxHalf, textWidth * 0.5f + dpf2(0.5f)));
        targetLeft = cx - capsuleHalf;
        targetRight = cx + capsuleHalf;
        cachedTab = selected;
        cachedTabLeft = tabLeft;
        cachedTabRight = tabRight;
        cachedTextSize = textSize;
        cachedText = text;
    }

    private float currentLeft() {
        return startLeft + (targetLeft - startLeft) * progress;
    }

    private float currentRight() {
        return startRight + (targetRight - startRight) * progress;
    }

    void setHairlineColor(int color) {
        if (hasHairlineColor && hairlineColor == color) return;
        hasHairlineColor = true;
        hairlineColor = color;
        invalidate(0, Math.max(0, getHeight() - dp(3)), getWidth(), getHeight());
    }

    @Override
    protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        super.onSizeChanged(w, h, oldw, oldh);
        cachedTab = null;
        if (h != oldh) glowShader = null;
    }

    @Override
    protected void dispatchDraw(Canvas canvas) {
        super.dispatchDraw(canvas);
        if (selected == null || selected.getWidth() == 0) return;
        syncTargetBounds();
        int color = selected.getCurrentTextColor();
        int h = getHeight();
        float hairlineH = Math.max(1f, dpf2(0.7f));
        ink.setColor(hasHairlineColor ? hairlineColor : ((color & 0x00FFFFFF) | 0x18000000));
        canvas.drawRect(0, h - hairlineH, getWidth(), h, ink);

        float l = currentLeft();
        float r = currentRight();
        if (r <= l) return;

        float capBottom = h - Math.max(dpf2(1f), hairlineH);
        float capTop = capBottom - dpf2(3.2f);
        float capRadius = (capBottom - capTop) * 0.5f;

        float glowTop = Math.max(0f, capTop - dpf2(11f));
        if (glowShader == null || glowColor != color || glowHeight != h) {
            glowColor = color;
            glowHeight = h;
            glowColors[0] = ColorUtils.setAlphaComponent(color, 0);
            glowColors[1] = ColorUtils.setAlphaComponent(color, 18);
            glowColors[2] = ColorUtils.setAlphaComponent(color, 46);
            glowShader = new LinearGradient(0f, glowTop, 0f, capBottom, glowColors, GLOW_STOPS, Shader.TileMode.CLAMP);
            glowPaint.setShader(glowShader);
        }
        float glowPad = dpf2(1.5f);
        glowRect.set(Math.max(0f, l - glowPad), glowTop, Math.min(getWidth(), r + glowPad), capBottom);
        canvas.drawRoundRect(glowRect, dpf2(5f), dpf2(5f), glowPaint);

        capsuleRect.set(l, capTop, r, capBottom);
        ink.setColor(color);
        canvas.drawRoundRect(capsuleRect, capRadius, capRadius, ink);

        float sheenInset = Math.min(capRadius, (r - l) * 0.25f);
        if (r - l > sheenInset * 2f + dpf2(2f)) {
            ink.setColor(ColorUtils.setAlphaComponent(ColorUtils.blendARGB(color, 0xFFFFFFFF, 0.58f), 118));
            float sheenH = Math.max(0.8f, dpf2(0.8f));
            float sheenTop = capTop + dpf2(0.35f);
            capsuleRect.set(l + sheenInset, sheenTop, r - sheenInset, sheenTop + sheenH);
            canvas.drawRoundRect(capsuleRect, sheenH * 0.5f, sheenH * 0.5f, ink);
        }
    }

    @Override
    protected void onDetachedFromWindow() {
        slide.cancel();
        progress = 1f;
        super.onDetachedFromWindow();
    }
}
