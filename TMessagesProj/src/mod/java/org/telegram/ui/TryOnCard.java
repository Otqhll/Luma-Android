package org.telegram.ui;

import static org.telegram.messenger.AndroidUtilities.dp;
import static org.telegram.messenger.LocaleController.getString;
import static org.telegram.ui.Components.LayoutHelper.MATCH_PARENT;
import static org.telegram.ui.Components.LayoutHelper.WRAP_CONTENT;

import android.content.Context;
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
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Components.AvatarDrawable;
import org.telegram.ui.Components.BackupImageView;
import org.telegram.ui.Components.GiftTapAnimation;
import org.telegram.ui.Components.LayoutHelper;
import org.telegram.ui.Stars.StarGiftSheet;
import org.telegram.ui.Stars.StarsController;
import org.telegram.ui.Stars.StarsIntroActivity;
import org.telegram.ui.Wallet.GramWallet;

/** A separate, labelled preview. Never injects collectibles into Telegram's inventory or emoji status. */
final class TryOnCard extends FrameLayout {
    private final FrameLayout surface;
    private final BackupImageView avatar, badge, pattern, tile;
    private final TextView name, tag, balance, giftName;
    private int account, generation, requestId;
    private String fallback;
    private TryOnLook published;
    private Runnable cancelCatalog;
    private boolean resolved;

    TryOnCard(Context context) {
        super(context);
        surface = new FrameLayout(context);
        surface.setClipToOutline(true);
        addView(surface, LayoutHelper.createFrame(MATCH_PARENT, WRAP_CONTENT, Gravity.CENTER, 8, 6, 8, 6));
        pattern = image(false);
        pattern.setRotation(-18);
        pattern.setAlpha(.2f);
        surface.addView(pattern, LayoutHelper.createFrame(152, 152, Gravity.TOP | Gravity.RIGHT, 0, -30, -22, 0));

        LinearLayout body = new LinearLayout(context);
        body.setPadding(dp(12), dp(10), dp(12), dp(10));
        body.setOrientation(LinearLayout.VERTICAL);
        surface.addView(body, LayoutHelper.createFrame(MATCH_PARENT, WRAP_CONTENT));
        TextView title = label(12, true);
        title.setText(getString(R.string.ModLookTitle));
        body.addView(title);
        LinearLayout identity = row();
        avatar = image(false);
        avatar.setRoundRadius(dp(23));
        identity.addView(avatar, LayoutHelper.createLinear(46, 46));
        LinearLayout text = new LinearLayout(context);
        text.setOrientation(LinearLayout.VERTICAL);
        LinearLayout nickname = row();
        name = label(18, true);
        nickname.addView(name, LayoutHelper.createLinear(WRAP_CONTENT, WRAP_CONTENT, 1f));
        badge = image(true);
        nickname.addView(badge, LayoutHelper.createLinear(30, 30));
        text.addView(nickname);
        tag = label(14, false);
        text.addView(tag);
        identity.addView(text, LayoutHelper.createLinear(0, WRAP_CONTENT, 1f, 10, 0, 0, 0));
        body.addView(identity, LayoutHelper.createLinear(MATCH_PARENT, WRAP_CONTENT, 0, 7, 0, 7));
        balance = label(12, true);
        balance.setCompoundDrawablesWithIntrinsicBounds(R.drawable.profile_balance_gram_color, 0, 0, 0);
        balance.setCompoundDrawablePadding(dp(5));
        balance.setPadding(dp(9), dp(4), dp(9), dp(4));
        balance.setBackground(Theme.createRoundRectDrawable(dp(16), 0x48000000));
        body.addView(balance, LayoutHelper.createLinear(WRAP_CONTENT, WRAP_CONTENT));

        LinearLayout inventory = row();
        inventory.setBackground(Theme.createRoundRectDrawable(dp(14), 0x48000000));
        tile = image(false);
        inventory.addView(tile, LayoutHelper.createLinear(46, 46, 5, 2, 5, 2));
        LinearLayout item = new LinearLayout(context);
        item.setOrientation(LinearLayout.VERTICAL);
        TextView inventoryLabel = label(11, false);
        inventoryLabel.setText(getString(R.string.ModLookInventory));
        item.addView(inventoryLabel);
        giftName = label(14, true);
        item.addView(giftName);
        inventory.addView(item, LayoutHelper.createLinear(0, WRAP_CONTENT, 1f, 4, 0, 6, 0));
        body.addView(inventory, LayoutHelper.createLinear(MATCH_PARENT, WRAP_CONTENT, 0, 8, 0, 0));
        GiftTapAnimation.bind(badge);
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
        text.setGravity(Gravity.CENTER_VERTICAL);
        text.setSingleLine(true);
        text.setEllipsize(TextUtils.TruncateAt.END);
        if (bold) text.setTypeface(AndroidUtilities.bold());
        return text;
    }

    private BackupImageView image(boolean animate) {
        BackupImageView image = new BackupImageView(getContext());
        if (!animate) {
            image.getImageReceiver().setAllowStartAnimation(false);
            image.getImageReceiver().setAllowStartLottieAnimation(false);
            image.getImageReceiver().setAllowDecodeSingleFrame(true);
        }
        return image;
    }

    void bind(int account, TLRPC.User user, TLRPC.UserFull info, TryOnLook look) {
        cancel();
        this.account = account;
        this.published = look;
        fallback = ModPrivacy.getProfileName(account, user);
        if (user != null) ModPrivacy.bindAvatar(avatar, new AvatarDrawable(), account, user);
        else avatar.getImageReceiver().clearImage();
        for (BackupImageView image : new BackupImageView[]{badge, pattern, tile}) {
            image.getImageReceiver().setCurrentAccount(account);
        }
        balance.setText(info == null || info.wallet_card == null || ModPrivacy.hideSensitiveData()
                ? "Gram  —" : "Gram  " + GramWallet.formatGramsBalance(info.wallet_card.balance, false));
        identity(look == null ? "" : look.name, look == null ? "" : look.tag);
        gift(null);
        resolved = look == null || look.gift.isEmpty();
        if (!resolved) {
            giftName.setText(look.gift);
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
                ? gift.background.center_color : 0x147d84;
        int end = bg != null ? bg.edge_color : gift != null && gift.background != null
                ? gift.background.edge_color : 0x162754;
        GradientDrawable cover = new GradientDrawable(GradientDrawable.Orientation.TR_BL, new int[]{
                ColorUtils.blendARGB(start | 0xff000000, Color.BLACK, .38f),
                ColorUtils.blendARGB(end | 0xff000000, Color.BLACK, .56f)});
        cover.setCornerRadius(dp(18));
        surface.setBackground(cover);
        StarsIntroActivity.setGiftImage(pattern.getImageReceiver(), symbol != null ? symbol.document :
                gift != null ? gift.getDocument() : null, 112);
        StarsIntroActivity.setGiftImage(badge.getImageReceiver(), gift, 34);
        StarsIntroActivity.setGiftImage(tile.getImageReceiver(), gift, 52);
        badge.setVisibility(gift == null ? GONE : VISIBLE);
        tile.setVisibility(gift == null ? GONE : VISIBLE);
        giftName.setText(gift == null ? getString(R.string.ModLookNoGift) : StarGiftSheet.getGiftName(gift));
    }

    private void resolve() {
        if (resolved || requestId != 0 || cancelCatalog != null) return;
        int token = ++generation;
        if (published.gift.startsWith("#")) {
            cancelCatalog = StarsController.getInstance(account).getStarGift(Long.parseLong(published.gift.substring(1)), value -> {
                if (token != generation) return;
                resolved = true;
                gift(value);
            });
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
