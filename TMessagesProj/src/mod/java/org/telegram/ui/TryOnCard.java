package org.telegram.ui;

import static org.telegram.messenger.AndroidUtilities.dp;
import static org.telegram.messenger.LocaleController.getString;
import static org.telegram.ui.Components.LayoutHelper.MATCH_PARENT;
import static org.telegram.ui.Components.LayoutHelper.WRAP_CONTENT;

import android.content.Context;
import android.os.Build;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.text.TextUtils;
import android.view.Gravity;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.core.graphics.ColorUtils;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.R;
import org.telegram.messenger.forkgram.ModPrivacy;
import org.telegram.tgnet.ConnectionsManager;
import org.telegram.tgnet.TLRPC;
import org.telegram.tgnet.tl.TL_stars;
import org.telegram.ui.Components.AvatarDrawable;
import org.telegram.ui.Components.BackupImageView;
import org.telegram.ui.Components.GiftTapAnimation;
import org.telegram.ui.Components.LayoutHelper;
import org.telegram.ui.Stars.StarGiftSheet;
import org.telegram.ui.Stars.StarsController;
import org.telegram.ui.Stars.StarsIntroActivity;

/** A separate, labelled preview. Never injects collectibles into Telegram's inventory or emoji status. */
final class TryOnCard extends FrameLayout {
    private final FrameLayout surface;
    private final BackupImageView avatar, pattern, tile;
    private final TextView title, name, tag, giftName;
    private int account, generation, requestId;
    private String fallback;
    private TryOnLook published;
    private Runnable cancelCatalog;
    private final Runnable catalogTimeout = this::onCatalogTimeout;
    private boolean resolved;

    private void onCatalogTimeout() {
        if (cancelCatalog == null) return;
        cancelCatalog.run();
        cancelCatalog = null;
        resolved = true;
        giftName.setText(getString(R.string.ModGiftUnavailable));
    }

    TryOnCard(Context context) {
        super(context);
        surface = new FrameLayout(context);
        surface.setClipToOutline(true);
        addView(surface, LayoutHelper.createFrame(MATCH_PARENT, WRAP_CONTENT, Gravity.CENTER, 0, 4, 0, 4));
        pattern = image();
        pattern.setRotation(-16);
        pattern.setAlpha(.09f);
        pattern.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        surface.addView(pattern, LayoutHelper.createFrameRelatively(152, 152, Gravity.BOTTOM | Gravity.END, 0, 0, -22, -24));

        LinearLayout body = new LinearLayout(context);
        body.setPadding(dp(16), dp(16), dp(16), dp(14));
        body.setOrientation(LinearLayout.VERTICAL);
        surface.addView(body, LayoutHelper.createFrame(MATCH_PARENT, WRAP_CONTENT));
        title = label(12, true);
        title.setTextColor(0xfff0e9ff);
        title.setSingleLine(false);
        title.setPaddingRelative(dp(10), dp(4), dp(10), dp(4));
        GradientDrawable badge = new GradientDrawable();
        badge.setCornerRadius(dp(10));
        badge.setColor(0xff3d3852);
        badge.setStroke(dp(1), 0xff6a607d);
        title.setBackground(badge);
        if (Build.VERSION.SDK_INT >= 28) title.setAccessibilityHeading(true);
        title.setText(getString(R.string.ModLookTitle));
        body.addView(title, LayoutHelper.createLinear(WRAP_CONTENT, WRAP_CONTENT, LayoutHelper.getAbsoluteGravityStart()));

        LinearLayout identity = row();
        avatar = image();
        avatar.setRoundRadius(dp(22));
        avatar.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        identity.addView(avatar, LayoutHelper.createLinear(44, 44));
        LinearLayout text = new LinearLayout(context);
        text.setOrientation(LinearLayout.VERTICAL);
        text.setPaddingRelative(dp(10), 0, 0, 0);
        name = label(20, true);
        text.addView(name);
        tag = label(14, false);
        tag.setTextColor(0xffe6ebf4);
        text.addView(tag);
        identity.addView(text, LayoutHelper.createLinear(0, WRAP_CONTENT, 1f));
        body.addView(identity, LayoutHelper.createLinear(MATCH_PARENT, WRAP_CONTENT, 0, 12, 0, 12));

        LinearLayout gift = row();
        gift.setMinimumHeight(dp(52));
        GradientDrawable well = new GradientDrawable();
        well.setColor(0x7a10131a);
        well.setCornerRadius(dp(12));
        gift.setBackground(well);
        gift.setPaddingRelative(dp(12), dp(7), dp(6), dp(7));
        LinearLayout labels = new LinearLayout(context);
        labels.setOrientation(LinearLayout.VERTICAL);
        TextView giftLabel = label(12, false);
        giftLabel.setTextColor(0xffe6ebf4);
        giftLabel.setText(getString(R.string.ModLookInventory));
        labels.addView(giftLabel);
        giftName = label(16, true);
        labels.addView(giftName);
        gift.addView(labels, LayoutHelper.createLinear(0, WRAP_CONTENT, 1f));
        tile = image();
        gift.addView(tile, LayoutHelper.createLinear(52, 52));
        body.addView(gift, LayoutHelper.createLinear(MATCH_PARENT, WRAP_CONTENT));
        GiftTapAnimation.bind(tile);
    }

