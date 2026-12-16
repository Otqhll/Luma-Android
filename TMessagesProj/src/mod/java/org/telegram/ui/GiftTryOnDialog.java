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
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.core.graphics.ColorUtils;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.MessagesController;
import org.telegram.messenger.NotificationCenter;
import org.telegram.messenger.R;
import org.telegram.messenger.UserConfig;
import org.telegram.messenger.forkgram.ModPrivacy;
import org.telegram.tgnet.ConnectionsManager;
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

import java.util.HashSet;

/** A disposable local profile. The only lookup input is a validated public NFT slug. */
public final class GiftTryOnDialog implements NotificationCenter.NotificationCenterDelegate {
    private static final int MATCH = LayoutHelper.MATCH_PARENT, WRAP = LayoutHelper.WRAP_CONTENT;
    private final Context context;
    private final int account;
    private final long owner;
    private final Theme.ResourcesProvider resources;
    private final LinearLayout card, strip;
    private final BackupImageView status;
    private final EditText name, tag, link;
    private final TextView caption, lookup;
    private final AlertDialog dialog;
    private final StarsController controller;
    private final StarsController.GiftsList saved;
    private int requestId, generation;
    private TL_stars.StarGift current;
    private boolean closed;

    public static void show(Context context, int account, TL_stars.StarGift gift, Theme.ResourcesProvider resources) {
        if (context == null || !ModPrivacy.isVisibleActivatedAccount(account)) return;
        TLRPC.User user = UserConfig.getInstance(account).getCurrentUser();
        if (user != null) new GiftTryOnDialog(context, account, user, gift, resources);
    }

