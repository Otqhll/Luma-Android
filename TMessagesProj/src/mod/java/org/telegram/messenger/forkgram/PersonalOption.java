package org.telegram.messenger.forkgram;

import static org.telegram.messenger.forkgram.ModPreferenceKeys.*;

import android.content.SharedPreferences;

import org.telegram.messenger.MessagesController;
import org.telegram.messenger.R;

/** Global switches shared by the mod screen and the Telegram entry points. */
public enum PersonalOption {
    MUSIC_TITLE_SWIPE(P_MUSIC_TITLE_SWIPE),
    HIDE_HOME_STORIES(P_HIDE_HOME_STORIES),
    HIDE_HOME_COMPOSE(P_HIDE_HOME_COMPOSE),
    TAP_ONLY_FOLDERS(P_TAP_ONLY_FOLDERS),
    FIRST_MESSAGE(P_FIRST_MESSAGE),
    COPY_PEER_ID(P_COPY_PEER_ID),
    MESSAGE_SECONDS(P_MESSAGE_SECONDS),
    CONTACT_PHONE_SHARE_UNCHECKED(P_CONTACT_PHONE_SHARE_UNCHECKED),
    CONFIRM_CALLS(P_CONFIRM_CALLS),
    MESSAGE_DETAILS(P_MESSAGE_DETAILS),
    QUICK_ACCESS(P_QUICK_ACCESS),
    HIDE_KEYBOARD_SCROLL(P_HIDE_KEYBOARD_SCROLL),
    CONFIRM_STICKER(P_CONFIRM_STICKER),
    CONFIRM_GIF(P_CONFIRM_GIF),
    AUTO_CLEAN_LINKS(P_AUTO_CLEAN_LINKS),
    PROFILE_CARDS(P_PROFILE_CARDS),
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
            case HIDE_HOME_STORIES -> R.string.ModHideHomeStories;
            case HIDE_HOME_COMPOSE -> R.string.ModHideHomeCompose;
            case TAP_ONLY_FOLDERS -> R.string.ModTapOnlyFolders;
            case FIRST_MESSAGE -> R.string.ModFirstMessage;
            case COPY_PEER_ID -> R.string.ModCopyPeerId;
            case MESSAGE_SECONDS -> R.string.ModMessageSeconds;
            case CONTACT_PHONE_SHARE_UNCHECKED -> R.string.ModContactPhoneShareUnchecked;
            case CONFIRM_CALLS -> R.string.ModConfirmCalls;
            case MESSAGE_DETAILS -> R.string.ModMessageDetails;
            case QUICK_ACCESS -> R.string.ModChatShortcuts;
            case HIDE_KEYBOARD_SCROLL -> R.string.ModScrollKeyboard;
            case CONFIRM_STICKER -> R.string.ModConfirmSticker;
            case CONFIRM_GIF -> R.string.ModConfirmGif;
            case AUTO_CLEAN_LINKS -> R.string.LumaAutoCleanLinks;
            case PROFILE_CARDS -> R.string.ModProfilesCards;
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
