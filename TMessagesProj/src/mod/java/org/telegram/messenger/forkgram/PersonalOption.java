package org.telegram.messenger.forkgram;

import static org.telegram.messenger.forkgram.ModPreferenceKeys.*;

import android.content.SharedPreferences;

import org.telegram.messenger.MessagesController;
import org.telegram.messenger.R;

/** Global switches shared by the mod screen and the Telegram entry points. */
public enum PersonalOption {
    MUSIC_TITLE_SWIPE(P_MUSIC_TITLE_SWIPE),
    HOME_DOWNLOADS_SHORTCUT(P_HOME_DOWNLOADS_SHORTCUT),
    HOME_ARCHIVE_SHORTCUT(P_HOME_ARCHIVE_SHORTCUT),
    HIDE_HOME_STORIES(P_HIDE_HOME_STORIES),
    HIDE_HOME_COMPOSE(P_HIDE_HOME_COMPOSE),
    TAP_ONLY_FOLDERS(P_TAP_ONLY_FOLDERS),
    COMPACT_UNREAD_BADGES(P_COMPACT_UNREAD_BADGES),
    COMPACT_CHAT_STICKERS(P_COMPACT_CHAT_STICKERS),
    FIRST_MESSAGE(P_FIRST_MESSAGE),
    COPY_PEER_ID(P_COPY_PEER_ID),
    MESSAGE_SECONDS(P_MESSAGE_SECONDS),
    CONTACT_PHONE_SHARE_UNCHECKED(P_CONTACT_PHONE_SHARE_UNCHECKED),
    CONFIRM_CALLS(P_CONFIRM_CALLS),
    BLOCK_DOUBLE_TAP(P_BLOCK_DOUBLE_TAP),
    BLOCK_NEXT_SWIPE(P_BLOCK_NEXT_SWIPE),
    MESSAGE_DETAILS(P_MESSAGE_DETAILS),
    QUICK_ACCESS(P_QUICK_ACCESS),
    HIDE_KEYBOARD_SCROLL(P_HIDE_KEYBOARD_SCROLL),
    KEEP_CHAT_AWAKE(P_KEEP_CHAT_AWAKE),
    NO_LINK_PREVIEWS(P_NO_LINK_PREVIEWS),
    REMOVE_ONE_RECENT_EMOJI(P_REMOVE_ONE_RECENT_EMOJI),
    CONFIRM_STICKER(P_CONFIRM_STICKER),
    CONFIRM_GIF(P_CONFIRM_GIF),
    PROFILE_CARDS(P_PROFILE_CARDS),
    FAST_NOTIFICATIONS(P_FAST_NOTIFICATIONS),
    CHANNEL_WALLPAPER(P_CHANNEL_WALLPAPER),
    GIFT_ANIMATIONS(P_GIFT_ANIMATIONS);

    private final String key;
    private final ModOptionOverride override;

    PersonalOption(String key) {
        this.key = key;
        override = new ModOptionOverride(new ModOptionOverride.Store() {
            public Boolean read() {
                SharedPreferences prefs = MessagesController.getGlobalMainSettings();
                try {
                    return prefs.contains(key) ? prefs.getBoolean(key, false) : null;
                } catch (ClassCastException oldOrMalformedValue) {
                    // Not a reviewed Boolean: do not display or remove it as a resettable override.
                    return null;
                }
            }

            public boolean hasValue() {
                // Undo must not overwrite an unrecognized value written after the reviewed reset.
                return MessagesController.getGlobalMainSettings().contains(key);
            }

            public void write(Boolean value) {
                SharedPreferences.Editor editor = MessagesController.getGlobalMainSettings().edit();
                if (value == null) editor.remove(key);
                else editor.putBoolean(key, value);
                editor.apply();
            }
        });
    }

    public int label() {
        return switch (this) {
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

    public boolean enabled() {
        try {
            // An explicit false still wins after migration. With no Home wallpaper there's nothing to inherit.
            return MessagesController.getGlobalMainSettings().getBoolean(key, this == CHANNEL_WALLPAPER);
        } catch (ClassCastException oldOrMalformedValue) {
            // Fail off without overwriting a value the user has not chosen to change.
            return false;
        }
    }

    public void setEnabled(boolean enabled) {
        override.set(enabled);
    }
    public ModOptionOverride.Saved savedOverride() { return override.saved(); }

    static void invalidateResetReceipt(String key) {
        for (PersonalOption option : values()) if (option.key.equals(key)) option.override.invalidate();
    }
}
