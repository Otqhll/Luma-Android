package org.telegram.lumaassistant;

import org.telegram.messenger.NotificationCenter;
import org.telegram.messenger.R;
import org.telegram.messenger.forkgram.PersonalOption;

/** A main-thread bridge to a fixed list of reversible, device-wide mod appearance switches. */
public final class AssistantSettingsBridge {
    private AssistantSettingsBridge() {}

    public static int labelResId(AssistantSettingsProposal.Setting setting) {
        return switch (setting) {
            case COMPACT_UNREAD_BADGES -> R.string.ModCompactUnreadBadges;
            case HIDE_HOME_STORIES -> R.string.ModHideHomeStories;
            case COMPACT_CHAT_STICKERS -> R.string.ModCompactChatStickers;
        };
    }

    public static boolean current(AssistantSettingsProposal.Setting setting) {
        return option(setting).enabled();
    }

    /**
     * Call only after explicit user confirmation of the displayed setting and value.
     * Refuse if the existing value changed since the preview was made.
     */
    public static boolean apply(AssistantSettingsProposal.Proposal proposal, boolean expectedCurrent) {
        if (proposal == null || proposal.setting() == null) return false;
        PersonalOption option = option(proposal.setting());
        if (option.enabled() != expectedCurrent) return false;
        if (expectedCurrent == proposal.enabled()) return true;
        option.setEnabled(proposal.enabled());
        // Mirror the regular Settings switch and invalidate the home style where needed.
        if (option == PersonalOption.COMPACT_UNREAD_BADGES) {
            NotificationCenter.getGlobalInstance().postNotificationName(NotificationCenter.customUiStyleChangedFork);
        }
        return true;
    }

    private static PersonalOption option(AssistantSettingsProposal.Setting setting) {
        return switch (setting) {
            case COMPACT_UNREAD_BADGES -> PersonalOption.COMPACT_UNREAD_BADGES;
            case HIDE_HOME_STORIES -> PersonalOption.HIDE_HOME_STORIES;
            case COMPACT_CHAT_STICKERS -> PersonalOption.COMPACT_CHAT_STICKERS;
        };
    }
}