    private GiftTryOnDialog(Context context, int account, TLRPC.User user, TL_stars.StarGift gift,
                            Theme.ResourcesProvider resources) {
        this.account = account;
        this.context = context;
        this.resources = resources;
        owner = user.id;
        controller = StarsController.getInstance(account);
        saved = controller.getProfileGiftsList(owner);
        LinearLayout content = new LinearLayout(context);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setFocusableInTouchMode(true);
        content.setPadding(dp(18), 0, dp(18), dp(4));
        card = new LinearLayout(context);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setGravity(Gravity.CENTER_HORIZONTAL);
        card.setPadding(dp(10), dp(14), dp(10), dp(12));
        content.addView(card, LayoutHelper.createLinear(MATCH, WRAP));

        BackupImageView avatar = new BackupImageView(context);
        avatar.setRoundRadius(dp(30));
        ModPrivacy.bindAvatar(avatar, new AvatarDrawable(), account, user);
        card.addView(avatar, LayoutHelper.createLinear(60, 60));
        LinearLayout identity = new LinearLayout(context);
        identity.setGravity(Gravity.CENTER);
        card.addView(identity, LayoutHelper.createLinear(MATCH, 52));
        name = input(R.string.ModTryName, 64);
        name.setTextSize(18);
        name.setTextColor(Color.WHITE);
        name.setHintTextColor(0xddffffff);
        name.setShadowLayer(dp(3), 0, dp(1), 0xdd000000);
        name.setTypeface(AndroidUtilities.bold());
        name.setBackground(Theme.createRoundRectDrawable(dp(13), 0x39000000));
        name.setText(ModPrivacy.getProfileName(account, user));
        name.setSelectAllOnFocus(true);
        identity.addView(name, LayoutHelper.createLinear(0, 42, 1f));
        status = new BackupImageView(context);
        status.getImageReceiver().setCurrentAccount(account);
        GiftTapAnimation.bind(status);
        identity.addView(status, LayoutHelper.createLinear(50, 50));
        tag = input(R.string.ModTryTagHint, 32);
        tag.setMinWidth(dp(140));
        card.addView(tag, LayoutHelper.createLinear(WRAP, 42));
        caption = label(R.string.ModChooseGift);
        content.addView(caption, LayoutHelper.createLinear(MATCH, WRAP, 0, 10, 0, 4));
        HorizontalScrollView scroll = new HorizontalScrollView(context);
        scroll.setHorizontalScrollBarEnabled(false);
        strip = new LinearLayout(context);
        scroll.addView(strip);
        content.addView(scroll, LayoutHelper.createLinear(MATCH, 64));
        LinearLayout lookupBar = new LinearLayout(context);
        link = input(R.string.ModGiftLink, 128);
        link.setBackground(Theme.createRoundRectDrawable(dp(12), Theme.getColor(Theme.key_windowBackgroundGray, resources)));
        link.setTextColor(Theme.getColor(Theme.key_dialogTextBlack, resources));
        link.setHintTextColor(Theme.getColor(Theme.key_dialogTextGray2, resources));
        lookupBar.addView(link, LayoutHelper.createLinear(0, 46, 1f));
        lookup = label(R.string.ModTry);
        lookup.setTypeface(AndroidUtilities.bold());
        lookup.setTextColor(Theme.getColor(Theme.key_dialogTextBlue, resources));
        lookup.setOnClickListener(v -> lookup());
        lookupBar.addView(lookup, LayoutHelper.createLinear(WRAP, 46, 10, 0, 0, 0));
        content.addView(lookupBar, LayoutHelper.createLinear(MATCH, WRAP, 0, 8, 0, 0));
        content.addView(label(R.string.ModTryLocal), LayoutHelper.createLinear(MATCH, WRAP, 0, 10, 0, 0));
        dialog = new AlertDialog.Builder(context, resources).setTitle(getString(R.string.ModTryTitle))
                .setView(content).setPositiveButton(getString(R.string.Close), null).create();
        if (dialog.getWindow() != null) dialog.getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        SharedPreferences prefs = MessagesController.getGlobalMainSettings();
        SharedPreferences.OnSharedPreferenceChangeListener privacy = (p, key) -> {
            if (ModPrivacy.affectsPrivacy(key)) dialog.dismiss();
        };
        NotificationCenter center = NotificationCenter.getInstance(account);
        dialog.setOnDismissListener(d -> {
            closed = true;
            cancelLookup();
            center.removeObserver(this, NotificationCenter.starGiftsLoaded);
            center.removeObserver(this, NotificationCenter.starUserGiftsLoaded);
            center.removeObserver(this, NotificationCenter.appDidLogout);
            prefs.unregisterOnSharedPreferenceChangeListener(privacy);
            name.getText().clear();
            tag.getText().clear();
            link.getText().clear();
        });
        select(gift);
        rebuild();
        dialog.show();
        prefs.registerOnSharedPreferenceChangeListener(privacy);
        center.addObserver(this, NotificationCenter.starGiftsLoaded);
        center.addObserver(this, NotificationCenter.starUserGiftsLoaded);
        center.addObserver(this, NotificationCenter.appDidLogout);
        controller.loadStarGifts();
    }

