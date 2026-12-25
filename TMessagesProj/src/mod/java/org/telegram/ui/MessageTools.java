package org.telegram.ui;

import static org.telegram.messenger.LocaleController.getString;

import android.app.Activity;
import android.graphics.Color;
import android.graphics.Typeface;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.TextUtils;
import android.text.style.ForegroundColorSpan;
import android.text.style.StyleSpan;

import androidx.core.graphics.ColorUtils;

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
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Cells.ChatMessageCell;
import org.telegram.ui.Components.BulletinFactory;
import org.telegram.ui.Components.CustomUiDrawHelper;
import org.telegram.ui.Components.DialogCapturePolicy;
import org.telegram.ui.Components.ItemOptions;
import org.telegram.ui.Components.ScrimOptions;

import java.util.LinkedHashSet;
import java.util.TreeMap;

/** Shows a short local summary of an ordinary chat message. Never exports the underlying TL object. */
final class MessageTools {
    private MessageTools() {}

    static boolean allowed(ChatActivity host, MessageObject item) {
        return PersonalOption.MESSAGE_DETAILS.enabled() && allowsMessageContentTools(host, item);
    }

    static boolean allowsMessageContentTools(ChatActivity host, MessageObject item) {
        if (host == null) return false;
        Activity owner = host.getParentActivity();
        if (item == null || item.messageOwner == null || item.deleted || item.getId() <= 0
                || owner == null || owner.isFinishing() || owner.isDestroyed() || host.isFinished || host.isPaused() || host.isRemovingFromStack()
                || host.isSecretChat() || host.isPeerNoForwards() || item.getDialogId() != host.getDialogId()
                || item.currentAccount != host.getCurrentAccount() || item.isRestrictedMessage
                || !TextUtils.isEmpty(host.getMessagesController().getRestrictionReason(item.messageOwner.restriction_reason))
                || host.getDialogId() == UserObject.VERIFY || host.getDialogId() == 777000) return false;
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
        if (message.entities != null) {
            for (TLRPC.MessageEntity entity : message.entities) {
                if (entity instanceof TLRPC.TL_messageEntitySpoiler) return null;
            }
        }
        // Copy the same visible text/caption Telegram would copy, without its formatting spans.
        CharSequence content = ChatActivity.getMessageContent(item, 0, false);
        return content == null ? null : content.toString();
    }

    private static boolean allowsCleanLink(ChatActivity host, MessageObject item,
            android.text.style.CharacterStyle style, String target) {
        if (!allowsMessageContentTools(host, item) || text(item) == null
                || !(style instanceof org.telegram.ui.Components.URLSpanBrowser link)
                || link.getStyle() == null
                || !(link.getStyle().urlEntity instanceof TLRPC.TL_messageEntityUrl)) return false;
        // Only a URL visibly written in the currently bound message qualifies.
        TLRPC.MessageEntity entity = link.getStyle().urlEntity;
        String raw = MessageTextTools.visibleLink(item.messageOwner.message, entity.offset, entity.length);
        return raw != null && (raw.equals(target) || ("http://" + raw).equals(target));
    }

    static void addCleanLinkOption(ChatActivity host, ChatMessageCell cell, MessageObject item,
            android.text.style.CharacterStyle style, String target, ItemOptions menu, ScrimOptions dialog) {
        if (!allowsCleanLink(host, item, style, target)) return;
        String clean = TrackingLinkTools.withoutTracking(target);
        if (clean == null) return;
        menu.add(R.drawable.msg_link, getString(R.string.ModCopyWithoutTracking), () -> {
            if (cell != null && dialog != null && cell.getMessageObject() == item && dialog == host.getVisibleDialog()
                    && dialog.isShowing() && allowsCleanLink(host, item, style, target)
                    && AndroidUtilities.addToClipboard(clean)) {
                CustomUiDrawHelper.performHaptic(cell, false);
                if (BulletinFactory.canShowBulletin(host)) {
                    BulletinFactory.of(host).createCopyLinkBulletin().show();
                }
            }
        });
    }

    static String maybeCleanCopiedLink(String raw) {
        if (raw == null || !PersonalOption.AUTO_CLEAN_LINKS.enabled()) return raw;
        String clean = TrackingLinkTools.withoutTracking(raw);
        if (clean != null) return clean;
        String inText = TrackingLinkTools.cleanLinksInText(raw);
        return inText != null ? inText : raw;
    }

    private static TLRPC.User sender(ChatActivity host, MessageObject item) {
        if (!host.canFilterLumaSender() || item == null || item.messageOwner == null
                || item.messageOwner.from_id == null || item.getDialogId() != host.getDialogId()) return null;
        long userId = item.messageOwner.from_id.user_id;
        return userId > 0 ? host.getMessagesController().getUser(userId) : null;
    }

    private static String visibleLinks(TLRPC.Message message) {
        TreeMap<Integer, String> byOffset = new TreeMap<>();
        if (message.entities != null) {
            for (TLRPC.MessageEntity entity : message.entities) {
                // Do not export TextUrl destinations behind unrelated link labels.
                if (entity instanceof TLRPC.TL_messageEntityUrl) {
                    String url = MessageTextTools.visibleLink(message.message, entity.offset, entity.length);
                    if (url != null) byOffset.putIfAbsent(entity.offset, url);
                }
            }
        }
        return TextUtils.join("\n", new LinkedHashSet<>(byOffset.values()));
    }

