package org.telegram.ui.Components;

import static org.telegram.messenger.AndroidUtilities.dp;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.drawable.GradientDrawable;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.RadioButton;
import android.widget.TextView;

import androidx.core.graphics.ColorUtils;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.Utilities;
import org.telegram.ui.ActionBar.Theme;

/** Keyboard-accessible choices shared by the mod sections, studio and profile gallery. */
public class OptionSelector extends HorizontalScrollView {
    private final LinearLayout row;
    private final TextView[] choices;
    private int widestLabel;
    private int selectedIndex = -1;

    public OptionSelector(Context context, Utilities.Callback<Integer> onSelect, int... titles) {
        super(context);
        setHorizontalScrollBarEnabled(true);
        setScrollbarFadingEnabled(true);
        setScrollBarSize(dp(2));
        setHorizontalFadingEdgeEnabled(true);
        setFadingEdgeLength(dp(8));
        setFillViewport(true);
        setFocusable(false);
        setPadding(dp(4), dp(4), dp(4), dp(4));
        // Telegram opts out of system RTL. Keep the platform row LTR and mirror insertion once.
        setLayoutDirection(LAYOUT_DIRECTION_LTR);
        row = new LinearLayout(context) {
            @Override
            protected void onMeasure(int widthSpec, int heightSpec) {
                // Equal segments when they fit; otherwise keep full labels, scrolling only if needed.
                boolean even = MeasureSpec.getMode(widthSpec) == MeasureSpec.EXACTLY
                        && MeasureSpec.getSize(widthSpec) >= getChildCount() * widestLabel;
                for (int i = 0; i < getChildCount(); i++) {
                    LayoutParams params = (LayoutParams) getChildAt(i).getLayoutParams();
                    params.width = even ? 0 : LayoutHelper.WRAP_CONTENT;
                }
                super.onMeasure(widthSpec, heightSpec);
            }
        };
        row.setLayoutDirection(LAYOUT_DIRECTION_LTR);
        row.setBaselineAligned(false);
        choices = new TextView[titles.length];
        for (int i = 0; i < titles.length; i++) addChoice(titles[i], i, onSelect);
        addView(row);
    }

    private void addChoice(int title, int mode, Utilities.Callback<Integer> onSelect) {
        TextView choice = new TextView(getContext()) {
            private final Paint ring = new Paint(Paint.ANTI_ALIAS_FLAG);

            @Override
            protected void onDraw(Canvas canvas) {
                super.onDraw(canvas);
                if (!isFocused() || isInTouchMode()) return;
                ring.setStyle(Paint.Style.STROKE);
                ring.setStrokeWidth(dp(2));
                ring.setColor(getCurrentTextColor());
                canvas.drawRoundRect(dp(3), dp(3), getWidth() - dp(3), getHeight() - dp(3),
                        dp(10), dp(10), ring);
            }

            @Override
            public void onInitializeAccessibilityNodeInfo(AccessibilityNodeInfo info) {
                super.onInitializeAccessibilityNodeInfo(info);
                info.setClassName(RadioButton.class.getName());
                info.setCheckable(true);
                info.setChecked(isSelected());
            }
        };
        choice.setGravity(Gravity.CENTER);
        choice.setMaxLines(1);
        choice.setMinWidth(dp(48));
        choice.setText(LocaleController.getString(title));
        choice.setTypeface(AndroidUtilities.bold());
        choice.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        choice.setPadding(dp(6), dp(6), dp(6), dp(6));
        choice.setMinHeight(dp(48));
        choice.setFocusable(true);
        choice.setId(View.generateViewId());
        // Settings search resolves the logical mode even when its visual order is reversed.
        choice.setTag(mode);
        choices[mode] = choice;
        if (mode > 0) {
            View previous = choices[mode - 1];
            previous.setNextFocusForwardId(choice.getId());
            choice.setAccessibilityTraversalAfter(previous.getId());
        }
        choice.setOnClickListener(v -> {
            if (v.isSelected()) return;
            CustomUiDrawHelper.performHaptic(v, false);
            onSelect.run(mode);
        });
        int labelWidth = (int) Math.ceil(choice.getPaint().measureText(choice.getText().toString()));
        widestLabel = Math.max(widestLabel, labelWidth + choice.getPaddingLeft() + choice.getPaddingRight());
        row.addView(choice, LocaleController.isRTL ? 0 : row.getChildCount(),
                new LinearLayout.LayoutParams(LayoutHelper.WRAP_CONTENT, LayoutHelper.MATCH_PARENT, 1f));
    }

    @Override
    protected void onLayout(boolean changed, int left, int top, int right, int bottom) {
        super.onLayout(changed, left, top, right, bottom);
        if (changed) revealCurrent();
    }

    @Override
    protected void onVisibilityChanged(View changedView, int visibility) {
        super.onVisibilityChanged(changedView, visibility);
        if (visibility == VISIBLE && row != null) revealCurrent();
    }

    private void revealCurrent() {
        View focused = row.findFocus();
        if (focused != null) reveal(focused);
        else if (selectedIndex >= 0 && selectedIndex < choices.length) reveal(choices[selectedIndex]);
    }

    private void reveal(View target) {
        int visible = getWidth() - getPaddingLeft() - getPaddingRight();
        if (visible <= 0 || target.getWidth() == 0) return;
        if (target.getLeft() < getScrollX()) scrollTo(target.getLeft(), 0);
        else if (target.getRight() > getScrollX() + visible) scrollTo(target.getRight() - visible, 0);
    }

    public void refresh(int selection, int accent, int surface) {
        int fill = CustomUiDrawHelper.actionColor(accent, surface);
        int ink = CustomUiDrawHelper.contrastText(fill);
        int idle = CustomUiDrawHelper.readableText(Theme.getColor(Theme.key_windowBackgroundWhiteGrayText), surface);
        GradientDrawable track = new GradientDrawable();
        track.setCornerRadius(dp(18));
        track.setColor(surface);
        boolean dark = ColorUtils.calculateLuminance(surface | 0xff000000) <= 0.18;
        track.setStroke(Math.max(1, dp(0.6f)),
                ColorUtils.setAlphaComponent(dark ? Color.WHITE : Color.BLACK, dark ? 24 : 15));
        setBackground(track);
        for (int i = 0; i < choices.length; i++) {
            boolean selected = i == selection;
            style(choices[i], selected, selected ? fill : Color.TRANSPARENT, selected ? ink : idle);
        }
        if (selection != selectedIndex && selection >= 0 && selection < choices.length) reveal(choices[selection]);
        selectedIndex = selection;
    }

    private static void style(TextView choice, boolean selected, int fill, int text) {
        choice.setSelected(selected);
        choice.setTextColor(text);
        choice.setBackground(Theme.createSimpleSelectorRoundRectDrawable(dp(13), fill,
                ColorUtils.setAlphaComponent(text, 32), Color.WHITE));
    }
}
