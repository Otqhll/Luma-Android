package org.telegram.ui;

import android.content.Context;
import android.graphics.Color;
import android.graphics.PorterDuff;
import android.os.Build;
import android.view.View;
import android.widget.ImageButton;
import android.widget.ImageView;

import androidx.core.graphics.ColorUtils;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.ApplicationLoader;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.MediaController;
import org.telegram.messenger.MessageObject;
import org.telegram.messenger.R;
import org.telegram.messenger.SharedConfig;
import org.telegram.messenger.UserConfig;
import org.telegram.messenger.forkgram.ModPrivacy;
import org.telegram.tgnet.TLRPC;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.ActionBar.ThemeBind;
import org.telegram.ui.Components.CustomUiDrawHelper;

/** The chat's optional action on a currently handled, ordinary local voice-note playback. */
public final class LumaVoiceRewind {
    private LumaVoiceRewind() {}

    public static boolean isAvailable(ChatActivity chat, MessageObject item) {
        if (chat == null || item == null || item.messageOwner == null || item.getId() <= 0 || item.deleted
                || item.scheduled || item.eventId != 0 || item.isRepostPreview
                || chat.isFinished || chat.isRemovingFromStack()
                || chat.getChatMode() != ChatActivity.MODE_DEFAULT || chat.isSecretChat()
                || chat.isPeerNoForwards()
                || item.currentAccount != chat.getCurrentAccount() || item.getDialogId() != chat.getDialogId()) {
            return false;
        }
        final int account = chat.getCurrentAccount();
        if (account != UserConfig.selectedAccount || !ModPrivacy.isVisibleActivatedAccount(account)
                || ApplicationLoader.mainInterfacePaused || SharedConfig.appLocked
                || SharedConfig.isWaitingForPasscodeEnter
                || (!SharedConfig.passcodeHash.isEmpty() && AndroidUtilities.needShowPasscode())) {
            return false;
        }
        final MediaController media = MediaController.getInstance();
        if (media.getPlayingMessageObject() != item || !media.isPlayingMessage(item) || CastSync.isActive()) return false;
        TLRPC.Message message = item.messageOwner;
        if (message.action != null || message.noforwards || message.ttl != 0 || message.ttl_period != 0
                || message.media == null || message.media.ttl_seconds != 0
                || message.media instanceof TLRPC.TL_messageMediaPaidMedia
                || item.isRestrictedMessage || !item.isVoice() || item.isMusic() || item.isVideo() || item.isRoundVideo()
                || item.isEphemeral() || item.isVoiceOnce() || item.isSecretMedia() || item.isSponsored()
                || item.isExpiredStory() || item.isPaidSuggestedPostProtected() || item.hasRevealedExtendedMedia()
                || item.hasMediaSpoilers() || !item.canForwardMessage()) {
            return false;
        }
        if (message.entities != null) {
            for (TLRPC.MessageEntity entity : message.entities) {
                if (entity instanceof TLRPC.TL_messageEntitySpoiler) return false;
            }
        }
        return true;
    }

    public static boolean rewind(ChatActivity chat, MessageObject item) {
        if (!isAvailable(chat, item) || chat.isPaused() || !chat.isLastFragment()
                || chat.getFragmentView() == null || !chat.getFragmentView().isShown()) return false;
        final MediaController media = MediaController.getInstance();
        final long durationMs = media.getDuration();
        final long positionMs = media.getProgressMs(item);
        final long targetMs = VoiceNoteRewindTarget.fiveSecondsBack(positionMs, durationMs);
        // Keep the current player's state and use stock seek notifications/transcript updates.
        return targetMs >= 0 && targetMs < positionMs && media.getPlayingMessageObject() == item
                && media.seekToProgressMs(item, targetMs);
    }

    public static ImageButton createButton(Context context, Theme.ResourcesProvider colors, Runnable onClick) {
        ImageButton button = new ImageButton(context) {
            @Override
            public void setPressed(boolean pressed) {
                super.setPressed(pressed);
                CustomUiDrawHelper.applyPressBounce(this, pressed);
            }
        };
        String label = LocaleController.getString(R.string.ModVoiceRewindFive);
        button.setContentDescription(label);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) button.setTooltipText(label);
        button.setScaleType(ImageView.ScaleType.CENTER);
        button.setPadding(0, 0, 0, 0);
        button.setImageResource(R.drawable.mod_voice_rewind_five);
        int themeKey = Theme.key_inappPlayerPlayPause;
        ThemeBind.colorFilter(button, themeKey, colors, PorterDuff.Mode.MULTIPLY);
        int barBg = Theme.getColor(Theme.key_inappPlayerBackground, colors);
        boolean dark = Color.alpha(barBg) > 0
                ? ColorUtils.calculateLuminance(barBg | 0xFF000000) < 0.45
                : Theme.isCurrentThemeDark();
        int ripple = ColorUtils.setAlphaComponent(Theme.getColor(themeKey, colors), dark ? 0x26 : 0x1E);
        button.setBackground(Theme.createSelectorDrawable(ripple,
                Theme.RIPPLE_MASK_CIRCLE_20DP, AndroidUtilities.dp(16)));
        button.setFocusable(true);
        button.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_YES);
        if (onClick != null) {
            button.setOnClickListener(v -> {
                CustomUiDrawHelper.performHaptic(v, false);
                onClick.run();
            });
        }
        return button;
    }
}
