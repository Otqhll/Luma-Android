package org.telegram.ui;

import static org.telegram.messenger.LocaleController.getString;
import static org.telegram.ui.ModDialogChoices.acceptsClick;
import static org.telegram.ui.ModDialogChoices.choice;
import static org.telegram.ui.ModDialogChoices.isCurrentOwner;
import static org.telegram.ui.ModDialogChoices.updateButton;

import android.app.Activity;
import android.widget.LinearLayout;
import android.widget.Toast;

import org.telegram.messenger.DialogObject;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.MessagesController;
import org.telegram.messenger.R;
import org.telegram.messenger.forkgram.ModPrivacy;
import org.telegram.messenger.forkgram.MusicCatalog;
import org.telegram.tgnet.TLRPC;
import org.telegram.ui.ActionBar.AlertDialog;
import org.telegram.ui.ActionBar.BaseFragment;
import org.telegram.ui.Cells.CheckBoxCell;
import org.telegram.ui.Components.DialogCapturePolicy;

import java.util.ArrayList;
import java.util.HashSet;

/** There is no reliable "bot offline" flag. Never probe bots or delete on a timeout. */
final class BotReview {
    private record Bot(long id, boolean deleted, String label) {}

    static void show(BaseFragment host) {
        if (host == null) return;
        Activity activity = host.getParentActivity();
        int account = host.getCurrentAccount();
        if (!isCurrentOwner(host, activity, account) || !ModPrivacy.isVisibleActivatedAccount(account)) return;
        long owner = host.getUserConfig().getClientUserId();
        MessagesController controller = host.getMessagesController();
        ArrayList<Bot> bots = new ArrayList<>();
        HashSet<Long> seen = new HashSet<>();
        for (TLRPC.Dialog dialog : controller.getAllDialogs()) {
            if (dialog == null || !DialogObject.isUserDialog(dialog.id) || !seen.add(dialog.id)) continue;
            TLRPC.User user = controller.getUser(dialog.id);
            if (user == null || !user.bot || user.id == owner) continue;
            String name = MusicCatalog.clean(user.first_name);
            String handle = user.username == null || user.username.isEmpty() ? "#" + user.id : "@" + user.username;
            String label = (user.deleted ? getString(R.string.ModDeletedBot) + " · " : "")
                    + (name.isEmpty() ? "" : name + " ") + handle;
            bots.add(new Bot(user.id, user.deleted, label));
        }
        if (bots.isEmpty()) {
            Toast.makeText(host.getParentActivity(), getString(R.string.ModNoBots), Toast.LENGTH_SHORT).show();
            return;
        }
        java.util.Collections.sort(bots, (a, b) -> Boolean.compare(b.deleted, a.deleted));
        LinearLayout options = new LinearLayout(host.getParentActivity());
        options.setOrientation(LinearLayout.VERTICAL);
        HashSet<Bot> selected = new HashSet<>();
        AlertDialog picker = new AlertDialog.Builder(host.getParentActivity(), host.getResourceProvider())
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
        CheckBoxCell deleted = bots.get(0).deleted ? choice(host, options, getString(R.string.ModSelectDeletedBots)) : null;
        ArrayList<CheckBoxCell> deletedRows = new ArrayList<>();
        for (Bot bot : bots) {
            CheckBoxCell cell = choice(host, options, bot.label);
            if (bot.deleted) deletedRows.add(cell);
            cell.setOnClickListener(v -> {
                if (!selected.add(bot)) selected.remove(bot);
                cell.setChecked(selected.contains(bot), true);
                if (bot.deleted) {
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
        DialogCapturePolicy.inherit(picker, host.getParentActivity());
        if (host.showDialog(picker) != null) updateButton(picker, false);
    }

    private static void confirm(BaseFragment host, int account, long owner, ArrayList<Bot> review) {
        Activity activity = host.getParentActivity();
        if (!isCurrentOwner(host, activity, account) || !ModPrivacy.isVisibleActivatedAccount(account)) return;
        StringBuilder text = new StringBuilder(getString(R.string.ModBotDeleteConfirm)).append('\n');
        for (Bot bot : review) text.append("\n• ").append(bot.label);
        AlertDialog confirm = new AlertDialog.Builder(host.getParentActivity(), host.getResourceProvider())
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
        DialogCapturePolicy.inherit(confirm, host.getParentActivity());
        if (host.showDialog(confirm) != null) confirm.redPositive();
    }
}
