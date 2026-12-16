package org.telegram.ui.Components;

import static org.telegram.messenger.AndroidUtilities.dp;
import static org.telegram.messenger.LocaleController.getString;

import android.content.Context;
import android.graphics.Color;
import android.graphics.drawable.Drawable;
import android.util.TypedValue;
import android.view.Gravity;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.core.graphics.ColorUtils;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.R;
import org.telegram.messenger.forkgram.CustomUiConfig;
import org.telegram.ui.ActionBar.Theme;

/** Shortcuts under the Settings identity header. No account data is duplicated here. */
public final class PersonalSettingsShortcuts extends LinearLayout {
    public PersonalSettingsShortcuts(Context context, Runnable profiles, Runnable preview, Runnable wallpapers, Runnable controls) {
        super(context);
        setLayoutDirection(LocaleController.isRTL ? LAYOUT_DIRECTION_RTL : LAYOUT_DIRECTION_LTR);
        setPadding(dp(9), dp(4), dp(9), dp(12));
        addTile(R.drawable.msg_limit_accounts, R.string.AccountGalleryTitle, profiles);
        addTile(R.drawable.msg_gift_premium, R.string.ModTryShortcut, preview);
        addTile(R.drawable.msg_gallery, R.string.ModShortcutWallpapers, wallpapers);
        addTile(R.drawable.msg_customize, R.string.ModShortcutControls, controls);
    }

    private void addTile(int icon, int title, Runnable action) {
        TextView tile = new TextView(getContext());
        tile.setGravity(Gravity.CENTER);
        tile.setText(getString(title));
        tile.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 13);
        tile.setTypeface(AndroidUtilities.bold());
        tile.setPadding(dp(3), dp(12), dp(3), dp(12));
        tile.setCompoundDrawablePadding(dp(6));
        tile.setCompoundDrawablesWithIntrinsicBounds(0, icon, 0, 0);
        tile.setFocusable(true);
        tile.setOnClickListener(v -> action.run());
        addView(tile, LayoutHelper.createLinear(0, LayoutHelper.MATCH_PARENT, 1f, 3, 0, 3, 0));
    }

    public void updateColors(Theme.ResourcesProvider resources) {
        int surface = Theme.getColor(Theme.key_windowBackgroundWhite, resources);
        int accent = CustomUiConfig.getEffectiveAccent(Theme.getColor(Theme.key_featuredStickers_addButton, resources));
        int tint = CustomUiDrawHelper.readableText(accent, surface);
        int text = Theme.getColor(Theme.key_windowBackgroundWhiteBlackText, resources);
        for (int i = 0; i < getChildCount(); i++) {
            TextView tile = (TextView) getChildAt(i);
            tile.setTextColor(text);
            Drawable icon = tile.getCompoundDrawables()[1];
            icon.mutate().setTint(tint);
            tile.setBackground(Theme.createSimpleSelectorRoundRectDrawable(dp(16), surface,
                    ColorUtils.setAlphaComponent(tint, 35), Color.WHITE));
        }
    }
}
