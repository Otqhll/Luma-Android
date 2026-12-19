package org.telegram.ui;

import static org.telegram.messenger.LocaleController.getString;

import android.app.Activity;
import android.widget.Toast;

import java.util.ArrayList;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.ApplicationLoader;
import org.telegram.messenger.SharedConfig;
import org.telegram.messenger.forkgram.ModPrivacy;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.NotificationCenter;
import org.telegram.messenger.R;
import org.telegram.messenger.UserConfig;
import org.telegram.messenger.forkgram.ModOptionOverride;
import org.telegram.messenger.forkgram.PersonalOption;
import org.telegram.ui.ActionBar.AlertDialog;
import org.telegram.ui.ActionBar.BaseFragment;
import org.telegram.ui.Components.BulletinFactory;
import org.telegram.ui.Components.DialogCapturePolicy;

/** User-chosen single override. Never clears a section, notification consent, or account data. */
final class ModPersonalOptionReset {
    private ModPersonalOptionReset() {}

    static boolean hasSaved() {
        for (PersonalOption option : PersonalOption.values()) if (option.savedOverride() != null) return true;
        return false;
    }

    private static int label(PersonalOption option) {
        return switch (option) {
            case MUSIC_TITLE_SWIPE -> R.string.ModMusicTitleSwipe;
            case HOME_DOWNLOADS_SHORTCUT -> R.string.ModHomeDownloadsShortcut;
            case HOME_ARCHIVE_SHORTCUT -> R.string.ModHomeArchiveShortcut;
            case HIDE_HOME_STORIES -> R.string.ModHideHomeStories;
            case HIDE_HOME_COMPOSE -> R.string.ModHideHomeCompose;
            case TAP_ONLY_FOLDERS -> R.string.ModTapOnlyFolders;
            case COMPACT_UNREAD_BADGES -> R.string.ModCompactUnreadBadges;
            case COMPACT_CHAT_STICKERS -> R.string.ModCompactChatStickers;
            case FIRST_MESSAGE -> R.string.ModFirstMessage;
            case COPY_PEER_ID -> R.string.ModCopyPeerId;
            case MESSAGE_SECONDS -> R.string.ModMessageSeconds;
            case CONTACT_PHONE_SHARE_UNCHECKED -> R.string.ModContactPhoneShareUnchecked;
            case CONFIRM_CALLS -> R.string.ModConfirmCalls;
            case BLOCK_DOUBLE_TAP -> R.string.ModBlockDoubleTap;
            case BLOCK_NEXT_SWIPE -> R.string.ModBlockNextSwipe;
            case MESSAGE_DETAILS -> R.string.ModMessageDetails;
            case QUICK_ACCESS -> R.string.ModChatShortcuts;
            case HIDE_KEYBOARD_SCROLL -> R.string.ModScrollKeyboard;
            case KEEP_CHAT_AWAKE -> R.string.ModKeepChatAwake;
            case NO_LINK_PREVIEWS -> R.string.ModNoPreviews;
            case REMOVE_ONE_RECENT_EMOJI -> R.string.ModRemoveOneRecentEmoji;
            case CONFIRM_STICKER -> R.string.ModConfirmSticker;
            case CONFIRM_GIF -> R.string.ModConfirmGif;
            case PROFILE_CARDS -> R.string.ModProfilesCards;
            case FAST_NOTIFICATIONS -> R.string.ModFastNotifications;
            case CHANNEL_WALLPAPER -> R.string.ModChannelWallpaper;
            case GIFT_ANIMATIONS -> R.string.ModGiftAnimations;
        };
    }

    private static long user(int account) {
        return UserConfig.isValidAccount(account) ? UserConfig.getInstance(account).getClientUserId() : 0;
    }

    private static boolean current(BaseFragment host, Activity owner, int account, long uid) {
        return uid != 0 && uid == user(account) && ModDialogChoices.isCurrentOwner(host, owner, account)
                && ModPrivacy.isVisibleActivatedAccount(account) && !ApplicationLoader.mainInterfacePaused
                && !SharedConfig.appLocked && !SharedConfig.isWaitingForPasscodeEnter
                && (SharedConfig.passcodeHash.isEmpty() || !AndroidUtilities.needShowPasscode());
    }

