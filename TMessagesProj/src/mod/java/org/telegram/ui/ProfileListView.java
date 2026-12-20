package org.telegram.ui;

import static org.telegram.messenger.AndroidUtilities.dp;
import static org.telegram.messenger.LocaleController.getString;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import androidx.core.graphics.ColorUtils;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.MessagesController;
import org.telegram.messenger.R;
import org.telegram.messenger.UserConfig;
import org.telegram.messenger.Utilities;
import org.telegram.messenger.forkgram.ModPrivacy;
import org.telegram.tgnet.TLRPC;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Components.AvatarDrawable;
import org.telegram.ui.Components.BackupImageView;
import org.telegram.ui.Components.CustomUiDrawHelper;
import org.telegram.ui.Components.LayoutHelper;

import java.util.ArrayList;

/** Compact alternative to the carousel. Never show phone numbers or handles in this overview. */
final class ProfileListView extends ScrollView {
    private final LinearLayout rows;
    private final Utilities.Callback<Integer> select;
    private final LumaScreenPalette.Bindings skin;
    private final SharedPreferences.OnSharedPreferenceChangeListener privacy = (prefs, key) -> {
        if (ModPrivacy.affectsPrivacy(key)) reload();
    };

    ProfileListView(Context context, LumaScreenPalette.Bindings skin, Utilities.Callback<Integer> select) {
        super(context);
        this.skin = skin;
        this.select = select;
        rows = new LinearLayout(context);
        rows.setLayoutDirection(LocaleController.isRTL ? LAYOUT_DIRECTION_RTL : LAYOUT_DIRECTION_LTR);
        rows.setOrientation(LinearLayout.VERTICAL);
        rows.setPadding(dp(16), dp(6), dp(16), dp(6));
        addView(rows, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        MessagesController.getGlobalMainSettings().registerOnSharedPreferenceChangeListener(privacy);
        reload();
    }

    @Override
    protected void onDetachedFromWindow() {
        MessagesController.getGlobalMainSettings().unregisterOnSharedPreferenceChangeListener(privacy);
        super.onDetachedFromWindow();
    }

    void reload() {
        View focused = rows.getFocusedChild();
        // Keep only keyboard focus, never copy the previous row's name or hidden account data.
        Object focusedAccount = focused != null ? focused.getTag() : null;
        rows.removeAllViews();
        ArrayList<Integer> visible = new ArrayList<>();
        ModPrivacy.collectVisibleAccountNumbers(visible);
        for (int account : visible) {
            TLRPC.User user = UserConfig.getInstance(account).getCurrentUser();
            if (user != null) addProfile(account, user);
        }
        // Give the actual visible rows a common outer contour. Missing users do not leave a gap.
        for (int i = 0, count = rows.getChildCount(); i < count; i++) {
            View row = rows.getChildAt(i);
            final boolean first = i == 0, last = i == count - 1, current = row.isSelected();
            skin.bind(row, (v, p) -> {
                int top = dp(first ? 18 : 5), bottom = dp(last ? 18 : 5);
                android.graphics.drawable.Drawable base = Theme.createSimpleSelectorRoundRectDrawable(top, top, bottom, bottom,
                        rowFill(p, current), p.selector(), Color.WHITE);
                boolean dark = ColorUtils.calculateLuminance(p.surface() | 0xff000000) <= 0.18;
                GradientDrawable rim = new GradientDrawable();
                rim.setColor(Color.TRANSPARENT);
                rim.setCornerRadii(new float[]{top, top, top, top, bottom, bottom, bottom, bottom});
                rim.setStroke(Math.max(1, dp(0.6f)),
                        ColorUtils.setAlphaComponent(dark ? Color.WHITE : Color.BLACK, dark ? 22 : 14));
                v.setBackground(new android.graphics.drawable.LayerDrawable(new android.graphics.drawable.Drawable[]{base, rim}));
                v.setPadding(dp(16), dp(10), dp(16), dp(10));
            });
            if (focusedAccount instanceof Integer && focusedAccount.equals(row.getTag())) row.requestFocus();
        }
        if (rows.getChildCount() == 0) {
            TextView empty = new TextView(getContext());
            empty.setText(getString(R.string.AccountGalleryEmpty));
            empty.setGravity(Gravity.CENTER);
            skin.bind(empty, (v, p) -> v.setTextColor(p.secondary()));
            empty.setMinimumHeight(dp(80));
            empty.setPadding(dp(12), dp(10), dp(12), dp(10));
            rows.addView(empty, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));
        }
    }

    private static int rowFill(LumaScreenPalette p, boolean current) {
        return current ? ColorUtils.blendARGB(p.surface(), p.rawAccent(), .09f) : p.surface();
    }

    private static int rowAccent(LumaScreenPalette p, boolean current) {
        return CustomUiDrawHelper.readableText(p.rawAccent(), rowFill(p, current));
    }

    private void addProfile(int account, TLRPC.User user) {
        boolean current = account == UserConfig.selectedAccount;
        Context context = getContext();
        LinearLayout row = new LinearLayout(context) {
            @Override public CharSequence getAccessibilityClassName() {
                return Button.class.getName();
            }
        };
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setMinimumHeight(dp(68));
        row.setTag(account);
        // Keep a single combined description on the account button.
        row.setDescendantFocusability(FOCUS_BLOCK_DESCENDANTS);

        BackupImageView avatar = new BackupImageView(context);
        avatar.setRoundRadius(dp(23));
        avatar.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        ModPrivacy.bindAvatar(avatar, new AvatarDrawable(), account, user);
        row.addView(avatar, LayoutHelper.createLinear(46, 46));
        LinearLayout labels = new LinearLayout(context);
        labels.setOrientation(LinearLayout.VERTICAL);
        labels.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
        TextView name = new TextView(context);
        name.setMaxLines(2);
        name.setEllipsize(TextUtils.TruncateAt.END);
        name.setTextSize(16);
        name.setTypeface(AndroidUtilities.bold());
        skin.bind(name, (v, p) -> v.setTextColor(CustomUiDrawHelper.readableText(p.surfaceText(), rowFill(p, current))));
        name.setText(ModPrivacy.getProfileName(account, user));
        labels.addView(name);
        TextView detail = new TextView(context);
        detail.setTextSize(13);
        skin.bind(detail, (v, p) -> v.setTextColor(current ? rowAccent(p, true) : p.surfaceSecondary()));
        detail.setText(getString(current ? R.string.AccountGalleryActive : R.string.AccountGallerySwitch));
        labels.addView(detail);
        row.addView(labels, LayoutHelper.createLinear(0, LayoutHelper.WRAP_CONTENT, 1f, 12, 0, 12, 0));
        ImageView action = new ImageView(context);
        action.setImageResource(current ? R.drawable.msg_check_s : R.drawable.msg_arrowright);
        if (!current && LocaleController.isRTL) action.setScaleX(-1);
        action.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
        action.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        if (current) action.setPadding(dp(5), dp(5), dp(5), dp(5));
        skin.bind(action, (v, p) -> {
            if (current) {
                GradientDrawable badge = new GradientDrawable();
                badge.setShape(GradientDrawable.OVAL);
                badge.setColor(p.accentFill());
                v.setBackground(badge);
                v.setColorFilter(p.onAccent());
            } else {
                v.setColorFilter(p.surfaceSecondary());
            }
        });
        row.addView(action, LayoutHelper.createLinear(30, 30));
        row.setFocusable(true);
        row.setSelected(current);
        row.setContentDescription(name.getText() + ", " + detail.getText());
        row.setOnClickListener(v -> select.run(account));
        rows.addView(row, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 1, 0, 1));
    }
}
