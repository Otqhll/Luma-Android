package org.telegram.ui;

import static org.telegram.messenger.LocaleController.getString;

import android.app.Activity;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.text.TextUtils;
import android.view.View;

import androidx.core.graphics.ColorUtils;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.ApplicationLoader;
import org.telegram.messenger.ChatObject;
import org.telegram.messenger.MessageObject;
import org.telegram.messenger.R;
import org.telegram.messenger.SharedConfig;
import org.telegram.messenger.UserConfig;
import org.telegram.messenger.UserObject;
import org.telegram.messenger.forkgram.ChatBookmarkIndex;
import org.telegram.messenger.forkgram.ModPrivacy;
import org.telegram.tgnet.TLRPC;
import org.telegram.ui.ActionBar.AlertDialog;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Components.BulletinFactory;
import org.telegram.ui.Components.CustomUiDrawHelper;
import org.telegram.ui.Components.DialogCapturePolicy;

import java.util.List;

/** One local numeric marker per ordinary chat; no cloud sync, message copy or automatic fetch. */
final class LumaChatBookmark {
    private static final String KEY = "luma_chat_bookmarks_v1";

    private LumaChatBookmark() {}

    // UserConfig's app-private per-account preferences are cleared by the normal logout path.
    private static SharedPreferences prefs(int account) {
        return UserConfig.getInstance(account).getPreferences();
    }

    private static ChatBookmarkIndex read(int account) {
        try {
            return new ChatBookmarkIndex(prefs(account).getStringSet(KEY, null));
        } catch (ClassCastException invalidPreference) {
            return new ChatBookmarkIndex(null);
        }
    }

    private static void write(int account, ChatBookmarkIndex index) {
        var entries = index.entries();
        SharedPreferences.Editor edit = prefs(account).edit();
        if (entries.isEmpty()) edit.remove(KEY);
        else edit.putStringSet(KEY, entries);
        edit.apply();
    }

    static boolean allowsPeer(ChatActivity host, TLRPC.Chat currentChat, TLRPC.User currentUser, TLRPC.UserFull userInfo) {
        if (host == null) return false;
        long dialog = host.getDialogId();
        if (!host.canNavigateHistory() || host.isPeerNoForwards() || dialog == 777000 || dialog == UserObject.VERIFY) return false;
        if (currentChat != null) {
            TLRPC.Chat latest = host.getMessagesController().getChat(currentChat.id);
            if (latest == null) latest = currentChat;
            return dialog == -latest.id && !latest.forum && latest.migrated_to == null
                    && !ChatObject.isNotInChat(latest) && !host.getMessagesController().isChatNoForwards(latest)
                    && TextUtils.isEmpty(host.getMessagesController().getRestrictionReason(latest.restriction_reason));
        }
        if (currentUser == null || currentUser.self || dialog != currentUser.id) return false;
        TLRPC.UserFull latest = host.getMessagesController().getUserFull(currentUser.id);
        TLRPC.UserFull resolved = latest != null ? latest : userInfo;
        return resolved != null && !host.getMessagesController().isUserNoForwards(resolved)
                && TextUtils.isEmpty(host.getMessagesController().getRestrictionReason(currentUser.restriction_reason));
    }

    static boolean active(ChatActivity host) {
        if (host == null) return false;
        int account = host.getCurrentAccount();
        return host.canUseLumaBookmarkPeer() && host.isLastFragment()
                && ModDialogChoices.isCurrentOwner(host, host.getParentActivity(), account)
                && ModPrivacy.isVisibleActivatedAccount(account)
                && !ApplicationLoader.mainInterfacePaused && !SharedConfig.appLocked
                && !SharedConfig.isWaitingForPasscodeEnter
                && (SharedConfig.passcodeHash.isEmpty() || !AndroidUtilities.needShowPasscode());
    }

    static boolean allowsMessage(ChatActivity host, MessageObject item) {
        return item != null && item.getGroupId() == 0 && !item.isSending() && !item.isSendError()
                && MessageTools.allowsMessageContentTools(host, item);
    }

    static boolean canOffer(ChatActivity host, MessageObject item) {
        return active(host) && allowsMessage(host, item);
    }

    static int stored(ChatActivity host) {
        return read(host.getCurrentAccount()).get(host.getDialogId());
    }