    private EditText input(int hint, int limit) {
        EditText field = new EditText(context);
        field.setSingleLine(true);
        field.setGravity(Gravity.CENTER);
        field.setTextSize(14);
        field.setHint(getString(hint));
        field.setContentDescription(getString(hint));
        field.setPadding(dp(8), 0, dp(8), 0);
        field.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        field.setFilters(new InputFilter[]{new InputFilter.LengthFilter(limit)});
        field.setSaveEnabled(false);
        if (Build.VERSION.SDK_INT >= 26) {
            field.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO);
            field.setImeOptions(EditorInfo.IME_ACTION_DONE | EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING);
        }
        return field;
    }

    private TextView label(int res) {
        TextView text = new TextView(context);
        text.setGravity(Gravity.CENTER);
        text.setTextColor(Theme.getColor(Theme.key_dialogTextGray2, resources));
        text.setTextSize(14);
        text.setText(getString(res));
        return text;
    }

    private void select(TL_stars.StarGift gift) {
        current = gift;
        TL_stars.starGiftAttributeBackdrop backdrop = gift == null ? null :
                StarsController.findAttribute(gift.attributes, TL_stars.starGiftAttributeBackdrop.class);
        int start = backdrop == null ? Theme.getColor(Theme.key_featuredStickers_addButton, resources) : backdrop.center_color | 0xff000000;
        int end = backdrop == null ? ColorUtils.blendARGB(start, Color.BLACK, .35f) : backdrop.edge_color | 0xff000000;
        GradientDrawable cover = new GradientDrawable(GradientDrawable.Orientation.TL_BR, new int[]{start, end});
        cover.setCornerRadius(dp(20));
        card.setBackground(cover);
        int badge = ColorUtils.blendARGB(end, Color.WHITE, .82f);
        tag.setBackground(Theme.createRoundRectDrawable(dp(22), badge));
        tag.setTextColor(CustomUiDrawHelper.contrastText(badge));
        tag.setHintTextColor(CustomUiDrawHelper.readableText(end, badge));
        status.setVisibility(gift == null ? View.GONE : View.VISIBLE);
        StarsIntroActivity.setGiftImage(status.getImageReceiver(), gift, 64);
        caption.setText(gift == null ? getString(R.string.ModChooseGift) : StarGiftSheet.getGiftName(gift));
    }

    private void rebuild() {
        strip.removeAllViews();
        HashSet<Long> ids = new HashSet<>();
        for (TL_stars.SavedStarGift value : saved.gifts) {
            if (ids.size() >= 12) break;
            add(value.gift, ids);
        }
        for (TL_stars.StarGift gift : controller.gifts) {
            if (ids.size() >= 24) break;
            add(gift, ids);
        }
        if (ids.isEmpty()) strip.addView(label(R.string.ModGiftLink), LayoutHelper.createLinear(WRAP, 60));
    }

    private void add(TL_stars.StarGift gift, HashSet<Long> ids) {
        if (gift == null || gift.getDocument() == null || !ids.add(gift.id)) return;
        BackupImageView item = new BackupImageView(context);
        item.getImageReceiver().setCurrentAccount(account);
        item.getImageReceiver().setAllowStartAnimation(false);
        item.getImageReceiver().setAllowStartLottieAnimation(false);
        item.getImageReceiver().setAllowDecodeSingleFrame(true);
        StarsIntroActivity.setGiftImage(item.getImageReceiver(), gift, 54);
        item.setContentDescription(StarGiftSheet.getGiftName(gift));
        item.setBackground(Theme.createSelectorDrawable(0x247f8fa6, Theme.RIPPLE_MASK_ALL));
        item.setOnClickListener(v -> {
            cancelLookup();
            select(current == gift ? null : gift);
            GiftTapAnimation.play(item);
        });
        strip.addView(item, LayoutHelper.createLinear(56, 56, 2, 4, 2, 4));
    }

    private void cancelLookup() {
        generation++;
        if (requestId != 0) ConnectionsManager.getInstance(account).cancelRequest(requestId, true);
        requestId = 0;
        lookup.setEnabled(true);
    }

    private void lookup() {
        String slug = GiftLink.slug(link.getText().toString());
        if (slug == null) {
            link.setError(getString(R.string.ModGiftLink));
            return;
        }
        AndroidUtilities.hideKeyboard(link);
        TL_stars.getUniqueStarGift req = new TL_stars.getUniqueStarGift();
        req.slug = slug;
        lookup.setEnabled(false);
        caption.setText(getString(R.string.Loading));
        int token = ++generation;
        requestId = ConnectionsManager.getInstance(account).sendRequest(req, (res, err) -> AndroidUtilities.runOnUIThread(() -> {
            if (closed || token != generation || requestId == 0 || UserConfig.getInstance(account).getClientUserId() != owner) return;
            requestId = 0;
            lookup.setEnabled(true);
            if (res instanceof TL_stars.TL_payments_uniqueStarGift result && result.gift instanceof TL_stars.TL_starGiftUnique unique) {
                select(unique);
                link.setText("");
            } else caption.setText(getString(R.string.ModGiftUnavailable));
        }));
    }

    @Override public void didReceivedNotification(int id, int account, Object... args) {
        if (id == NotificationCenter.appDidLogout) dialog.dismiss();
        else if (!closed) rebuild();
    }
}
