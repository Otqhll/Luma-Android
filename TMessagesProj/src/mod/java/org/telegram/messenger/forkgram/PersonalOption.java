package org.telegram.messenger.forkgram;

import static org.telegram.messenger.forkgram.ModPreferenceKeys.*;

import org.telegram.messenger.MessagesController;

/** Global switches shared by the mod screen and the Telegram entry points. */
public enum PersonalOption {
    FIRST_MESSAGE(P_FIRST_MESSAGE),
    COPY_PEER_ID(P_COPY_PEER_ID),
    MESSAGE_SECONDS(P_MESSAGE_SECONDS, false),
    CONFIRM_CALLS(P_CONFIRM_CALLS, false),
    BLOCK_DOUBLE_TAP(P_BLOCK_DOUBLE_TAP, false),
    BLOCK_NEXT_SWIPE(P_BLOCK_NEXT_SWIPE, false),
    MESSAGE_DETAILS(P_MESSAGE_DETAILS),
    QUICK_ACCESS(P_QUICK_ACCESS),
    HIDE_KEYBOARD_SCROLL(P_HIDE_KEYBOARD_SCROLL, false),
    KEEP_CHAT_AWAKE(P_KEEP_CHAT_AWAKE, false),
    NO_LINK_PREVIEWS(P_NO_LINK_PREVIEWS, false),
    CONFIRM_STICKER(P_CONFIRM_STICKER, false),
    CONFIRM_GIF(P_CONFIRM_GIF, false),
    PROFILE_CARDS(P_PROFILE_CARDS),
    FAST_NOTIFICATIONS(P_FAST_NOTIFICATIONS),
    CHANNEL_WALLPAPER(P_CHANNEL_WALLPAPER),
    GIFT_ANIMATIONS(P_GIFT_ANIMATIONS);

    private final String key;
    private final boolean defaultValue;

    PersonalOption(String key) {
        this(key, true);
    }

    PersonalOption(String key, boolean defaultValue) {
        this.key = key;
        this.defaultValue = defaultValue;
    }

    public boolean enabled() {
        return MessagesController.getGlobalMainSettings().getBoolean(key, defaultValue);
    }

    public void setEnabled(boolean enabled) {
        MessagesController.getGlobalMainSettings().edit().putBoolean(key, enabled).apply();
    }
}
