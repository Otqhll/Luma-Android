package org.telegram.messenger.forkgram;

import static org.telegram.messenger.forkgram.ModPreferenceKeys.*;

import org.telegram.messenger.MessagesController;

/** Global switches shared by the mod screen and the Telegram entry points. */
public enum PersonalOption {
    GHOST(P_GHOST),
    HIDE_SPONSORED(P_HIDE_SPONSORED),
    FAST_NOTIFICATIONS(P_FAST_NOTIFICATIONS),
    CHANNEL_WALLPAPER(P_CHANNEL_WALLPAPER),
    GIFT_ANIMATIONS(P_GIFT_ANIMATIONS);

    private final String key;

    PersonalOption(String key) {
        this.key = key;
    }

    public boolean enabled() {
        return MessagesController.getGlobalMainSettings().getBoolean(key, this != GHOST);
    }

    public void setEnabled(boolean enabled) {
        MessagesController.getGlobalMainSettings().edit().putBoolean(key, enabled).apply();
    }
}
