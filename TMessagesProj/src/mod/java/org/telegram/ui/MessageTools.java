package org.telegram.ui;

import static org.telegram.messenger.AndroidUtilities.dp;
import static org.telegram.messenger.LocaleController.getString;

import android.content.DialogInterface;
import android.text.TextUtils;
import android.widget.TextView;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.FileLoader;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.MessageObject;
import org.telegram.messenger.R;
import org.telegram.messenger.UserObject;
import org.telegram.messenger.forkgram.PersonalOption;
import org.telegram.tgnet.TLRPC;
import org.telegram.ui.ActionBar.AlertDialog;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Components.BulletinFactory;
import org.telegram.ui.Components.DialogCapturePolicy;

/** Shows a short local summary of an ordinary chat message. Never exports the underlying TL object. */
final class MessageTools {
    private MessageTools() {}

    static boolean allowed(ChatActivity host, MessageObject item) {
        if (item == null || item.messageOwner == null || item.deleted || item.getId() <= 0
                || host.getParentActivity() == null || host.isFinished || host.isPaused()
                || host.isSecretChat() || host.isPeerNoForwards() || item.getDialogId() != host.getDialogId()
                || item.currentAccount != host.getCurrentAccount() || item.isRestrictedMessage
                || !TextUtils.isEmpty(host.getMessagesController().getRestrictionReason(item.messageOwner.restriction_reason))
                || host.getDialogId() == UserObject.VERIFY || host.getDialogId() == 777000
                || !PersonalOption.MESSAGE_DETAILS.enabled()) return false;
        TLRPC.Message message = item.messageOwner;
        return message.action == null && !message.noforwards && message.ttl == 0 && message.ttl_period == 0
                && !(message.media instanceof TLRPC.TL_messageMediaPaidMedia)
                && (message.media == null || message.media.ttl_seconds == 0)
                && !item.isEphemeral() && !item.isSponsored() && !item.isSecretMedia()
                && !item.isVoiceOnce() && !item.isRoundOnce() && !item.isExpiredStory()
                && !item.isHiddenSensitive() && !item.hasMediaSpoilers()
                && !item.hasRevealedExtendedMedia() && item.canForwardMessage();
    }

    private static String text(MessageObject item) {
        TLRPC.Message message = item.messageOwner;
        if (message.rich_message != null || TextUtils.isEmpty(message.message)) return null;
        for (TLRPC.MessageEntity entity : message.entities) {
            if (entity instanceof TLRPC.TL_messageEntitySpoiler) return null;
        }
        // Copy the same visible text/caption Telegram would copy, without its formatting spans.
        return ChatActivity.getMessageContent(item, 0, false).toString();
    }

    private static String time(int date) {
        return LocaleController.formatSmallDateChat(date, true) + " · "
                + LocaleController.getInstance().getFormatterDayWithSeconds().format(date * 1000L);
    }

    static void show(ChatActivity host, MessageObject item, boolean copyAllowed) {
        if (!allowed(host, item)) return;
        TLRPC.Message message = item.messageOwner;
        String plain = copyAllowed ? text(item) : null;
        StringBuilder info = new StringBuilder("ID  ").append(item.getId())
                .append("\n").append(getString(R.string.ModMsgSent)).append("  ").append(time(message.date));
        if (message.edit_date > 0 && !message.edit_hide) {
            info.append("\n").append(getString(R.string.ModMsgEdited)).append("  ").append(time(message.edit_date));
        }
        if (plain != null) {
            info.append("\n\n").append(LocaleController.formatString(R.string.ModMsgStats,
                    MessageTextTools.characters(plain), MessageTextTools.words(plain)));
        }
        if (message.media instanceof TLRPC.TL_messageMediaDocument && message.media.document != null) {
            TLRPC.Document doc = message.media.document;
            String name = FileLoader.getDocumentFileName(doc);
            info.append("\n\n");
            if (!TextUtils.isEmpty(name)) info.append(name).append("\n");
            if (!TextUtils.isEmpty(doc.mime_type)) info.append(doc.mime_type).append(" · ");
            info.append(AndroidUtilities.formatFileSize(doc.size));
        }
        String[] actions = {getString(R.string.ModCopyMessageNumber),
                plain != null ? getString(R.string.ModPlainCopy) : null,
                plain != null ? getString(R.string.ModReadLarge) : null};
        int[] icons = {R.drawable.msg_copy, R.drawable.msg_text_outlined, R.drawable.msg_zoomin};
        AlertDialog dialog = new AlertDialog.Builder(host.getParentActivity(), host.getResourceProvider())
                .setTitle(getString(R.string.ModMessageDetails))
                .setMessage(info)
                .setItems(actions, icons, (d, index) -> {
                    if (!allowed(host, item)) return;
                    if (index == 0) {
                        AndroidUtilities.addToClipboard(Integer.toString(item.getId()));
                        BulletinFactory.of(host).createCopyBulletin(getString(R.string.ModMessageNumberCopied)).show();
                    } else if (plain != null && plain.equals(text(item))) {
                        if (index == 1) {
                            AndroidUtilities.addToClipboard(plain);
                            BulletinFactory.of(host).createCopyBulletin(getString(R.string.TextCopied)).show();
                        } else {
                            showReader(host, plain);
                        }
                    }
                })
                .setNegativeButton(getString(R.string.Close), null).create();
        DialogCapturePolicy.inherit(dialog, host.getParentActivity());
        host.showDialog(dialog);
    }

    private static void showReader(ChatActivity host, String plain) {
        TextView body = new TextView(host.getParentActivity());
        body.setPadding(dp(24), dp(8), dp(24), dp(12));
        body.setTextColor(host.getThemedColor(Theme.key_dialogTextBlack));
        body.setText(plain);
        body.setLineSpacing(0, 1.1f);
        body.setTextSize(26);
        AlertDialog reader = new AlertDialog.Builder(host.getParentActivity(), host.getResourceProvider())
                .setView(body)
                .setNeutralButton("A−", (d, i) -> resize(body, -2))
                .setNegativeButton(getString(R.string.Close), (d, i) -> d.dismiss())
                .setPositiveButton("A+", (d, i) -> resize(body, 2)).create();
        reader.setDismissDialogByButtons(false);
        DialogCapturePolicy.inherit(reader, host.getParentActivity());
        if (host.showDialog(reader) != null) {
            reader.getButton(DialogInterface.BUTTON_NEUTRAL).setContentDescription(getString(R.string.ModFontSmaller));
            reader.getButton(DialogInterface.BUTTON_POSITIVE).setContentDescription(getString(R.string.ModFontLarger));
        }
    }

    private static void resize(TextView body, int delta) {
        float size = body.getTextSize() / body.getResources().getDisplayMetrics().scaledDensity;
        body.setTextSize(Math.max(18, Math.min(48, Math.round(size) + delta)));
    }
}
