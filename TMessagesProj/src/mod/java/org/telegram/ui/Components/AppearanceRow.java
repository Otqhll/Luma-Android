package org.telegram.ui.Components;

import static org.telegram.messenger.AndroidUtilities.dp;

import android.content.Context;
import android.graphics.PorterDuff;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.core.graphics.ColorUtils;

import org.telegram.messenger.LocaleController;
import org.telegram.messenger.R;
import org.telegram.messenger.forkgram.CustomUiConfig;
import org.telegram.ui.ActionBar.Theme;

/** Settings shown in both the control center and the customization screen. */
public final class AppearanceRow extends LinearLayout {
    private final ImageView icon;
    private final TextView title;
    private final TextView detail;
    private final ImageView arrow;
    private final Switch toggle;

    public AppearanceRow(Context context, int iconRes, int titleRes, Switch toggle, Runnable action) {
        super(context);
        this.toggle = toggle;
        setGravity(Gravity.CENTER_VERTICAL);
        setPadding(dp(12), dp(8), dp(12), dp(8));
        setMinimumHeight(dp(54));
        setFocusable(true);
        setOnClickListener(v -> action.run());
        icon = new ImageView(context);
        icon.setImageResource(iconRes);
        icon.setPadding(dp(5), dp(5), dp(5), dp(5));
        addView(icon, LayoutHelper.createLinear(32, 32));

        LinearLayout column = new LinearLayout(context);
        column.setOrientation(VERTICAL);
        column.setPaddingRelative(dp(10), 0, dp(8), 0);
        title = new TextView(context);
        title.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 15.5f);
        title.setText(LocaleController.getString(titleRes));
        column.addView(title);
        detail = new TextView(context);
        detail.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 13);
        detail.setVisibility(GONE);
        column.addView(detail, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 2, 0, 0));
        addView(column, new LayoutParams(0, LayoutHelper.WRAP_CONTENT, 1f));

        if (toggle == null) {
            arrow = new ImageView(context);
            arrow.setImageResource(R.drawable.msg_arrowright);
            if (LocaleController.isRTL) arrow.setScaleX(-1);
            addView(arrow, LayoutHelper.createLinear(20, 20));
        } else {
            arrow = null;
            toggle.setColors(Theme.key_switchTrack, Theme.key_switchTrackChecked,
                    Theme.key_windowBackgroundWhite, Theme.key_windowBackgroundWhite);
            toggle.setClickable(false);
            toggle.setFocusable(false);
            toggle.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
            addView(toggle, LayoutHelper.createLinear(37, 20));
        }
    }

    public String getSearchTitle() {
        return title.getText().toString();
    }

    public void setDetail(CharSequence value) {
        if (TextUtils.equals(detail.getText(), value)) return;
        detail.setText(value);
        detail.setVisibility(TextUtils.isEmpty(value) ? GONE : VISIBLE);
    }

    public void refresh(int accent, int surface, int primary, int secondary) {
        setBackground(Theme.createSelectorDrawable(Theme.getColor(Theme.key_listSelector), Theme.RIPPLE_MASK_ALL));
        int style = CustomUiConfig.isCustomMode() ? CustomUiConfig.getSettingsIconStyle() : CustomUiConfig.SETTINGS_ICON_NATIVE;
        int fill = style == CustomUiConfig.SETTINGS_ICON_NATIVE ? surface : ColorUtils.blendARGB(surface, accent,
                style == CustomUiConfig.SETTINGS_ICON_SOFT_TINT ? 0.09f : 0.16f);
        icon.setBackground(style == CustomUiConfig.SETTINGS_ICON_NATIVE ? null :
                Theme.createRoundRectDrawable(dp(style == CustomUiConfig.SETTINGS_ICON_CIRCLE ? 16 : 10), fill));
        icon.setColorFilter(CustomUiDrawHelper.readableText(accent, fill), PorterDuff.Mode.SRC_IN);
        title.setTextColor(primary);
        detail.setTextColor(secondary);
        if (arrow != null) arrow.setColorFilter(secondary, PorterDuff.Mode.SRC_IN);
        if (toggle != null) toggle.invalidate();
    }

    @Override
    public void onInitializeAccessibilityNodeInfo(AccessibilityNodeInfo info) {
        super.onInitializeAccessibilityNodeInfo(info);
        if (toggle != null) {
            info.setClassName("android.widget.Switch");
            info.setCheckable(true);
            info.setChecked(toggle.isChecked());
        }
    }
}
