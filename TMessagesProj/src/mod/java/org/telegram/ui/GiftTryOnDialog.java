package org.telegram.ui;

import static org.telegram.messenger.AndroidUtilities.dp;
import static org.telegram.messenger.LocaleController.getString;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.text.InputFilter;
import android.text.InputType;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;
import android.view.inputmethod.EditorInfo;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.core.graphics.ColorUtils;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.MessagesController;
import org.telegram.messenger.R;
import org.telegram.messenger.UserConfig;
import org.telegram.messenger.forkgram.ModPrivacy;
import org.telegram.tgnet.TLRPC;
import org.telegram.tgnet.tl.TL_stars;
import org.telegram.ui.ActionBar.AlertDialog;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Components.AvatarDrawable;
import org.telegram.ui.Components.BackupImageView;
import org.telegram.ui.Components.CustomUiDrawHelper;
import org.telegram.ui.Components.GiftTapAnimation;
import org.telegram.ui.Components.LayoutHelper;
import org.telegram.ui.Stars.StarGiftSheet;
import org.telegram.ui.Stars.StarsController;
import org.telegram.ui.Stars.StarsIntroActivity;

/** A disposable preview. Never set emoji_status, change the gift owner or store the typed tag. */
public final class GiftTryOnDialog {
    private GiftTryOnDialog() {}

    public static void show(Context context, int account, TL_stars.TL_starGiftUnique gift,
                            Theme.ResourcesProvider resources) {
        if (context == null || !ModPrivacy.isVisibleActivatedAccount(account)) return;
        TLRPC.User user = UserConfig.getInstance(account).getCurrentUser();
        if (user == null) return;

        TL_stars.starGiftAttributeBackdrop backdrop = gift == null ? null :
                StarsController.findAttribute(gift.attributes, TL_stars.starGiftAttributeBackdrop.class);
        int start = backdrop == null ? Theme.getColor(Theme.key_featuredStickers_addButton, resources)
                : backdrop.center_color | 0xff000000;
        int end = backdrop == null ? ColorUtils.blendARGB(start, Color.BLACK, 0.30f)
                : backdrop.edge_color | 0xff000000;

        LinearLayout content = new LinearLayout(context);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(dp(20), 0, dp(20), dp(6));
        LinearLayout card = new LinearLayout(context);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setGravity(Gravity.CENTER_HORIZONTAL);
        card.setPadding(dp(12), dp(18), dp(12), dp(12));
        GradientDrawable cover = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{start, end});
        cover.setCornerRadius(dp(20));
        card.setBackground(cover);
        content.addView(card, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));

        BackupImageView avatar = new BackupImageView(context);
        avatar.setRoundRadius(dp(36));
        ModPrivacy.bindAvatar(avatar, new AvatarDrawable(), account, user);
        card.addView(avatar, LayoutHelper.createLinear(72, 72));

        LinearLayout identity = new LinearLayout(context);
        identity.setGravity(Gravity.CENTER);
        card.addView(identity, LayoutHelper.createLinear(LayoutHelper.WRAP_CONTENT, 44, Gravity.CENTER_HORIZONTAL));
        TextView name = new TextView(context);
        name.setText(ModPrivacy.getProfileName(account, user));
        name.setSingleLine(true);
        name.setEllipsize(TextUtils.TruncateAt.END);
        name.setTypeface(AndroidUtilities.bold());
        name.setTextSize(17);
        name.setTextColor(Color.WHITE);
        name.setShadowLayer(dp(3), 0, dp(1), 0xcc000000);
        identity.addView(name, LayoutHelper.createLinear(LayoutHelper.WRAP_CONTENT, LayoutHelper.WRAP_CONTENT, 1f));
        if (gift != null) {
            BackupImageView status = new BackupImageView(context);
            status.getImageReceiver().setCurrentAccount(account);
            StarsIntroActivity.setGiftImage(status.getImageReceiver(), gift, 40);
            GiftTapAnimation.bind(status);
            identity.addView(status, LayoutHelper.createLinear(40, 40));
        }

        // Edit the badge itself. It starts empty even when the account has a public username.
        EditText tag = new EditText(context);
        tag.setSingleLine(true);
        tag.setGravity(Gravity.CENTER);
        tag.setTextSize(15);
        tag.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        tag.setFilters(new InputFilter[]{new InputFilter.LengthFilter(32)});
        tag.setSaveEnabled(false);
        if (Build.VERSION.SDK_INT >= 26) {
            tag.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO);
            tag.setImeOptions(EditorInfo.IME_ACTION_DONE | EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING);
        }
        int badge = ColorUtils.blendARGB(end, Color.WHITE, 0.8f);
        tag.setBackground(Theme.createRoundRectDrawable(dp(22), badge));
        tag.setHint(getString(R.string.ModTryTagHint));
        tag.setTextColor(CustomUiDrawHelper.contrastText(badge));
        tag.setHintTextColor(CustomUiDrawHelper.readableText(end, badge));
        tag.setPadding(dp(12), 0, dp(12), 0);
        tag.setMinWidth(dp(124));
        card.addView(tag, LayoutHelper.createLinear(LayoutHelper.WRAP_CONTENT, 44));

        TextView note = new TextView(context);
        note.setGravity(Gravity.CENTER);
        note.setTextColor(Theme.getColor(Theme.key_dialogTextGray2, resources));
        note.setTextSize(14);
        note.setText((gift == null ? "" : StarGiftSheet.getGiftName(gift) + "\n") + getString(R.string.ModTryLocal));
        content.addView(note, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 12, 0, 0));
        AlertDialog dialog = new AlertDialog.Builder(context, resources)
                .setTitle(getString(gift == null ? R.string.ModTryTag : R.string.ModTryGift))
                .setView(content)
                .setPositiveButton(getString(R.string.Close), null)
                .create();
        if (dialog.getWindow() != null) dialog.getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        SharedPreferences prefs = MessagesController.getGlobalMainSettings();
        SharedPreferences.OnSharedPreferenceChangeListener privacy = (p, key) -> {
            if (ModPrivacy.affectsPrivacy(key)) dialog.dismiss();
        };
        dialog.setOnDismissListener(d -> {
            prefs.unregisterOnSharedPreferenceChangeListener(privacy);
            tag.getText().clear();
        });
        dialog.show();
        prefs.registerOnSharedPreferenceChangeListener(privacy);
    }
}
