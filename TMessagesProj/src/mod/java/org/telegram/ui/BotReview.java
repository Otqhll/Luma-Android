package org.telegram.ui;

import static org.telegram.messenger.AndroidUtilities.dp;
import static org.telegram.messenger.LocaleController.getString;
import static org.telegram.ui.ModDialogChoices.acceptsClick;
import static org.telegram.ui.ModDialogChoices.choice;
import static org.telegram.ui.ModDialogChoices.isCurrentOwner;
import static org.telegram.ui.ModDialogChoices.updateButton;

import android.app.Activity;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.LayerDrawable;
import android.graphics.Typeface;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.style.ForegroundColorSpan;
import android.text.style.StyleSpan;
import android.widget.LinearLayout;
import android.widget.Toast;

import androidx.core.graphics.ColorUtils;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.DialogObject;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.MessagesController;
import org.telegram.messenger.R;
import org.telegram.messenger.forkgram.ModPrivacy;
import org.telegram.messenger.forkgram.MusicCatalog;
import org.telegram.tgnet.TLRPC;
import org.telegram.ui.ActionBar.AlertDialog;
import org.telegram.ui.ActionBar.BaseFragment;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Cells.CheckBoxCell;
import org.telegram.ui.Components.CustomUiDrawHelper;
import org.telegram.ui.Components.DialogCapturePolicy;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;

/** There is no reliable "bot offline" flag. Never probe bots or delete on a timeout. */
final class BotReview {
    private record Bot(long id, boolean deleted, CharSequence label) {}

