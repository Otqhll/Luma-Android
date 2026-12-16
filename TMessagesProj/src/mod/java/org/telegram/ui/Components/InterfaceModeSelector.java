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
import org.telegram.messenger.R;
import org.telegram.messenger.Utilities;
import org.telegram.messenger.forkgram.CustomUiConfig;
import org.telegram.ui.ActionBar.Theme;

/** The same explicit mode choice in Settings, the studio and the control center. */
public final class InterfaceModeSelector extends LinearLayout {
    private final TextView basic;
    private final TextView custom;

    public InterfaceModeSelector(Context context, Utilities.Callback<Integer> onSelect) {
        super(context);
        setLayoutDirection(LocaleController.isRTL ? LAYOUT_DIRECTION_RTL : LAYOUT_DIRECTION_LTR);
        setPadding(dp(4), dp(4), dp(4), dp(4));
        basic = addChoice(R.string.CustomStudioModeBasicShort, CustomUiConfig.MODE_BASIC, onSelect);
        custom = addChoice(R.string.CustomStudioModeCustomShort, CustomUiConfig.MODE_CUSTOM, onSelect);
    }

    private TextView addChoice(int title, int mode, Utilities.Callback<Integer> onSelect) {
        TextView choice = new TextView(getContext());
        choice.setGravity(Gravity.CENTER);
        choice.setText(LocaleController.getString(title));
        choice.setTypeface(AndroidUtilities.bold());
        choice.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 14);
        choice.setPadding(dp(6), dp(6), dp(6), dp(6));
        choice.setMinHeight(dp(48));
        choice.setFocusable(true);
        choice.setOnClickListener(v -> {
            if (mode == CustomUiConfig.getInterfaceMode()) return;
            CustomUiDrawHelper.performHaptic(v, false);
            onSelect.run(mode);
        });
        addView(choice, new LayoutParams(0, LayoutHelper.WRAP_CONTENT, 1f));
        return choice;
    }

    public void refresh(int accent, int surface) {
        boolean isCustom = CustomUiConfig.isCustomMode();
        int fill = CustomUiDrawHelper.actionColor(accent, surface);
        int ink = CustomUiDrawHelper.contrastText(fill);
        int idle = CustomUiDrawHelper.readableText(Theme.getColor(Theme.key_windowBackgroundWhiteGrayText), surface);
        setBackground(Theme.createRoundRectDrawable(dp(17), surface));
        style(isCustom ? custom : basic, true, fill, ink);
        style(isCustom ? basic : custom, false, Color.TRANSPARENT, idle);
    }

    private static void style(TextView choice, boolean selected, int fill, int text) {
        choice.setSelected(selected);
        choice.setTextColor(text);
        choice.setBackground(Theme.createSimpleSelectorRoundRectDrawable(dp(13), fill,
                ColorUtils.setAlphaComponent(text, 32), Color.WHITE));
    }
}
