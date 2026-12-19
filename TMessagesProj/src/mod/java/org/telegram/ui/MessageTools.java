package org.telegram.ui;

import static org.telegram.messenger.LocaleController.getString;

import android.app.Activity;
import android.text.TextUtils;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.FileLoader;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.MessageObject;
import org.telegram.messenger.R;
import org.telegram.messenger.UserConfig;
import org.telegram.messenger.UserObject;
import org.telegram.messenger.forkgram.PersonalOption;
import org.telegram.tgnet.TLRPC;
import org.telegram.ui.ActionBar.AlertDialog;
import org.telegram.ui.Components.BulletinFactory;
import org.telegram.ui.Components.DialogCapturePolicy;

import java.util.LinkedHashSet;
import java.util.TreeMap;

/** Shows a short local summary of an ordinary chat message. Never exports the underlying TL object. */
final class MessageTools {
    private MessageTools() {}

    static boolean allowed(ChatActivity host, MessageObject item) {
        Activity owner = host.getParentActivity();
        if (item == null || item.messageOwner == null || item.deleted || item.getId() <= 0
                || owner == null || owner.isFinishing() || owner.isDestroyed() || host.isFinished || host.isPaused() || host.isRemovingFromStack()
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

    private static String visibleLinks(TLRPC.Message message) {
        TreeMap<Integer, String> byOffset = new TreeMap<>();
        for (TLRPC.MessageEntity entity : message.entities) {
            // Do not export TextUrl destinations behind unrelated link labels.
            if (entity instanceof TLRPC.TL_messageEntityUrl) {
                String url = MessageTextTools.visibleLink(message.message, entity.offset, entity.length);
                if (url != null) byOffset.putIfAbsent(entity.offset, url);
            }
        }
        return TextUtils.join("\n", new LinkedHashSet<>(byOffset.values()));
    }

    private static String time(int date) {
        return LocaleController.formatSmallDateChat(date, true) + " · "
                + LocaleController.getInstance().getFormatterDayWithSeconds().format(date * 1000L);
    }

    static void show(ChatActivity host, MessageObject item, boolean copyAllowed) {
        if (!allowed(host, item)) return;
        Activity owner = host.getParentActivity();
        int account = host.getCurrentAccount();
        long self = UserConfig.getInstance(account).getClientUserId();
        long peer = host.getDialogId(), topic = host.getTopicId();
        int id = item.getId();
        TLRPC.Message message = item.messageOwner;
        String plain = copyAllowed ? text(item) : null;
        String links = plain != null ? visibleLinks(message) : "";
        TLRPC.User sender = host.messageToolsSender(item);
        StringBuilder info = new StringBuilder("ID  ").append(id)
                .append("\n").append(getString(R.string.ModMsgSent)).append("  ").append(time(message.date));
        if (message.fwd_from != null && message.fwd_from.date > 0 && !message.fwd_from.imported) {
            info.append("\n").append(getString(R.string.ModMsgOriginalSent)).append("  ").append(time(message.fwd_from.date));
        }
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
                plain != null ? getString(R.string.ModReadLarge) : null,
                !links.isEmpty() ? getString(R.string.ModCopyVisibleLinks) : null,
                sender != null ? getString(R.string.ModFindSenderMessages) : null};
        int[] icons = {R.drawable.msg_copy, R.drawable.msg_text_outlined, R.drawable.msg_zoomin,
                R.drawable.msg_link, R.drawable.msg_usersearch};
        CompactDialogHeading title = CompactDialogHeading.forHost(host, R.string.ModMessageDetails);
        AlertDialog dialog = title.header(new AlertDialog.Builder(owner, host.getResourceProvider()), info)
                .setItems(actions, icons, (d, index) -> {
                    // A queued menu action belongs only to the message and window originally shown.
                    if (!(d instanceof AlertDialog current) || !current.isShowing() || current.isDismissed()
                            || current != host.getVisibleDialog() || owner != host.getParentActivity()
                            || account != host.getCurrentAccount() || peer != host.getDialogId() || topic != host.getTopicId()
                            || self != UserConfig.getInstance(account).getClientUserId()
                            || !allowed(host, item) || item.getId() != id) return;
                    if (index == 0) {
                        AndroidUtilities.addToClipboard(Integer.toString(id));
                        BulletinFactory.of(host).createCopyBulletin(getString(R.string.ModMessageNumberCopied)).show();
                    } else if (index == 4 && sender != null) {
                        host.searchMessageToolsSender(item, sender.id);
                    } else if (plain != null && plain.equals(text(item))) {
                        if (index == 1) {
                            AndroidUtilities.addToClipboard(plain);
                            BulletinFactory.of(host).createCopyBulletin(getString(R.string.TextCopied)).show();
                        } else if (index == 2) {
                            new MessageReader(host, plain).show();
                        } else if (index == 3 && !links.isEmpty() && links.equals(visibleLinks(item.messageOwner))
                                && AndroidUtilities.addToClipboard(links)) {
                            BulletinFactory.of(host).createCopyBulletin(getString(R.string.ModVisibleLinksCopied)).show();
                        }
                    }
                })
                .setNegativeButton(getString(R.string.Close), null).create();
        DialogCapturePolicy.inherit(dialog, owner);
        if (host.showDialog(dialog) != null) title.afterShow(dialog);
    }
}