    static void show(BaseFragment host, Activity owner, int account) {
        long uid = user(account);
        if (!current(host, owner, account, uid)) return;
        ArrayList<CharSequence> labels = new ArrayList<>();
        ArrayList<PersonalOption> options = new ArrayList<>();
        ArrayList<ModOptionOverride.Saved> saved = new ArrayList<>();
        for (PersonalOption option : PersonalOption.values()) {
            ModOptionOverride.Saved override = option.savedOverride();
            if (override == null) continue;
            options.add(option);
            saved.add(override);
            labels.add(LocaleController.formatString(R.string.LumaResetPickState,
                    getString(override.value ? R.string.NotificationsOn : R.string.NotificationsOff), getString(label(option))));
        }
        if (options.isEmpty()) {
            Toast.makeText(owner, getString(R.string.ModResetEmpty), Toast.LENGTH_SHORT).show();
            return;
        }
        AlertDialog picker = new AlertDialog.Builder(owner, host.getResourceProvider())
                .setTitle(getString(R.string.LumaResetOneTitle))
                .setItems(labels.toArray(new CharSequence[0]), (dialog, index) -> {
                    if (!(dialog instanceof AlertDialog alert) || host.getVisibleDialog() != alert
                            || !current(host, owner, account, uid) || !ModDialogChoices.acceptsClick(host, owner, account, alert)
                            || index < 0 || index >= options.size()) return;
                    confirm(host, owner, account, uid, options.get(index), saved.get(index));
                }).setNegativeButton(getString(R.string.Cancel), null).create();
        DialogCapturePolicy.inherit(picker, owner);
        host.showDialog(picker);
    }

    /** Direct action on a current, visible optional switch; does not change anything until confirmed. */
    static boolean showFor(BaseFragment host, PersonalOption option) {
        if (host == null || option == null || !host.isLastFragment()) return false;
        Activity owner = host.getParentActivity();
        int account = host.getCurrentAccount();
        long uid = user(account);
        if (!current(host, owner, account, uid)
                || host.getVisibleDialog() != null && host.getVisibleDialog().isShowing()) return false;
        ModOptionOverride.Saved saved = option.savedOverride();
        return saved != null && confirm(host, owner, account, uid, option, saved);
    }

    private static boolean confirm(BaseFragment host, Activity owner, int account, long uid,
                                PersonalOption option, ModOptionOverride.Saved saved) {
        String name = getString(label(option));
        AlertDialog confirm = new AlertDialog.Builder(owner, host.getResourceProvider())
                .setTitle(name)
                .setMessage(getString(saved.value ? R.string.LumaResetOneConfirm : R.string.LumaResetOneAlreadyOff))
                .setNegativeButton(getString(R.string.Cancel), null)
                .setPositiveButton(getString(R.string.Reset), (dialog, which) -> {
                    if (host.getVisibleDialog() != dialog || !current(host, owner, account, uid)
                            || !ModDialogChoices.acceptsClick(host, owner, account, dialog)) return;
                    ModOptionOverride.Undo undo = saved.reset();
                    if (undo == null) { changed(owner); return; }
                    refresh(option);
                    BulletinFactory.of(host).createUndoBulletin(
                            LocaleController.formatString(R.string.LumaResetOneDone, name), () -> {
                                if (!current(host, owner, account, uid) || !host.isLastFragment()) return;
                                if (undo.restore()) refresh(option); else changed(owner);
                            }, null).show();
                }).create();
        DialogCapturePolicy.inherit(confirm, owner);
        if (host.showDialog(confirm) == null) return false;
        confirm.redPositive();
        return true;
    }

    private static void changed(Activity owner) {
        Toast.makeText(owner, getString(R.string.LumaResetOneChanged), Toast.LENGTH_LONG).show();
    }

    private static void refresh(PersonalOption option) {
        NotificationCenter.getGlobalInstance().postNotificationName(NotificationCenter.customUiStyleChangedFork);
        if (option == PersonalOption.CHANNEL_WALLPAPER) {
            NotificationCenter.getGlobalInstance().postNotificationName(NotificationCenter.mainScreenBgChangedFork);
        }
    }
}
