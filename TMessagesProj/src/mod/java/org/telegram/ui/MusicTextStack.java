package org.telegram.ui;

import static org.telegram.messenger.AndroidUtilities.dp;

import android.content.Context;
import android.graphics.Paint;
import android.text.TextUtils;
import android.widget.LinearLayout;
import android.widget.TextView;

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
        title = line(context, labelSize);
        title.setTypeface(AndroidUtilities.bold());
        subtitle = line(context, subtitleSize);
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

    private static TextView line(Context context, int size) {
        TextView view = new TextView(context);
        view.setTextSize(size);
        view.setSingleLine(true);
        view.setEllipsize(TextUtils.TruncateAt.END);
        view.setGravity(LayoutHelper.getAbsoluteGravityStart());
        view.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        return view;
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
