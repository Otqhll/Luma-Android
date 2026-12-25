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
    private final TextView title;
    private final TextView subtitle;
    private boolean condensed;
    private final Paint.FontMetricsInt metrics = new Paint.FontMetricsInt();

    MusicTextStack(Context context, int labelSize, int subtitleSize) {
        super(context);
        setOrientation(VERTICAL);
        setMinimumHeight(dp(48));
        setGravity(android.view.Gravity.CENTER_VERTICAL);
        title = line(context, labelSize, 22, 0.16f);
        title.setTypeface(AndroidUtilities.bold());
        title.setLetterSpacing(-0.015f);
        subtitle = line(context, subtitleSize, 16, 0.22f);
        subtitle.setLetterSpacing(0.01f);
        subtitle.setPadding(0, dp(2), 0, 0);
        addView(title, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));
        addView(subtitle, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));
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
            float fadeLen = Math.min(fadePx, innerWidth * 0.28f);
            boolean endIsLeft = layout.getParagraphDirection(0) == Layout.DIR_RIGHT_TO_LEFT;
            int color = getCurrentTextColor();
            if (fadeShader == null || fadeColor != color || fadeLeft != endIsLeft) {
                fadeColor = color;
                fadeLeft = endIsLeft;
                int baseAlpha = Color.alpha(color);
                int mid = ColorUtils.setAlphaComponent(color, Math.round(baseAlpha * 0.58f));
                int tail = ColorUtils.setAlphaComponent(color, Math.round(baseAlpha * tailAlphaRatio));
                fadeShader = endIsLeft
                        ? new LinearGradient(0f, 0f, 1f, 0f, new int[]{tail, mid, color},
                        new float[]{0f, 0.44f, 1f}, Shader.TileMode.CLAMP)
                        : new LinearGradient(0f, 0f, 1f, 0f, new int[]{color, mid, tail},
                        new float[]{0f, 0.56f, 1f}, Shader.TileMode.CLAMP);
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