    static void show(BaseFragment host) {
        if (host == null) return;
        Activity activity = host.getParentActivity();
        int account = host.getCurrentAccount();
        if (!isCurrentOwner(host, activity, account) || !ModPrivacy.isVisibleActivatedAccount(account)) return;
        long owner = host.getUserConfig().getClientUserId();
        MessagesController controller = host.getMessagesController();
        int dialogBg = host.getThemedColor(Theme.key_dialogBackground);
        boolean dark = ColorUtils.calculateLuminance(ColorUtils.setAlphaComponent(dialogBg, 255)) < 0.45;
        int deletedInk = CustomUiDrawHelper.readableText(host.getThemedColor(Theme.key_text_RedBold), dialogBg);
        int handleInk = CustomUiDrawHelper.readableText(host.getThemedColor(Theme.key_dialogTextGray), dialogBg);
        String deletedTag = getString(R.string.ModDeletedBot);

        ArrayList<Bot> bots = new ArrayList<>();
        HashSet<Long> seen = new HashSet<>();
        int deletedCount = 0;
        for (TLRPC.Dialog dialog : controller.getAllDialogs()) {
            if (dialog == null || !DialogObject.isUserDialog(dialog.id) || !seen.add(dialog.id)) continue;
            TLRPC.User user = controller.getUser(dialog.id);
            if (user == null || !user.bot || user.id == owner) continue;
            String name = MusicCatalog.clean(user.first_name);
            String handle = user.username == null || user.username.isEmpty() ? "#" + user.id : "@" + user.username;
            SpannableStringBuilder label = new SpannableStringBuilder();
            if (user.deleted) {
                deletedCount++;
                int start = label.length();
                label.append(deletedTag);
                label.setSpan(new ForegroundColorSpan(deletedInk), start, label.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                label.setSpan(new StyleSpan(Typeface.BOLD), start, label.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                label.append(" · ");
            }
            if (!name.isEmpty()) label.append(name).append(' ');
            int handleStart = label.length();
            label.append(handle);
            label.setSpan(new ForegroundColorSpan(handleInk), handleStart, label.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            bots.add(new Bot(user.id, user.deleted, label));
        }
        if (bots.isEmpty()) {
            Toast.makeText(activity, getString(R.string.ModNoBots), Toast.LENGTH_SHORT).show();
            return;
        }
        Collections.sort(bots, (a, b) -> Boolean.compare(b.deleted, a.deleted));
        LinearLayout options = new LinearLayout(activity);
        options.setOrientation(LinearLayout.VERTICAL);
        options.setPadding(0, dp(4), 0, dp(4));
        HashSet<Bot> selected = new HashSet<>();
        AlertDialog picker = new AlertDialog.Builder(activity, host.getResourceProvider())
                .setTitle(getString(R.string.ModReviewBots))
                .setMessage(getString(R.string.ModReviewBotsHint))
                .setView(options)
                .setNegativeButton(getString(R.string.Cancel), null)
                .setPositiveButton(getString(R.string.Continue), (d, which) -> {
                    if (!acceptsClick(host, activity, account, d)
                            || host.getUserConfig().getClientUserId() != owner
                            || !ModPrivacy.isVisibleActivatedAccount(account)) return;
                    ArrayList<Bot> review = new ArrayList<>(bots);
                    review.retainAll(selected);
                    if (!review.isEmpty()) confirm(host, account, owner, review);
                }).create();

        CheckBoxCell deleted = bots.get(0).deleted
                ? choice(host, options, getString(R.string.ModSelectDeletedBots) + " (" + deletedCount + ")")
                : null;
        if (deleted != null) {
            deleted.setBackground(new LayerDrawable(new Drawable[]{
                    new ColorDrawable(ColorUtils.setAlphaComponent(deletedInk, dark ? 28 : 16)),
                    Theme.createSelectorDrawable(host.getThemedColor(Theme.key_listSelector), Theme.RIPPLE_MASK_ALL)
            }));
            deleted.getTextView().setTypeface(AndroidUtilities.bold());
            deleted.setNeedDivider(true);
        }

        ArrayList<CheckBoxCell> deletedRows = new ArrayList<>();
        for (int i = 0; i < bots.size(); i++) {
            Bot bot = bots.get(i);
            CheckBoxCell cell = choice(host, options, "");
            cell.setText(bot.label, "", false, i < bots.size() - 1);
            if (bot.deleted) deletedRows.add(cell);
            cell.setOnClickListener(v -> {
                if (!selected.add(bot)) selected.remove(bot);
                cell.setChecked(selected.contains(bot), true);
                if (bot.deleted && deleted != null) {
                    deleted.setChecked(selected.containsAll(bots.subList(0, deletedRows.size())), true);
                }
                updateButton(picker, !selected.isEmpty());
            });
        }
        if (deleted != null) {
            deleted.setOnClickListener(v -> {
                boolean check = !deleted.isChecked();
                deleted.setChecked(check, true);
                for (int i = 0; i < deletedRows.size(); i++) {
                    if (check) selected.add(bots.get(i));
                    else selected.remove(bots.get(i));
                    deletedRows.get(i).setChecked(check, true);
                }
                updateButton(picker, !selected.isEmpty());
            });
        }
        DialogCapturePolicy.inherit(picker, activity);
        if (host.showDialog(picker) != null) updateButton(picker, false);
    }

    private static void confirm(BaseFragment host, int account, long owner, ArrayList<Bot> review) {
        Activity activity = host.getParentActivity();
        if (!isCurrentOwner(host, activity, account) || !ModPrivacy.isVisibleActivatedAccount(account)) return;
        SpannableStringBuilder text = new SpannableStringBuilder(getString(R.string.ModBotDeleteConfirm));
        text.append('\n');
        for (Bot bot : review) {
            text.append("\n• ").append(bot.label);
        }
        AlertDialog confirm = new AlertDialog.Builder(activity, host.getResourceProvider())
                .setTitle(LocaleController.formatString(R.string.ModBotReviewTitle, review.size()))
                .setMessage(text)
                .setNegativeButton(getString(R.string.Cancel), null)
                .setPositiveButton(getString(R.string.Delete), (dialog, button) -> {
                    if (!acceptsClick(host, activity, account, dialog)
                            || host.getUserConfig().getClientUserId() != owner
                            || !ModPrivacy.isVisibleActivatedAccount(account)) return;
                    MessagesController controller = host.getMessagesController();
                    for (Bot bot : review) {
                        TLRPC.User user = controller.getUser(bot.id);
                        if (user != null && user.bot && user.deleted == bot.deleted
                                && controller.getDialog(bot.id) != null) {
                            controller.deleteDialog(bot.id, 0, false);
                        }
                    }
                }).create();
        DialogCapturePolicy.inherit(confirm, activity);
        if (host.showDialog(confirm) != null) confirm.redPositive();
    }
}
