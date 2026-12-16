package org.telegram.ui.Components;

import static org.telegram.messenger.AndroidUtilities.dp;

import android.content.Context;
import android.graphics.Color;
import android.util.TypedValue;
import android.view.Gravity;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.core.graphics.ColorUtils;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.Utilities;
import org.telegram.ui.ActionBar.Theme;

/** Keyboard-accessible choices shared by the mod sections, studio and profile gallery. */
public class OptionSelector extends LinearLayout {
    public OptionSelector(Context context, Utilities.Callback<Integer> onSelect, int... titles) {
        super(context);
        setLayoutDirection(LocaleController.isRTL ? LAYOUT_DIRECTION_RTL : LAYOUT_DIRECTION_LTR);
        setPadding(dp(4), dp(4), dp(4), dp(4));
        for (int i = 0; i < titles.length; i++) addChoice(titles[i], i, onSelect);
    }

    private void addChoice(int title, int mode, Utilities.Callback<Integer> onSelect) {
        TextView choice = new TextView(getContext());
        choice.setGravity(Gravity.CENTER);
        choice.setText(LocaleController.getString(title));
        choice.setTypeface(AndroidUtilities.bold());
        choice.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 14);
        choice.setPadding(dp(6), dp(6), dp(6), dp(6));
        choice.setMinHeight(dp(48));
        choice.setFocusable(true);
        choice.setOnClickListener(v -> {
            if (v.isSelected()) return;
            CustomUiDrawHelper.performHaptic(v, false);
            onSelect.run(mode);
        });
        addView(choice, new LayoutParams(0, LayoutHelper.WRAP_CONTENT, 1f));
    }

    public void refresh(int selection, int accent, int surface) {
        int fill = CustomUiDrawHelper.actionColor(accent, surface);
        int ink = CustomUiDrawHelper.contrastText(fill);
        int idle = CustomUiDrawHelper.readableText(Theme.getColor(Theme.key_windowBackgroundWhiteGrayText), surface);
        setBackground(Theme.createRoundRectDrawable(dp(17), surface));
        for (int i = 0; i < getChildCount(); i++) {
            boolean selected = i == selection;
            style((TextView) getChildAt(i), selected, selected ? fill : Color.TRANSPARENT, selected ? ink : idle);
        }
    }

    private static void style(TextView choice, boolean selected, int fill, int text) {
        choice.setSelected(selected);
        choice.setTextColor(text);
        choice.setBackground(Theme.createSimpleSelectorRoundRectDrawable(dp(13), fill,
                ColorUtils.setAlphaComponent(text, 32), Color.WHITE));
    }
}