    static void set(ChatActivity host, MessageObject message) {
        if (!canOffer(host, message) || host.lumaBookmarkLoadedMessage(message.getId()) != message) return;
        int account = host.getCurrentAccount();
        ChatBookmarkIndex index = read(account);
        if (!index.put(host.getDialogId(), message.getId())) {
            notice(host, R.string.LumaChatBookmarkLimit);
            return;
        }
        write(account, index);
        View view = host.getFragmentView();
        if (view != null) CustomUiDrawHelper.performHaptic(view, false);
        notice(host, R.string.LumaChatBookmarkSaved);
    }

    static void clearKnown(ChatActivity host, int expected) {
        if (active(host)) clearAuthoritativeDeletion(host, expected);
    }

    // Background history updates may remove an exact marker without opening its dialog or showing a bulletin.
    static void clearAuthoritativeDeletion(ChatActivity host, int expected) {
        if (host == null || expected <= 0) return;
        int account = host.getCurrentAccount();
        ChatBookmarkIndex index = read(account);
        if (index.remove(host.getDialogId(), expected)) write(account, index);
    }

    record Jump(Activity owner, int account, long self, long dialog, int message, int queryIndex) {
        boolean isCurrent(ChatActivity host) {
            return self != 0 && ModDialogChoices.isCurrentOwner(host, owner, account)
                    && self == UserConfig.getInstance(account).getClientUserId()
                    && host.getDialogId() == dialog && active(host) && stored(host) == message;
        }
        MessageObject targetIn(List<MessageObject> results) {
            if (results == null) return null;
            for (MessageObject item : results) {
                if (item != null && item.getId() == message && item.getDialogId() == dialog
                        && item.currentAccount == account) return item;
            }
            return null;
        }
    }

    static Jump request(ChatActivity host, int message, int queryIndex) {
        return new Jump(host.getParentActivity(), host.getCurrentAccount(), host.getUserConfig().getClientUserId(),
                host.getDialogId(), message, queryIndex);
    }

    static void show(ChatActivity host) {
        if (!active(host)) return;
        int marker = stored(host);
        CompactDialogHeading title = CompactDialogHeading.forHost(host, R.string.LumaChatBookmarkTitle);
        String message = getString(marker == 0 ? R.string.LumaChatBookmarkEmpty : R.string.LumaChatBookmarkLocal);
        AlertDialog.Builder builder = title.header(
                new AlertDialog.Builder(host.getParentActivity(), host.getResourceProvider()), message)
                .setNegativeButton(getString(R.string.Close), null);
        if (marker != 0) {
            Jump target = request(host, marker, -1);
            builder.setItems(new String[] { getString(R.string.LumaChatBookmarkJump), getString(R.string.LumaChatBookmarkRemove) },
                    new int[] { R.drawable.msg_go_up, R.drawable.msg_delete }, (d, index) -> {
                        if (!(d instanceof AlertDialog dialog) || dialog != host.getVisibleDialog()
                                || !ModDialogChoices.acceptsClick(host, target.owner(), target.account(), dialog)
                                || !target.isCurrent(host)) return;
                        if (index == 1) {
                            clearKnown(host, marker);
                            View view = host.getFragmentView();
                            if (view != null) CustomUiDrawHelper.performHaptic(view, false);
                            notice(host, R.string.LumaChatBookmarkRemoved);
                        } else if (index == 0) {
                            host.jumpToLumaBookmark(marker);
                        }
                    });
        }
        AlertDialog dialog = builder.create();
        DialogCapturePolicy.inherit(dialog, host.getParentActivity());
        if (host.showDialog(dialog) == null) return;
        title.afterShow(dialog);
        if (marker != 0) {
            Theme.ResourcesProvider provider = host.getResourceProvider();
            int rawBg = Theme.getColor(Theme.key_dialogBackground, provider);
            int opaqueBg = Color.alpha(rawBg) == 255 ? rawBg
                    : ColorUtils.compositeColors(rawBg, ColorUtils.setAlphaComponent(Theme.getColor(Theme.key_windowBackgroundWhite, provider), 255));
            int redInk = CustomUiDrawHelper.readableText(Theme.getColor(Theme.key_text_RedBold, provider), opaqueBg);
            dialog.setItemColor(1, redInk, redInk);
        }
    }

    static void notice(ChatActivity host, int text) {
        if (!BulletinFactory.canShowBulletin(host)) return;
        int icon;
        if (text == R.string.LumaChatBookmarkSaved) icon = R.raw.contact_check;
        else if (text == R.string.LumaChatBookmarkRemoved) icon = R.raw.ic_delete;
        else if (text == R.string.LumaChatBookmarkUnavailable) icon = R.raw.error;
        else icon = R.raw.info;
        BulletinFactory.of(host).createSimpleBulletin(icon, getString(text)).show();
    }
}
