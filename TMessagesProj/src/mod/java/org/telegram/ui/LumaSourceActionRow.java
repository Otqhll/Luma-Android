package org.telegram.ui;

import android.content.Context;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import org.telegram.messenger.LocaleController;

import static org.telegram.messenger.AndroidUtilities.dp;

/**
 * A draft source and its independent chooser action. Use one row on wide screens
 * and keep the same actionable views, in the same focus order, when it must wrap.
 */
final class LumaSourceActionRow extends ViewGroup {
    private final View icon;
    private final View description;
    private final TextView label;
    private final TextView action;
    private boolean stacked;
    private int actionStart;
    private int upperHeight;

    LumaSourceActionRow(Context context, View icon, View description, TextView label, TextView action) {
        super(context);
        this.icon = icon;
        this.description = description;
        this.label = label;
        this.action = action;
        icon.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        description.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
        setFocusable(true);
        addView(icon);
        addView(description);
        addView(action);
    }

    @Override protected void onMeasure(int widthSpec, int heightSpec) {
        final int horizontalPadding = getPaddingLeft() + getPaddingRight();
        final int naturalWidth = Math.max(dp(240), Math.round(label.getPaint().measureText(label.getText().toString()))
            + Math.round(action.getPaint().measureText(action.getText().toString())) + dp(48) + action.getPaddingLeft() + action.getPaddingRight());
        final int width = MeasureSpec.getMode(widthSpec) == MeasureSpec.UNSPECIFIED
            ? naturalWidth + horizontalPadding : MeasureSpec.getSize(widthSpec);
        final int content = Math.max(0, width - horizontalPadding);
        final int iconWidth = Math.min(dp(24), content);
        final int afterIcon = Math.min(content, iconWidth + dp(16));
        final int freeHeight = MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED);
        icon.measure(exact(iconWidth), exact(iconWidth));
        action.measure(MeasureSpec.makeMeasureSpec(content, MeasureSpec.AT_MOST), freeHeight);
        // Keep enough space for a readable phrase, not just one tall column of letters.
        final int usefulText = Math.max(dp(118), Math.round(7.5f * label.getTextSize()));
        stacked = content - afterIcon - dp(8) - action.getMeasuredWidth() < usefulText;
        int availableText = Math.max(0, content - afterIcon - (stacked ? 0 : dp(8) + action.getMeasuredWidth()));
        description.measure(exact(availableText), freeHeight);
        if (stacked) {
            actionStart = content - afterIcon >= dp(96) ? afterIcon : 0;
            action.measure(MeasureSpec.makeMeasureSpec(content - actionStart, MeasureSpec.AT_MOST), freeHeight);
        } else {
            actionStart = content - action.getMeasuredWidth();
        }
        upperHeight = stacked ? Math.max(iconWidth, description.getMeasuredHeight())
            : Math.max(iconWidth, Math.max(description.getMeasuredHeight(), action.getMeasuredHeight()));
        final int height = upperHeight + (stacked ? dp(4) + action.getMeasuredHeight() : 0)
            + getPaddingTop() + getPaddingBottom();
        setMeasuredDimension(resolveSize(width, widthSpec), resolveSize(Math.max(getSuggestedMinimumHeight(), height), heightSpec));
    }

    private static int exact(int pixels) {
        return MeasureSpec.makeMeasureSpec(pixels, MeasureSpec.EXACTLY);
    }

    private void place(View child, int logicalStart, int top) {
        final int left = LocaleController.isRTL ? getWidth() - getPaddingRight() - logicalStart - child.getMeasuredWidth()
            : getPaddingLeft() + logicalStart;
        child.layout(left, top, left + child.getMeasuredWidth(), top + child.getMeasuredHeight());
    }

    @Override protected void onLayout(boolean changed, int l, int t, int r, int b) {
        final int top = getPaddingTop();
        place(icon, 0, top + (stacked ? Math.max(0, (label.getLineHeight() - icon.getMeasuredHeight()) / 2)
            : (upperHeight - icon.getMeasuredHeight()) / 2));
        place(description, Math.min(getWidth() - getPaddingLeft() - getPaddingRight(), icon.getMeasuredWidth() + dp(16)),
            top + (upperHeight - description.getMeasuredHeight()) / 2);
        place(action, actionStart, stacked ? top + upperHeight + dp(4) : top + (upperHeight - action.getMeasuredHeight()) / 2);
    }

    @Override protected LayoutParams generateDefaultLayoutParams() {
        return new LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT);
    }

    @Override public CharSequence getAccessibilityClassName() {
        return android.widget.Button.class.getName();
    }
}
