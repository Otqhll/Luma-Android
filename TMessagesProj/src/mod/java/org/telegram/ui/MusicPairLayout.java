package org.telegram.ui;

import static org.telegram.messenger.AndroidUtilities.dp;

import android.content.Context;
import android.text.Layout;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import java.util.function.ToIntFunction;

/** Keeps both actions attached when label metrics or a split window require stacked rows. */
class MusicPairLayout<V extends View> extends ViewGroup {
    private final V first, second;
    private final int horizontalGap, verticalGap;
    private final boolean rtl;
    private final ToIntFunction<V> required;
    private boolean stacked;

    MusicPairLayout(Context context, boolean rtl, V first, V second, int horizontalGap, int verticalGap,
                    ToIntFunction<V> required) {
        super(context);
        this.first = first;
        this.second = second;
        this.rtl = rtl;
        this.horizontalGap = horizontalGap;
        this.verticalGap = verticalGap;
        this.required = required;
        addView(first);
        addView(second);
    }

    static MusicPairLayout<TextView> actions(Context context, boolean rtl, TextView first, TextView second) {
        return new MusicPairLayout<>(context, rtl, first, second, 8, 8, v ->
                (int) Math.ceil(Layout.getDesiredWidth(v.getText(), v.getPaint()))
                        + v.getCompoundPaddingLeft() + v.getCompoundPaddingRight());
    }

    @Override protected void onMeasure(int widthSpec, int heightSpec) {
        int preferred = Math.max(required.applyAsInt(first), required.applyAsInt(second));
        int gap = dp(horizontalGap), hPadding = getPaddingLeft() + getPaddingRight();
        int width = MeasureSpec.getMode(widthSpec) == MeasureSpec.UNSPECIFIED ? preferred * 2 + gap + hPadding
                : MeasureSpec.getSize(widthSpec);
        int innerWidth = Math.max(0, width - hPadding);
        int firstWidth = Math.max(0, innerWidth - gap) / 2;
        stacked = firstWidth < preferred;
        int otherWidth = stacked ? innerWidth : innerWidth - gap - firstWidth;
        int vPadding = getPaddingTop() + getPaddingBottom();
        int childHeight = getChildMeasureSpec(heightSpec, vPadding, LayoutParams.WRAP_CONTENT);
        first.measure(MeasureSpec.makeMeasureSpec(stacked ? innerWidth : firstWidth, MeasureSpec.EXACTLY), childHeight);
        second.measure(MeasureSpec.makeMeasureSpec(otherWidth, MeasureSpec.EXACTLY), childHeight);
        int height = stacked ? first.getMeasuredHeight() + dp(verticalGap) + second.getMeasuredHeight()
                : Math.max(first.getMeasuredHeight(), second.getMeasuredHeight());
        int state = combineMeasuredStates(first.getMeasuredState(), second.getMeasuredState());
        setMeasuredDimension(resolveSizeAndState(width, widthSpec, state),
                resolveSizeAndState(height + vPadding, heightSpec, state << MEASURED_HEIGHT_STATE_SHIFT));
    }

    @Override protected void onLayout(boolean changed, int left, int top, int right, int bottom) {
        int start = getPaddingLeft(), end = right - left - getPaddingRight();
        int y = getPaddingTop();
        // Telegram can force RTL while AndroidManifest declares supportsRtl=false. Use physical
        // coordinates instead of assuming Android resolves start margins or reverses LinearLayout.
        int firstX = !stacked && rtl ? end - first.getMeasuredWidth() : start;
        int secondX = stacked || rtl ? start : end - second.getMeasuredWidth();
        int secondY = stacked ? y + first.getMeasuredHeight() + dp(verticalGap) : y;
        first.layout(firstX, y, firstX + first.getMeasuredWidth(), y + first.getMeasuredHeight());
        second.layout(secondX, secondY, secondX + second.getMeasuredWidth(), secondY + second.getMeasuredHeight());
    }

    @Override protected LayoutParams generateDefaultLayoutParams() {
        return new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
    }
}