    private static String time(int date) {
        return LocaleController.formatSmallDateChat(date, true) + " · "
                + LocaleController.getInstance().getFormatterDayWithSeconds().format(date * 1000L);
    }

    private static void copyDetails(ChatActivity host, String value, int success) {
        if (AndroidUtilities.addToClipboard(value)) {
            if (BulletinFactory.canShowBulletin(host)) {
                BulletinFactory.of(host).createCopyBulletin(getString(success)).show();
            }
        } else {
            android.widget.Toast.makeText(host.getParentActivity(), getString(R.string.ModMsgCopyFailed),
                    android.widget.Toast.LENGTH_SHORT).show();
        }
    }

    private static void appendField(SpannableStringBuilder out, String label, String value,
                                    int labelColor, int valueColor, boolean first) {
        if (!first) out.append('\n');
        int start = out.length();
        out.append(label);
        int end = out.length();
        out.setSpan(new StyleSpan(Typeface.BOLD), start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        out.setSpan(new ForegroundColorSpan(labelColor), start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        out.append("  ");
        start = out.length();
        out.append(value);
        out.setSpan(new ForegroundColorSpan(valueColor), start, out.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
    }

    private static void appendTinted(SpannableStringBuilder out, CharSequence text, int color, boolean bold) {
        int start = out.length();
        out.append(text);
        int end = out.length();
        if (bold) out.setSpan(new StyleSpan(Typeface.BOLD), start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        out.setSpan(new ForegroundColorSpan(color), start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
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
        TLRPC.User sender = sender(host, item);
        Theme.ResourcesProvider provider = host.getResourceProvider();
        int rawBg = Theme.getColor(Theme.key_dialogBackground, provider);
        int surface = Color.alpha(rawBg) == 255 ? rawBg
                : ColorUtils.compositeColors(rawBg, ColorUtils.setAlphaComponent(Theme.getColor(Theme.key_windowBackgroundWhite, provider), 255));
        int primaryInk = CustomUiDrawHelper.readableText(Theme.getColor(Theme.key_dialogTextBlack, provider), surface);
        int secondaryInk = CustomUiDrawHelper.readableText(Theme.getColor(Theme.key_dialogTextGray, provider), surface);
        SpannableStringBuilder info = new SpannableStringBuilder();
        appendField(info, "ID", Integer.toString(id), secondaryInk, primaryInk, true);
        appendField(info, getString(R.string.ModMsgSent), time(message.date), secondaryInk, primaryInk, false);
        if (message.fwd_from != null && message.fwd_from.date > 0 && !message.fwd_from.imported) {
            appendField(info, getString(R.string.ModMsgOriginalSent), time(message.fwd_from.date), secondaryInk, primaryInk, false);
        }
        if (message.edit_date > 0 && !message.edit_hide) {
            appendField(info, getString(R.string.ModMsgEdited), time(message.edit_date), secondaryInk, primaryInk, false);
        }
        if (plain != null) {
            info.append("\n\n");
            appendTinted(info, LocaleController.formatString(R.string.ModMsgStats,
                    MessageTextTools.characters(plain), MessageTextTools.words(plain)), secondaryInk, false);
        }
        if (message.media instanceof TLRPC.TL_messageMediaDocument && message.media.document != null) {
            TLRPC.Document doc = message.media.document;
            String name = FileLoader.getDocumentFileName(doc);
            info.append("\n\n");
            if (!TextUtils.isEmpty(name)) {
                appendTinted(info, name, primaryInk, true);
                info.append('\n');
            }
            String meta = !TextUtils.isEmpty(doc.mime_type)
                    ? doc.mime_type + " · " + AndroidUtilities.formatFileSize(doc.size)
                    : AndroidUtilities.formatFileSize(doc.size);
            appendTinted(info, meta, secondaryInk, false);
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
                            || self != UserConfig.getInstance(account).getClientUserId()) return;
                    MessageObject latest = host.lumaCurrentMessageForDetails(id);
                    if (latest == null || !allowed(host, latest) || latest.getId() != id) return;
                    if (index == 0) {
                        copyDetails(host, Integer.toString(id), R.string.ModMessageNumberCopied);
                    } else if (index == 4 && sender != null) {
                        TLRPC.User currentSender = sender(host, latest);
                        if (currentSender != null && currentSender.id == sender.id) host.openLumaSenderSearch(currentSender);
                    } else if (plain != null && plain.equals(text(latest))) {
                        if (index == 1) {
                            copyDetails(host, plain, R.string.TextCopied);
                        } else if (index == 2) {
                            new MessageReader(host, plain).show();
                        } else if (index == 3 && !links.isEmpty() && links.equals(visibleLinks(latest.messageOwner))) {
                            copyDetails(host, links, R.string.ModVisibleLinksCopied);
                        }
                    }
                })
                .setNegativeButton(getString(R.string.Close), null).create();
        DialogCapturePolicy.inherit(dialog, owner);
        if (host.showDialog(dialog) != null) title.afterShow(dialog);
    }
}
