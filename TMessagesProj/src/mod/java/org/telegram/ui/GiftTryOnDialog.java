package org.telegram.ui;

import static org.telegram.messenger.AndroidUtilities.dp;
import static org.telegram.messenger.LocaleController.getString;

import android.content.Context;
import android.content.SharedPreferences;
import android.content.res.ColorStateList;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.graphics.drawable.StateListDrawable;
import android.os.Build;
import android.text.InputFilter;
import android.text.InputType;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.widget.EditText;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.TextView;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.MessagesController;
import org.telegram.messenger.NotificationCenter;
import org.telegram.messenger.MessagesStorage;
import org.telegram.messenger.R;
import org.telegram.messenger.UserConfig;
import org.telegram.messenger.forkgram.ModPrivacy;
import org.telegram.tgnet.ConnectionsManager;
import org.telegram.tgnet.TLRPC;
import org.telegram.tgnet.tl.TL_stars;
import org.telegram.tgnet.tl.TL_account;
import org.telegram.ui.ActionBar.AlertDialog;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Components.BackupImageView;
import org.telegram.ui.Components.DialogCapturePolicy;
import org.telegram.ui.Components.CustomUiDrawHelper;
import org.telegram.ui.Components.GiftTapAnimation;
import org.telegram.ui.Components.LayoutHelper;
import org.telegram.ui.Stars.StarGiftSheet;
import org.telegram.ui.Stars.StarsController;
import org.telegram.ui.Stars.StarsIntroActivity;

import java.util.HashSet;
import java.util.function.Consumer;

