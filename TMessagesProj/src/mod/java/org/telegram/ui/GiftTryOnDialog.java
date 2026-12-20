package org.telegram.ui;

import static org.telegram.messenger.AndroidUtilities.dp;
import static org.telegram.messenger.LocaleController.getString;

import android.content.Context;
import android.content.SharedPreferences;
import android.content.res.ColorStateList;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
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
import android.widget.Button;
import android.widget.EditText;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.core.graphics.ColorUtils;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.LocaleController;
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
    private final TextView publish, unpublish, clearGift;
    private AlertDialog confirmation;
    private int bioRequest;
    private boolean saving;
    private final EditText name, tag, link;
    private final TextView caption, lookup, publishStatus;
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
        content.setLayoutDirection(LocaleController.isRTL ? View.LAYOUT_DIRECTION_RTL : View.LAYOUT_DIRECTION_LTR);
        content.setFocusableInTouchMode(true);
        content.setPadding(dp(20), 0, dp(20), dp(4));
        card = new TryOnCard(context, true);
        TLRPC.UserFull info = MessagesController.getInstance(account).getUserFull(owner);
        card.bind(account, user, info, null);
        content.addView(card, LayoutHelper.createLinear(MATCH, WRAP));
        content.addView(heading(R.string.ModTryOnIdentitySection), LayoutHelper.createLinear(MATCH, WRAP, 0, 10, 0, 8));
        AdaptivePair identity = new AdaptivePair(context, true);
        content.addView(identity, LayoutHelper.createLinear(MATCH, WRAP));
        name = input(R.string.ModTryName, 64);
        tag = input(R.string.ModTryTagHint, 32);
        identity.addView(name);
        identity.addView(tag);
        TextWatcher watcher = new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) {}
            @Override public void afterTextChanged(Editable s) {
                card.identity(name.getText().toString().trim(), tag.getText().toString().trim());
            }
        };
        name.addTextChangedListener(watcher);
        tag.addTextChangedListener(watcher);
        content.addView(heading(R.string.ModTryOnGiftSection), LayoutHelper.createLinear(MATCH, WRAP, 0, 18, 0, 4));
        caption = label(R.string.ModChooseGift);
        caption.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        content.addView(caption, LayoutHelper.createLinear(MATCH, WRAP, 0, 0, 0, 6));
        HorizontalScrollView scroll = new GiftRailScroller(context);
        scroll.setFillViewport(true);
        scroll.setHorizontalScrollBarEnabled(false);
        scroll.setHorizontalFadingEdgeEnabled(true);
        scroll.setFadingEdgeLength(dp(16));
        strip = new GiftRail(context);
        scroll.addView(strip);
        content.addView(scroll, LayoutHelper.createLinear(MATCH, WRAP));
        clearGift = action(R.string.ModTryOnClearGift, false);
        clearGift.setVisibility(View.GONE);
        clearGift.setOnClickListener(v -> {
            cancelLookup();
            select(null);
        });
        content.addView(clearGift, LayoutHelper.createLinear(MATCH, WRAP));
        content.addView(label(R.string.ModTryLocal), LayoutHelper.createLinear(MATCH, WRAP, 0, 6, 0, 0));
        AdaptivePair lookupBar = new AdaptivePair(context, false);
        link = input(R.string.ModGiftLink, 128);
        link.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        link.setOnEditorActionListener((field, actionId, event) -> {
            if (actionId != EditorInfo.IME_ACTION_DONE) return false;
            lookup();
            return true;
        });
        lookupBar.addView(link);
        lookup = action(R.string.ModTry, false);
        lookup.setOnClickListener(v -> lookup());
        lookupBar.addView(lookup);
        content.addView(lookupBar, LayoutHelper.createLinear(MATCH, WRAP, 0, 8, 0, 0));
        View divider = new View(context);
        divider.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        divider.setBackgroundColor(Theme.getColor(Theme.key_divider, resources));
        content.addView(divider, LayoutHelper.createLinear(MATCH, 1, 0, 16, 0, 0));
        content.addView(heading(R.string.ModTryOnBioSection), LayoutHelper.createLinear(MATCH, WRAP, 0, 14, 0, 8));
        publishStatus = label(R.string.Loading);
        publishStatus.setVisibility(View.GONE);
        publishStatus.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        content.addView(publishStatus, LayoutHelper.createLinear(MATCH, WRAP, 0, 0, 0, 6));
        publish = action(R.string.ModLookPublish, true);
        publish.setOnClickListener(v -> review(false));
        content.addView(publish, LayoutHelper.createLinear(MATCH, WRAP));
        unpublish = action(R.string.ModLookRemove, false);
        unpublish.setOnClickListener(v -> review(true));
        content.addView(unpublish, LayoutHelper.createLinear(MATCH, WRAP, 0, 2, 0, 0));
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
        int surface = Theme.getColor(Theme.key_windowBackgroundGray, resources);
        int subtleEdge = CustomUiDrawHelper.ensureContrast(
                Theme.getColor(Theme.key_dialogTextGray2, resources), surface, 3.0);
        StateListDrawable outline = new StateListDrawable();
        outline.addState(new int[]{android.R.attr.state_focused}, rounded(surface, accent(surface), 2));
        outline.addState(new int[0], rounded(surface, subtleEdge, 1));
        field.setBackground(outline);
        field.setTextColor(CustomUiDrawHelper.readableText(Theme.getColor(Theme.key_dialogTextBlack, resources), surface));
        field.setHintTextColor(CustomUiDrawHelper.readableText(Theme.getColor(Theme.key_dialogTextGray2, resources), surface));
        field.setSingleLine(true);
        field.setGravity(LayoutHelper.getAbsoluteGravityStart() | Gravity.CENTER_VERTICAL);
        field.setMinHeight(dp(48));
        field.setTextSize(15);
        field.setHint(getString(hint)); // Native editable semantics: announce the value rather than a static description.
        field.setPaddingRelative(dp(12), dp(7), dp(12), dp(7));
        field.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        field.setFilters(new InputFilter[]{new InputFilter.LengthFilter(limit)});
        field.setSaveEnabled(false);
        field.setImeOptions(EditorInfo.IME_ACTION_DONE);
        if (Build.VERSION.SDK_INT >= 26) {
            field.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO);
            field.setImeOptions(EditorInfo.IME_ACTION_DONE | EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING);
        }
        return field;
    }

    private TextView label(int res) {
        TextView text = new TextView(context);
        text.setGravity(LayoutHelper.getAbsoluteGravityStart() | Gravity.CENTER_VERTICAL);
        text.setTextColor(CustomUiDrawHelper.readableText(Theme.getColor(Theme.key_dialogTextGray2, resources),
                Theme.getColor(Theme.key_dialogBackground, resources)));
        text.setTextSize(14);
        text.setText(getString(res));
        return text;
    }

    private TextView heading(int res) {
        TextView text = label(res);
        text.setTypeface(AndroidUtilities.bold());
        text.setTextSize(16);
        text.setTextColor(CustomUiDrawHelper.readableText(Theme.getColor(Theme.key_dialogTextBlack, resources),
                Theme.getColor(Theme.key_dialogBackground, resources)));
        if (Build.VERSION.SDK_INT >= 28) text.setAccessibilityHeading(true);
        return text;
    }

    private int accent(int surface) {
        int base = Theme.getColor(Theme.key_dialogTextBlue, resources);
        return CustomUiDrawHelper.readableText(ColorUtils.blendARGB(base, 0xff9d8aff, .48f), surface);
    }

    private static GradientDrawable rounded(int fillColor, int stroke, int strokeWidth) {
        GradientDrawable shape = new GradientDrawable();
        shape.setCornerRadius(dp(12));
        shape.setColor(fillColor);
        if (strokeWidth != 0) shape.setStroke(dp(strokeWidth), stroke);
        return shape;
    }

    private Button action(int res, boolean primary) {
        int bg = Theme.getColor(Theme.key_dialogBackground, resources);
        int tint = accent(bg);
        int fill = primary ? ColorUtils.blendARGB(bg, tint, .18f) : bg;
        int ink = CustomUiDrawHelper.readableText(tint, fill);
        Button button = new Button(context);
        button.setStateListAnimator(null);
        button.setBackgroundTintList(null);
        button.setLetterSpacing(0f);
        button.setAllCaps(false);
        button.setText(getString(res));
        button.setTypeface(AndroidUtilities.bold());
        button.setTextSize(15);
        button.setGravity(Gravity.CENTER);
        button.setMinWidth(0);
        button.setMinimumWidth(0);
        button.setMinHeight(dp(48));
        button.setSingleLine(false);
        button.setPaddingRelative(dp(12), dp(8), dp(12), dp(8));
        button.setTextColor(new ColorStateList(new int[][]{new int[]{-android.R.attr.state_enabled}, new int[0]},
                new int[]{CustomUiDrawHelper.readableText(Theme.getColor(Theme.key_dialogTextGray2, resources), bg), ink}));
        StateListDrawable outline = new StateListDrawable();
        outline.addState(new int[]{android.R.attr.state_focused}, rounded(fill, ink, 2));
        outline.addState(new int[0], rounded(primary ? fill : Color.TRANSPARENT,
                ColorUtils.blendARGB(bg, tint, .36f), primary ? 1 : 0));
        button.setBackground(new RippleDrawable(ColorStateList.valueOf(ColorUtils.setAlphaComponent(ink, 42)),
                outline, rounded(Color.WHITE, 0, 0)));
        return button;
    }

    /** Measure actual translated labels and the available dialog width, including split screen / larger text. */
    private static final class AdaptivePair extends LinearLayout {
        private final boolean equalColumns;
        private Boolean stacked;
        private boolean mirrored;

        AdaptivePair(Context context, boolean equalColumns) {
            super(context);
            this.equalColumns = equalColumns;
            setBaselineAligned(false);
            setGravity(Gravity.CENTER_VERTICAL);
        }

        private int desired(TextView child) {
            CharSequence label = child instanceof EditText ? child.getHint() : child.getText();
            return Math.max(dp(48), (int) Math.ceil(child.getPaint().measureText(label.toString()))
                    + child.getCompoundPaddingLeft() + child.getCompoundPaddingRight() + dp(4));
        }

        @Override protected void onMeasure(int widthSpec, int heightSpec) {
            if (getChildCount() == 2) {
                TextView first = (TextView) getChildAt(0), second = (TextView) getChildAt(1);
                int left = desired(first), right = desired(second), gap = dp(8);
                int width = MeasureSpec.getSize(widthSpec) - getPaddingLeft() - getPaddingRight();
                boolean narrow = MeasureSpec.getMode(widthSpec) != MeasureSpec.UNSPECIFIED
                        && !fits(width, left, right, gap, equalColumns);
                if (stacked == null || stacked != narrow || mirrored != LocaleController.isRTL) {
                    stacked = narrow;
                    mirrored = LocaleController.isRTL;
                    setOrientation(narrow ? VERTICAL : HORIZONTAL);
                    LayoutParams one = new LayoutParams(narrow ? MATCH : 0, WRAP, narrow ? 0f : 1f);
                    LayoutParams two = new LayoutParams(narrow ? MATCH : equalColumns ? 0 : WRAP, WRAP,
                            !narrow && equalColumns ? 1f : 0f);
                    if (narrow) two.topMargin = gap;
                    else if (mirrored) two.rightMargin = gap;
                    else two.leftMargin = gap;
                    first.setLayoutParams(one);
                    second.setLayoutParams(two);
                }
            }
            super.onMeasure(widthSpec, heightSpec);
        }

        @Override protected void onLayout(boolean changed, int left, int top, int right, int bottom) {
            if (!LocaleController.isRTL || getLayoutDirection() == View.LAYOUT_DIRECTION_RTL
                    || !Boolean.FALSE.equals(stacked) || getChildCount() != 2) {
                super.onLayout(changed, left, top, right, bottom);
                return;
            }
            // Telegram's manifest opts out of Android RTL. Mirror the row with the app's locale
            // without reordering focus targets or replacing a focused input while resizing.
            int x = right - left - getPaddingRight();
            for (int i = 0; i < getChildCount(); i++) {
                View child = getChildAt(i);
                LayoutParams params = (LayoutParams) child.getLayoutParams();
                x -= params.rightMargin;
                int y = (bottom - top - child.getMeasuredHeight()) / 2;
                child.layout(x - child.getMeasuredWidth(), y, x, y + child.getMeasuredHeight());
                x -= child.getMeasuredWidth() + params.leftMargin;
            }
        }

        private static boolean fits(int width, int left, int right, int gap, boolean equalColumns) {
            return width >= gap + (equalColumns ? 2 * Math.max(left, right) : left + right);
        }
    }

    private void select(TL_stars.StarGift gift) {
        current = gift;
        for (int i = 0; i < strip.getChildCount(); i++) {
            View item = strip.getChildAt(i);
            item.setSelected(item.getTag() instanceof TL_stars.StarGift candidate && isSameGift(candidate, current));
        }
        card.gift(gift);
        clearGift.setVisibility(gift == null ? View.GONE : View.VISIBLE);
        caption.setText(gift == null ? getString(R.string.ModChooseGift) : StarGiftSheet.getGiftName(gift));
    }

    private boolean active() {
        return !closed && ModPrivacy.isVisibleActivatedAccount(account)
                && UserConfig.getInstance(account).getClientUserId() == owner;
    }

    private void refreshActions() {
        boolean accessible = active();
        boolean bioBusy = saving || bioRequest != 0 || confirmation != null;
        lookup.setEnabled(accessible && !bioBusy && requestId == 0);
        publish.setEnabled(accessible && !bioBusy && requestId == 0);
        unpublish.setEnabled(accessible && !bioBusy && requestId == 0);
    }

    private void bioStatus(int res) {
        publishStatus.setVisibility(View.VISIBLE);
        publishStatus.setText(getString(res));
    }

    private void readBio(Consumer<String> done) {
        TLRPC.TL_users_getFullUser request = new TLRPC.TL_users_getFullUser();
        request.id = new TLRPC.TL_inputUserSelf();
        bioStatus(R.string.Loading);
        bioRequest = ConnectionsManager.getInstance(account).sendRequest(request, (res, error) ->
                AndroidUtilities.runOnUIThread(() -> {
                    bioRequest = 0;
                    refreshActions();
                    if (!active()) return;
                    if (res instanceof TLRPC.TL_users_userFull info && info.full_user != null && info.full_user.id == owner) {
                        String about = info.full_user.about;
                        done.accept(about == null ? "" : about);
                    } else bioStatus(R.string.ModLookFailed);
                }));
        refreshActions();
    }

    private void review(boolean remove) {
        if (!active() || saving || bioRequest != 0 || requestId != 0 || confirmation != null) return;
        if (ModPrivacy.hideSensitiveData()) {
            bioStatus(R.string.ModLookPrivate);
            return;
        }
        String id = current == null ? "" : current instanceof TL_stars.TL_starGiftUnique
                ? current.slug : "#" + current.id;
        TryOnLook look = TryOnLook.create(id, tag.getText().toString().trim(), name.getText().toString().trim());
        if (!remove && look == null) {
            bioStatus(R.string.ModLookInvalid);
            return;
        }
        AndroidUtilities.hideKeyboard(link);
        readBio(before -> {
            String after = remove ? TryOnLook.without(before)
                    : look.applyTo(before, MessagesController.getInstance(account).getAboutLimit());
            if (after == null || before.equals(after)) {
                bioStatus(after == null ? R.string.ModLookLong : R.string.ModLookUnchanged);
                return;
            }
            publishStatus.setVisibility(View.GONE);
            confirmation = new AlertDialog.Builder(context, resources)
                    .setTitle(getString(R.string.ModLookReview))
                    .setMessage(getString(R.string.ModLookNotice) + "\n\n" +
                            (after.isEmpty() ? getString(R.string.ModLookEmpty) : after))
                    .setNegativeButton(getString(R.string.Cancel), null)
                    .setPositiveButton(getString(R.string.Save), (d, which) -> {
                        if (!active() || ModPrivacy.hideSensitiveData()) return;
                        // Do not overwrite an edit from another device while the preview was open.
                        readBio(latest -> {
                            if (!before.equals(latest)) bioStatus(R.string.ModLookChanged);
                            else saveBio(after);
                        });
                    }).create();
            DialogCapturePolicy.inherit(confirmation, context);
            confirmation.setOnDismissListener(d -> {
                confirmation = null;
                refreshActions();
            });
            refreshActions();
            confirmation.show();
        });
    }

    private void saveBio(String about) {
        if (!active() || saving || ModPrivacy.hideSensitiveData()) return;
        saving = true;
        refreshActions();
        TL_account.updateProfile update = new TL_account.updateProfile();
        update.flags = 4; // Only the bio. Never modify real names, usernames, gifts or wallet data.
        update.about = about;
        ConnectionsManager.getInstance(account).sendRequest(update, (res, error) -> AndroidUtilities.runOnUIThread(() -> {
            saving = false;
            refreshActions();
            if (UserConfig.getInstance(account).getClientUserId() != owner) return;
            if (error != null || !(res instanceof TLRPC.User user) || user.id != owner) {
                if (active()) bioStatus(R.string.ModLookFailed);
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
                bioStatus(R.string.ModLookSaved);
            }
        }));
    }

    private void rebuild() {
        View focused = strip.findFocus();
        TL_stars.StarGift focusedGift = focused != null && focused.getTag() instanceof TL_stars.StarGift value
                ? value : null;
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
        // Do not repeat the NFT placeholder or leave a blank carousel when the catalog is empty.
        strip.setVisibility(ids.isEmpty() ? View.GONE : View.VISIBLE);
        if (focusedGift != null) {
            for (int i = 0; i < strip.getChildCount(); i++) {
                View item = strip.getChildAt(i);
                if (item.getTag() instanceof TL_stars.StarGift gift && isSameGift(gift, focusedGift)) {
                    item.requestFocus();
                    break;
                }
            }
        }
    }

    private void add(TL_stars.StarGift gift, HashSet<Long> ids) {
        if (gift == null || gift.getDocument() == null || !ids.add(gift.id)) return;
        BackupImageView item = new GiftTile(context, accent(Theme.getColor(Theme.key_dialogBackground, resources)));
        item.getImageReceiver().setCurrentAccount(account);
        item.getImageReceiver().setAllowStartAnimation(false);
        item.getImageReceiver().setAllowStartLottieAnimation(false);
        item.getImageReceiver().setAllowDecodeSingleFrame(true);
        StarsIntroActivity.setGiftImage(item.getImageReceiver(), gift, 54);
        item.setContentDescription(StarGiftSheet.getGiftName(gift));
        item.setTag(gift);
        item.setFocusable(true);
        item.setBackground(giftSelector());
        item.setSelected(isSameGift(gift, current));
        item.setOnClickListener(v -> {
            cancelLookup();
            select(isSameGift(gift, current) ? null : gift);
        });
        strip.addView(item, LayoutHelper.createLinear(56, 56, 2, 4, 2, 4));
    }

    /** Android-native RTL when available; Telegram locales also work with the manifest default. */
    private static final class GiftRail extends LinearLayout {
        GiftRail(Context context) {
            super(context);
            setOrientation(HORIZONTAL);
        }

        @Override protected void onLayout(boolean changed, int left, int top, int right, int bottom) {
            super.onLayout(changed, left, top, right, bottom);
            if (!LocaleController.isRTL || getLayoutDirection() == LAYOUT_DIRECTION_RTL) return;
            final int width = right - left;
            for (int i = 0; i < getChildCount(); i++) {
                final View gift = getChildAt(i);
                final int physicalLeft = TryOnRailGeometry.mirror(width, gift.getLeft(), gift.getWidth());
                gift.layout(physicalLeft, gift.getTop(), physicalLeft + gift.getWidth(), gift.getBottom());
            }
        }
    }

    private static final class GiftRailScroller extends HorizontalScrollView {
        private int oldRange;

        GiftRailScroller(Context context) {
            super(context);
        }

        @Override protected void onLayout(boolean changed, int left, int top, int right, int bottom) {
            final int before = getScrollX();
            super.onLayout(changed, left, top, right, bottom);
            if (getChildCount() == 0) {
                oldRange = 0;
                return;
            }
            final View strip = getChildAt(0);
            final int range = strip.getVisibility() == GONE ? 0
                    : Math.max(0, strip.getWidth() - getWidth());
            if (LocaleController.isRTL && getLayoutDirection() != LAYOUT_DIRECTION_RTL
                    && range != oldRange && strip.findFocus() == null) {
                // Initial load starts at logical start (right); new catalog entries do not jump
                // the user to the opposite end. Focused tiles retain Android's own scroll target.
                scrollTo(TryOnRailGeometry.restoreLogicalStart(oldRange, before, range), 0);
            }
            oldRange = range;
        }
    }

    /** A shape as well as color marks selection; the View also exposes its native selected state. */
    private static final class GiftTile extends BackupImageView {
        private final Paint mark = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path tick = new Path();
        private final int fill, ink;

        GiftTile(Context context, int fill) {
            super(context);
            this.fill = fill;
            ink = CustomUiDrawHelper.contrastText(fill);
            tick.moveTo(-dp(4), 0);
            tick.lineTo(-dp(1), dp(3));
            tick.lineTo(dp(4), -dp(3));
            mark.setStrokeWidth(dp(2));
            mark.setStrokeCap(Paint.Cap.ROUND);
            mark.setStrokeJoin(Paint.Join.ROUND);
        }

        @Override protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            if (!isSelected()) return;
            int edge = dp(10);
            int x = LocaleController.isRTL ? edge : getWidth() - edge;
            int restore = canvas.save();
            canvas.translate(x, edge);
            mark.setColor(fill);
            mark.setStyle(Paint.Style.FILL);
            canvas.drawCircle(0, 0, dp(8), mark);
            mark.setColor(ink);
            mark.setStyle(Paint.Style.STROKE);
            canvas.drawPath(tick, mark);
            canvas.restoreToCount(restore);
        }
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
        int accent = accent(Theme.getColor(Theme.key_dialogBackground, resources));
        GradientDrawable selected = new GradientDrawable();
        selected.setCornerRadius(dp(14));
        selected.setColor((accent & 0x00ffffff) | 0x22000000);
        selected.setStroke(dp(2), accent);
        StateListDrawable fill = new StateListDrawable();
        fill.addState(new int[]{android.R.attr.state_selected, android.R.attr.state_focused},
                rounded((accent & 0x00ffffff) | 0x38000000, accent, 3));
        fill.addState(new int[]{android.R.attr.state_selected}, selected);
        GradientDrawable unselected = new GradientDrawable();
        unselected.setCornerRadius(dp(14));
        unselected.setColor(0x107f8fa6);
        fill.addState(new int[]{android.R.attr.state_focused}, rounded(0x107f8fa6, accent, 2));
        fill.addState(new int[0], unselected);
        return new RippleDrawable(ColorStateList.valueOf((accent & 0x00ffffff) | 0x35000000), fill, null);
    }

    private void cancelLookup() {
        generation++;
        if (requestId != 0) ConnectionsManager.getInstance(account).cancelRequest(requestId, true);
        requestId = 0;
        refreshActions();
    }

    private void lookup() {
        if (!active() || requestId != 0 || saving || bioRequest != 0 || confirmation != null) return;
        String draft = link.getText().toString();
        String slug = GiftLink.slug(draft);
        if (slug == null) {
            link.setError(getString(R.string.ModTryOnInvalidLink));
            return;
        }
        link.setError(null);
        AndroidUtilities.hideKeyboard(link);
        TL_stars.getUniqueStarGift req = new TL_stars.getUniqueStarGift();
        req.slug = slug;
        caption.setText(getString(R.string.Loading));
        int token = ++generation;
        requestId = ConnectionsManager.getInstance(account).sendRequest(req, (res, err) -> AndroidUtilities.runOnUIThread(() -> {
            if (token != generation || requestId == 0) return;
            requestId = 0;
            refreshActions();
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
        refreshActions();
    }

    private static boolean lookupMatchesGift(String requestedSlug, TL_stars.StarGift gift) {
        return requestedSlug != null && gift != null && requestedSlug.equalsIgnoreCase(gift.slug);
    }

    @Override public void didReceivedNotification(int id, int account, Object... args) {
        if (id == NotificationCenter.appDidLogout) dialog.dismiss();
        else if (!closed) rebuild();
    }
}
