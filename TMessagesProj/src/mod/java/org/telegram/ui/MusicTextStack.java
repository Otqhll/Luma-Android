package org.telegram.ui;

import static org.telegram.messenger.AndroidUtilities.dp;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Shader;
import android.text.Layout;
import android.text.TextPaint;
import android.text.TextUtils;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.core.graphics.ColorUtils;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.ui.Components.LayoutHelper;

/** A single accessibility / click target with individually truncated title and supporting text. */
final class MusicTextStack extends LinearLayout {
    private static final float[] FADE_STOPS_LTR = {0f, 0.25f, 0.52f, 0.78f, 1f};
    private static final float[] FADE_STOPS_RTL = {0f, 0.22f, 0.48f, 0.75f, 1f};
    private final TextView title;
    private final TextView subtitle;
    private boolean condensed;
    private final Paint.FontMetricsInt metrics = new Paint.FontMetricsInt();
    private final Paint cuePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint cueBgPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final android.graphics.Path cuePath = new android.graphics.Path();
    private final android.graphics.RectF cueBgRect = new android.graphics.RectF();
    private float cueProgress;
    private boolean cueArmed;
    private int cueColor = Color.WHITE;
    private int cueBackingColor = Color.TRANSPARENT;

    MusicTextStack(Context context, int labelSize, int subtitleSize) {
        super(context);
        setOrientation(VERTICAL);
        setMinimumHeight(dp(48));
        setGravity(android.view.Gravity.CENTER_VERTICAL);
        title = line(context, labelSize, 28, 0.06f);
        title.setTypeface(AndroidUtilities.bold());
        title.setLetterSpacing(-0.015f);
        subtitle = line(context, subtitleSize, 20, 0.10f);
        subtitle.setLetterSpacing(0.01f);
        subtitle.setPadding(0, dp(2), 0, 0);
        addView(title, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));
        addView(subtitle, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));
        cuePaint.setStyle(Paint.Style.STROKE);
        cuePaint.setStrokeCap(Paint.Cap.ROUND);
        cuePaint.setStrokeJoin(Paint.Join.ROUND);
        cuePaint.setStrokeWidth(Math.max(1.5f, AndroidUtilities.dpf2(2f)));
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_YES);
        updateSubtitle();
    }

    int minimumTitleWidth() {
        return Math.max(dp(112), Math.round(title.getTextSize() * 6f)) + getPaddingLeft() + getPaddingRight();
    }

    int expandedHeight() {
        int wanted = lineHeight(title) + (subtitle.length() == 0 ? 0 : lineHeight(subtitle));
        return Math.max(getMinimumHeight(), wanted + getPaddingTop() + getPaddingBottom());
    }

    private int lineHeight(TextView line) {
        line.getPaint().getFontMetricsInt(metrics);
        return Math.max(line.getLineHeight(), metrics.bottom - metrics.top)
                + line.getCompoundPaddingTop() + line.getCompoundPaddingBottom();
    }

    @Override public CharSequence getAccessibilityClassName() {
        return isClickable() ? android.widget.Button.class.getName() : super.getAccessibilityClassName();
    }

    private static TextView line(Context context, int size, int fadeDp, float tailAlphaRatio) {
        FadingTextView view = new FadingTextView(context, fadeDp, tailAlphaRatio);
        view.setTextSize(size);
        view.setSingleLine(true);
        view.setIncludeFontPadding(false);
        view.setEllipsize(TextUtils.TruncateAt.END);
        view.setGravity(LayoutHelper.getAbsoluteGravityStart());
        view.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        return view;
    }

    /** Soft trailing-edge fade when a single-line title overflows; zero per-frame allocations. */
    private static final class FadingTextView extends TextView {
        private final int fadePx;
        private final float tailAlphaRatio;
        private final Matrix fadeMatrix = new Matrix();
        private final int[] fadeColors = new int[5];
        private LinearGradient fadeShader;
        private int fadeColor;
        private boolean fadeLeft;

        FadingTextView(Context context, int fadeDp, float tailAlphaRatio) {
            super(context);
            this.fadePx = dp(fadeDp);
            this.tailAlphaRatio = tailAlphaRatio;
        }

        @Override protected void onDraw(Canvas canvas) {
            Layout layout = getLayout();
            int innerWidth = getWidth() - getCompoundPaddingLeft() - getCompoundPaddingRight();
            boolean clipped = layout != null && layout.getLineCount() > 0
                    && layout.getEllipsisCount(0) > 0 && innerWidth > dp(24);
            if (!clipped) {
                super.onDraw(canvas);
                return;
            }
            float fadeLen = Math.min(fadePx, innerWidth * 0.30f);
            boolean endIsLeft = layout.getParagraphDirection(0) == Layout.DIR_RIGHT_TO_LEFT;
            int color = getCurrentTextColor();
            if (fadeShader == null || fadeColor != color || fadeLeft != endIsLeft) {
                fadeColor = color;
                fadeLeft = endIsLeft;
                int baseAlpha = Color.alpha(color);
                int s1 = ColorUtils.setAlphaComponent(color, Math.round(baseAlpha * 0.86f));
                int s2 = ColorUtils.setAlphaComponent(color, Math.round(baseAlpha * 0.56f));
                int s3 = ColorUtils.setAlphaComponent(color, Math.round(baseAlpha * 0.24f));
                int tail = ColorUtils.setAlphaComponent(color, Math.round(baseAlpha * tailAlphaRatio));
                if (endIsLeft) {
                    fadeColors[0] = tail;
                    fadeColors[1] = s3;
                    fadeColors[2] = s2;
                    fadeColors[3] = s1;
                    fadeColors[4] = color;
                    fadeShader = new LinearGradient(0f, 0f, 1f, 0f, fadeColors, FADE_STOPS_RTL, Shader.TileMode.CLAMP);
                } else {
                    fadeColors[0] = color;
                    fadeColors[1] = s1;
                    fadeColors[2] = s2;
                    fadeColors[3] = s3;
                    fadeColors[4] = tail;
                    fadeShader = new LinearGradient(0f, 0f, 1f, 0f, fadeColors, FADE_STOPS_LTR, Shader.TileMode.CLAMP);
                }
            }
            fadeMatrix.setScale(fadeLen, 1f);
            fadeMatrix.postTranslate(endIsLeft ? 0f : (innerWidth - fadeLen), 0f);
            fadeShader.setLocalMatrix(fadeMatrix);
            TextPaint paint = getPaint();
            paint.setShader(fadeShader);
            try {
                super.onDraw(canvas);
            } finally {
                paint.setShader(null);
            }
        }
    }

    void bind(String name, String detail, String announcement) {
        if (!TextUtils.equals(title.getText(), name)) title.setText(name);
        if (!TextUtils.equals(subtitle.getText(), detail)) {
            subtitle.setText(detail);
            updateSubtitle();
        }
        // Do not generate duplicate accessibility or layout work on an unchanged player refresh.
        if (!TextUtils.equals(getContentDescription(), announcement)) setContentDescription(announcement);
    }

    void colors(int primary, int secondary) {
        title.setTextColor(primary);
        subtitle.setTextColor(secondary);
        if (cueBackingColor == Color.TRANSPARENT) cueColor = primary;
    }

    void setSwipeCueAccent(int accent, int backing) {
        cueColor = accent;
        cueBackingColor = backing;
        if (Math.abs(cueProgress) > 0.01f) invalidate();
    }

    float swipeCue() {
        return cueProgress;
    }

    void setSwipeCue(float signedProgress, boolean armed) {
        float clamped = Float.isNaN(signedProgress) || Float.isInfinite(signedProgress)
                ? 0f : Math.max(-1f, Math.min(1f, signedProgress));
        if (Math.abs(clamped) < 0.01f) clamped = 0f;
        if (cueProgress == clamped && cueArmed == armed) return;
        cueProgress = clamped;
        cueArmed = armed && clamped != 0f;
        invalidate();
    }

    @Override protected void onDetachedFromWindow() {
        cueProgress = 0f;
        cueArmed = false;
        super.onDetachedFromWindow();
    }

    @Override protected void dispatchDraw(Canvas canvas) {
        super.dispatchDraw(canvas);
        float abs = Math.abs(cueProgress);
        int width = getWidth();
        int height = getHeight();
        if (abs <= 0.01f || width <= dp(36) || height <= dp(20)) return;
        boolean onLeft = cueProgress > 0f;
        float eased = abs * abs * (3f - 2f * abs);
        float pillW = dp(22);
        float pillH = Math.min(height - dp(8), dp(26));
        float cy = height * 0.5f;
        float slide = (1f - eased) * dp(4) * (onLeft ? -1f : 1f);
        float cx = onLeft ? (dp(12) + slide) : (width - dp(12) + slide);
        float pillRadius = pillH * 0.5f;

        if (cueBackingColor != Color.TRANSPARENT) {
            cueBgRect.set(cx - pillW * 0.5f, cy - pillRadius, cx + pillW * 0.5f, cy + pillRadius);
            int bgAlpha = Math.round(eased * (cueArmed ? 236f : 196f));
            cueBgPaint.setColor(ColorUtils.setAlphaComponent(cueBackingColor, bgAlpha));
            canvas.drawRoundRect(cueBgRect, pillRadius, pillRadius, cueBgPaint);
            if (cueArmed) {
                cueBgPaint.setColor(ColorUtils.setAlphaComponent(cueColor, Math.round(eased * 44f)));
                canvas.drawRoundRect(cueBgRect, pillRadius, pillRadius, cueBgPaint);
            }
        }

        float size = dp(4.5f) * (cueArmed ? 1.12f : 0.92f + 0.08f * eased);
        float dir = onLeft ? -1f : 1f;
        cuePath.rewind();
        cuePath.moveTo(cx - dir * size * 0.55f, cy - size);
        cuePath.lineTo(cx + dir * size * 0.55f, cy);
        cuePath.lineTo(cx - dir * size * 0.55f, cy + size);
        cuePaint.setColor(ColorUtils.setAlphaComponent(cueColor, Math.round(eased * (cueArmed ? 250f : 165f))));
        canvas.drawPath(cuePath, cuePaint);
    }

    void setCondensed(boolean condensed) {
        if (this.condensed == condensed) return;
        this.condensed = condensed;
        updateSubtitle();
    }

    private void updateSubtitle() {
        subtitle.setVisibility(condensed || subtitle.length() == 0 ? GONE : VISIBLE);
    }

    /** Keep elapsed readable when a keyboard/split-screen steals horizontal space. */
    static final class Clock extends TextView {
        private String compact = "";
        private String full = "";

        Clock(Context context) {
            super(context);
            setTextSize(12);
            setSingleLine(true);
            setEllipsize(TextUtils.TruncateAt.END);
        }

        int minimumElapsedWidth() {
            return (int) Math.ceil(getPaint().measureText("0:00")) + getCompoundPaddingLeft() + getCompoundPaddingRight();
        }

        void bind(String elapsed, String total, String unavailable) {
            compact = unavailable == null ? elapsed : unavailable;
            full = unavailable == null ? elapsed + " / " + total : unavailable;
            if (!TextUtils.equals(getContentDescription(), full)) setContentDescription(full);
            showForWidth(getWidth());
        }

        private void showForWidth(int width) {
            String next = width <= 0 || getPaint().measureText(full) <= width - getCompoundPaddingLeft()
                    - getCompoundPaddingRight() ? full : compact;
            if (!TextUtils.equals(getText(), next)) setText(next);
        }

        @Override protected void onMeasure(int widthSpec, int heightSpec) {
            showForWidth(MeasureSpec.getMode(widthSpec) == MeasureSpec.UNSPECIFIED ? 0
                    : MeasureSpec.getSize(widthSpec));
            super.onMeasure(widthSpec, heightSpec);
        }
    }
}