    private LinearLayout row() {
        LinearLayout row = new LinearLayout(getContext());
        row.setGravity(Gravity.CENTER_VERTICAL);
        return row;
    }

    private TextView label(int size, boolean bold) {
        TextView text = new TextView(getContext());
        text.setTextColor(Color.WHITE);
        text.setTextSize(size);
        text.setGravity(LayoutHelper.getAbsoluteGravityStart() | Gravity.CENTER_VERTICAL);
        text.setMaxLines(2);
        text.setEllipsize(TextUtils.TruncateAt.END);
        if (bold) text.setTypeface(AndroidUtilities.bold());
        return text;
    }

    private BackupImageView image() {
        BackupImageView image = new BackupImageView(getContext());
        image.getImageReceiver().setAllowStartAnimation(false);
        image.getImageReceiver().setAllowStartLottieAnimation(false);
        image.getImageReceiver().setAllowDecodeSingleFrame(true);
        return image;
    }

    void bind(int account, TLRPC.User user, TLRPC.UserFull ignoredInfo, TryOnLook look) {
        cancel();
        this.account = account;
        this.published = look;
        fallback = ModPrivacy.getProfileName(account, user);
        if (user != null) ModPrivacy.bindAvatar(avatar, new AvatarDrawable(), account, user);
        else avatar.getImageReceiver().clearImage();
        for (BackupImageView image : new BackupImageView[]{pattern, tile}) {
            image.getImageReceiver().setCurrentAccount(account);
        }
        title.setText(getString(look == null ? R.string.ModLookTitle : R.string.ModLookSharedTitle));
        identity(look == null ? "" : look.name, look == null ? "" : look.tag);
        gift(null);
        resolved = look == null || look.gift.isEmpty();
        if (!resolved) {
            giftName.setText(getString(R.string.Loading));
            if (isAttachedToWindow()) resolve();
        }
    }

    void identity(String alias, String username) {
        name.setText(alias.isEmpty() ? fallback : alias);
        tag.setText(username);
        tag.setVisibility(username.isEmpty() ? GONE : VISIBLE);
    }

    void gift(TL_stars.StarGift gift) {
        TL_stars.starGiftAttributeBackdrop bg = gift == null ? null :
                StarsController.findAttribute(gift.attributes, TL_stars.starGiftAttributeBackdrop.class);
        TL_stars.starGiftAttributePattern symbol = gift == null ? null :
                StarsController.findAttribute(gift.attributes, TL_stars.starGiftAttributePattern.class);
        int start = bg != null ? bg.center_color : gift != null && gift.background != null
                ? gift.background.center_color : 0x4c4466;
        int end = bg != null ? bg.edge_color : gift != null && gift.background != null
                ? gift.background.edge_color : 0x232836;
        GradientDrawable cover = new GradientDrawable(GradientDrawable.Orientation.TR_BL, new int[]{
                ColorUtils.blendARGB(start | 0xff000000, 0xff201e29, .76f),
                ColorUtils.blendARGB(end | 0xff000000, 0xff141820, .84f)});
        cover.setCornerRadius(dp(20));
        cover.setStroke(dp(1), 0x3dffffff);
        surface.setBackground(cover);
        StarsIntroActivity.setGiftImage(pattern.getImageReceiver(), symbol != null ? symbol.document :
                gift != null ? gift.getDocument() : null, 112);
        StarsIntroActivity.setGiftImage(tile.getImageReceiver(), gift, 68);
        tile.setVisibility(gift == null ? GONE : VISIBLE);
        giftName.setText(gift == null ? getString(R.string.ModLookNoGift) : StarGiftSheet.getGiftName(gift));
    }

    private void resolve() {
        if (resolved || requestId != 0 || cancelCatalog != null) return;
        int token = ++generation;
        if (published.gift.startsWith("#")) {
            cancelCatalog = StarsController.getInstance(account).getStarGift(Long.parseLong(published.gift.substring(1)), value -> {
                if (token != generation) return;
                AndroidUtilities.cancelRunOnUIThread(catalogTimeout);
                resolved = true;
                gift(value);
            });
            if (!resolved) AndroidUtilities.runOnUIThread(catalogTimeout, 30_000L);
        } else {
            TL_stars.getUniqueStarGift req = new TL_stars.getUniqueStarGift();
            req.slug = published.gift;
            requestId = ConnectionsManager.getInstance(account).sendRequest(req, (res, error) ->
                    AndroidUtilities.runOnUIThread(() -> {
                        if (token != generation) return;
                        requestId = 0;
                        if (res instanceof TL_stars.TL_payments_uniqueStarGift result &&
                                result.gift instanceof TL_stars.TL_starGiftUnique unique &&
                                req.slug.equalsIgnoreCase(unique.slug)) {
                            resolved = true;
                            gift(unique);
                        } else giftName.setText(getString(R.string.ModGiftUnavailable));
                    }));
        }
    }

    private void cancel() {
        generation++;
        if (requestId != 0) ConnectionsManager.getInstance(account).cancelRequest(requestId, true);
        AndroidUtilities.cancelRunOnUIThread(catalogTimeout);
        if (cancelCatalog != null) cancelCatalog.run();
        cancelCatalog = null;
        requestId = 0;
    }

    @Override protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        if (published != null) resolve();
    }

    @Override protected void onDetachedFromWindow() {
        cancel();
        super.onDetachedFromWindow();
    }
}