/** Edits stay local until the user reviews and explicitly confirms a bio change. */
public final class GiftTryOnDialog implements NotificationCenter.NotificationCenterDelegate {
    private static final int MATCH = LayoutHelper.MATCH_PARENT, WRAP = LayoutHelper.WRAP_CONTENT;
    private final Context context;
    private final int account;
    private final long owner;
    private final Theme.ResourcesProvider resources;
    private final LinearLayout strip;
    private final TryOnCard card;
    private final TextView publish, unpublish;
    private AlertDialog confirmation;
    private int bioRequest;
    private boolean saving;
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
        content.setPadding(dp(20), 0, dp(20), dp(4));
        card = new TryOnCard(context);
        TLRPC.UserFull info = MessagesController.getInstance(account).getUserFull(owner);
        card.bind(account, user, info, null);
        content.addView(card, LayoutHelper.createLinear(MATCH, WRAP));
        LinearLayout identity = new LinearLayout(context);
        content.addView(identity, LayoutHelper.createLinear(MATCH, WRAP, 0, 2, 0, 0));
        name = input(R.string.ModTryName, 64);
        tag = input(R.string.ModTryTagHint, 32);
        identity.addView(name, LayoutHelper.createLinear(0, 44, 1f, 0, 0, 4, 0));
        identity.addView(tag, LayoutHelper.createLinear(0, 44, 1f, 4, 0, 0, 0));
        TextWatcher watcher = new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) {}
            @Override public void afterTextChanged(Editable s) {
                card.identity(name.getText().toString().trim(), tag.getText().toString().trim());
            }
        };
        name.addTextChangedListener(watcher);
        tag.addTextChangedListener(watcher);
        caption = label(R.string.ModChooseGift);
        content.addView(caption, LayoutHelper.createLinear(MATCH, WRAP, 0, 10, 0, 4));
        HorizontalScrollView scroll = new HorizontalScrollView(context);
        scroll.setHorizontalScrollBarEnabled(false);
        strip = new LinearLayout(context);
        scroll.addView(strip);
        content.addView(scroll, LayoutHelper.createLinear(MATCH, 64));
        LinearLayout lookupBar = new LinearLayout(context);
        link = input(R.string.ModGiftLink, 128);
        lookupBar.addView(link, LayoutHelper.createLinear(0, 46, 1f));
        lookup = label(R.string.ModTry);
        lookup.setTypeface(AndroidUtilities.bold());
        lookup.setTextColor(Theme.getColor(Theme.key_dialogTextBlue, resources));
        lookup.setOnClickListener(v -> lookup());
        lookupBar.addView(lookup, LayoutHelper.createLinear(WRAP, 46, 10, 0, 0, 0));
        content.addView(lookupBar, LayoutHelper.createLinear(MATCH, WRAP, 0, 8, 0, 0));
        content.addView(label(R.string.ModTryLocal), LayoutHelper.createLinear(MATCH, WRAP, 0, 10, 0, 0));
        publish = label(R.string.ModLookPublish);
        publish.setTypeface(AndroidUtilities.bold());
        publish.setTextColor(Theme.getColor(Theme.key_dialogTextBlue, resources));
        publish.setOnClickListener(v -> review(false));
        content.addView(publish, LayoutHelper.createLinear(MATCH, 46));
        unpublish = label(R.string.ModLookRemove);
        unpublish.setTextColor(Theme.getColor(Theme.key_text_RedRegular, resources));
        unpublish.setOnClickListener(v -> review(true));
        content.addView(unpublish, LayoutHelper.createLinear(MATCH, 44));
        if (info != null && TryOnLook.parse(info.about) == null) unpublish.setVisibility(View.GONE);
        dialog = new AlertDialog.Builder(context, resources).setTitle(getString(R.string.ModTryTitle))
                .setView(content).setPositiveButton(getString(R.string.Close), null).create();
        DialogCapturePolicy.inherit(dialog, context);
        SharedPreferences prefs = MessagesController.getGlobalMainSettings();
        SharedPreferences.OnSharedPreferenceChangeListener privacy = (p, key) -> {
            if (ModPrivacy.affectsPrivacy(key)) dialog.dismiss();
        };
        NotificationCenter center = NotificationCenter.getInstance(account);
        dialog.setOnDismissListener(d -> {
            closed = true;
            if (bioRequest != 0) ConnectionsManager.getInstance(account).cancelRequest(bioRequest, true);
            if (confirmation != null) confirmation.dismiss();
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
        field.setBackground(Theme.createRoundRectDrawable(dp(12), Theme.getColor(Theme.key_windowBackgroundGray, resources)));
        field.setTextColor(Theme.getColor(Theme.key_dialogTextBlack, resources));
        field.setHintTextColor(CustomUiDrawHelper.readableText(Theme.getColor(Theme.key_dialogTextGray2, resources),
                Theme.getColor(Theme.key_windowBackgroundGray, resources)));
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
        text.setTextColor(CustomUiDrawHelper.readableText(Theme.getColor(Theme.key_dialogTextGray2, resources),
                Theme.getColor(Theme.key_dialogBackground, resources)));
        text.setTextSize(14);
        text.setText(getString(res));
        return text;
    }

    private void select(TL_stars.StarGift gift) {
        current = gift;
        for (int i = 0; i < strip.getChildCount(); i++) {
            View item = strip.getChildAt(i);
            item.setSelected(item.getTag() instanceof TL_stars.StarGift candidate && isSameGift(candidate, current));
        }
        card.gift(gift);
        caption.setText(gift == null ? getString(R.string.ModChooseGift) : StarGiftSheet.getGiftName(gift));
    }

    private boolean active() {
        return !closed && ModPrivacy.isVisibleActivatedAccount(account)
                && UserConfig.getInstance(account).getClientUserId() == owner;
    }

    private void readBio(Consumer<String> done) {
        TLRPC.TL_users_getFullUser request = new TLRPC.TL_users_getFullUser();
        request.id = new TLRPC.TL_inputUserSelf();
        caption.setText(getString(R.string.Loading));
        bioRequest = ConnectionsManager.getInstance(account).sendRequest(request, (res, error) ->
                AndroidUtilities.runOnUIThread(() -> {
                    bioRequest = 0;
                    if (!active()) return;
                    if (res instanceof TLRPC.TL_users_userFull info && info.full_user != null && info.full_user.id == owner) {
                        String about = info.full_user.about;
                        done.accept(about == null ? "" : about);
                    } else caption.setText(getString(R.string.ModLookFailed));
                }));
    }

    private void review(boolean remove) {
        if (!active() || saving || bioRequest != 0 || requestId != 0 || confirmation != null) return;
        if (ModPrivacy.hideSensitiveData()) {
            caption.setText(getString(R.string.ModLookPrivate));
            return;
        }
        String id = current == null ? "" : current instanceof TL_stars.TL_starGiftUnique
                ? current.slug : "#" + current.id;
        TryOnLook look = TryOnLook.create(id, tag.getText().toString().trim(), name.getText().toString().trim());
        if (!remove && look == null) {
            caption.setText(getString(R.string.ModLookInvalid));
            return;
        }
        AndroidUtilities.hideKeyboard(link);
        readBio(before -> {
            String after = remove ? TryOnLook.without(before)
                    : look.applyTo(before, MessagesController.getInstance(account).getAboutLimit());
            if (after == null || before.equals(after)) {
                caption.setText(getString(after == null ? R.string.ModLookLong : R.string.ModLookUnchanged));
                return;
            }
            caption.setText(getString(R.string.ModLookReview));
            confirmation = new AlertDialog.Builder(context, resources)
                    .setTitle(getString(R.string.ModLookReview))
                    .setMessage(getString(R.string.ModLookNotice) + "\n\n" +
                            (after.isEmpty() ? getString(R.string.ModLookEmpty) : after))
                    .setNegativeButton(getString(R.string.Cancel), null)
                    .setPositiveButton(getString(R.string.Save), (d, which) -> {
                        if (!active() || ModPrivacy.hideSensitiveData()) return;
                        // Do not overwrite an edit from another device while the preview was open.
                        readBio(latest -> {
                            if (!before.equals(latest)) caption.setText(getString(R.string.ModLookChanged));
                            else saveBio(after);
                        });
                    }).create();
            DialogCapturePolicy.inherit(confirmation, context);
            confirmation.setOnDismissListener(d -> confirmation = null);
            confirmation.show();
        });
    }

    private void saveBio(String about) {
        if (!active() || saving || ModPrivacy.hideSensitiveData()) return;
        saving = true;
        TL_account.updateProfile update = new TL_account.updateProfile();
        update.flags = 4; // Only the bio. Never modify real names, usernames, gifts or wallet data.
        update.about = about;
        ConnectionsManager.getInstance(account).sendRequest(update, (res, error) -> AndroidUtilities.runOnUIThread(() -> {
            saving = false;
            if (UserConfig.getInstance(account).getClientUserId() != owner) return;
            if (error != null || !(res instanceof TLRPC.User user) || user.id != owner) {
                if (active()) caption.setText(getString(R.string.ModLookFailed));
                return;
            }
            MessagesController controller = MessagesController.getInstance(account);
            TLRPC.UserFull info = controller.getUserFull(owner);
            if (info != null) {
                info.about = about;
                if (about.isEmpty()) info.flags &= ~TLRPC.UserFull.FLAG_1;
                else info.flags |= TLRPC.UserFull.FLAG_1;
                MessagesStorage.getInstance(account).updateUserInfo(info, false);
                NotificationCenter.getInstance(account).postNotificationName(NotificationCenter.userInfoDidLoad, owner, info);
            } else controller.loadFullUser(user, 0, true);
            if (active()) {
                unpublish.setVisibility(TryOnLook.parse(about) == null ? View.GONE : View.VISIBLE);
                caption.setText(getString(R.string.ModLookSaved));
            }
        }));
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
        item.setTag(gift);
        item.setBackground(giftSelector());
        item.setSelected(isSameGift(gift, current));
        item.setOnClickListener(v -> {
            cancelLookup();
            select(isSameGift(gift, current) ? null : gift);
            GiftTapAnimation.play(item);
        });
        strip.addView(item, LayoutHelper.createLinear(56, 56, 2, 4, 2, 4));
    }

    private static boolean isSameGift(TL_stars.StarGift first, TL_stars.StarGift second) {
        if (first == second) return true;
        if (first == null || second == null) return false;
        if (first instanceof TL_stars.TL_starGiftUnique || second instanceof TL_stars.TL_starGiftUnique) {
            return first instanceof TL_stars.TL_starGiftUnique && second instanceof TL_stars.TL_starGiftUnique
                    && first.slug != null && first.slug.equalsIgnoreCase(second.slug);
        }
        return first.id == second.id;
    }

    private RippleDrawable giftSelector() {
        int accent = Theme.getColor(Theme.key_dialogTextBlue, resources);
        GradientDrawable selected = new GradientDrawable();
        selected.setCornerRadius(dp(14));
        selected.setColor((accent & 0x00ffffff) | 0x22000000);
        selected.setStroke(dp(2), accent);
        StateListDrawable fill = new StateListDrawable();
        fill.addState(new int[]{android.R.attr.state_selected}, selected);
        GradientDrawable unselected = new GradientDrawable();
        unselected.setCornerRadius(dp(14));
        unselected.setColor(0x107f8fa6);
        fill.addState(new int[0], unselected);
        return new RippleDrawable(ColorStateList.valueOf((accent & 0x00ffffff) | 0x35000000), fill, null);
    }

    private void cancelLookup() {
        generation++;
        if (requestId != 0) ConnectionsManager.getInstance(account).cancelRequest(requestId, true);
        requestId = 0;
        lookup.setEnabled(true);
    }

    private void lookup() {
        if (!active() || requestId != 0) return;
        String draft = link.getText().toString();
        String slug = GiftLink.slug(draft);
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
            if (token != generation || requestId == 0) return;
            requestId = 0;
            lookup.setEnabled(true);
            if (!active()) return;
            if (!draft.equals(link.getText().toString())) {
                // A slow lookup must not clear a newer draft or show a gift it did not request.
                caption.setText(current == null ? getString(R.string.ModChooseGift) : StarGiftSheet.getGiftName(current));
                return;
            }
            if (res instanceof TL_stars.TL_payments_uniqueStarGift result
                    && result.gift instanceof TL_stars.TL_starGiftUnique unique
                    && lookupMatchesGift(slug, unique)) {
                select(unique);
                link.setText("");
            } else caption.setText(getString(R.string.ModGiftUnavailable));
        }));
    }

    private static boolean lookupMatchesGift(String requestedSlug, TL_stars.StarGift gift) {
        return requestedSlug != null && gift != null && requestedSlug.equalsIgnoreCase(gift.slug);
    }

    @Override public void didReceivedNotification(int id, int account, Object... args) {
        if (id == NotificationCenter.appDidLogout) dialog.dismiss();
        else if (!closed) rebuild();
    }
}
