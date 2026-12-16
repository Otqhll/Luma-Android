package org.telegram.ui;

import static org.telegram.messenger.LocaleController.getString;

import android.view.WindowManager;
import android.widget.Toast;

import org.telegram.messenger.DialogObject;
import org.telegram.messenger.MessagesController;
import org.telegram.messenger.R;
import org.telegram.messenger.forkgram.ModPrivacy;
import org.telegram.messenger.forkgram.MusicCatalog;
import org.telegram.tgnet.TLRPC;
import org.telegram.ui.ActionBar.AlertDialog;
import org.telegram.ui.ActionBar.BaseFragment;

import java.util.ArrayList;
import java.util.HashSet;

/** There is no reliable "bot offline" flag. Never probe bots or delete on a timeout. */
final class BotReview {
    static void show(BaseFragment host) {
        int account = host.getCurrentAccount();
        long owner = host.getUserConfig().getClientUserId();
        if (host.getParentActivity() == null || !ModPrivacy.isVisibleActivatedAccount(account)) return;
        MessagesController controller = host.getMessagesController();
        ArrayList<TLRPC.User> bots = new ArrayList<>();
        HashSet<Long> seen = new HashSet<>();
        for (TLRPC.Dialog dialog : controller.getAllDialogs()) {
            if (!DialogObject.isUserDialog(dialog.id) || !seen.add(dialog.id)) continue;
            TLRPC.User user = controller.getUser(dialog.id);
            if (user != null && user.bot && user.id != owner) bots.add(user);
        }
        if (bots.isEmpty()) {
            Toast.makeText(host.getParentActivity(), getString(R.string.ModMusicNoBots), Toast.LENGTH_SHORT).show();
            return;
        }
        java.util.Collections.sort(bots, (a, b) -> Boolean.compare(b.deleted, a.deleted));
        String[] names = new String[bots.size()];
        for (int i = 0; i < bots.size(); ++i) {
            TLRPC.User user = bots.get(i);
            String name = MusicCatalog.clean(user.first_name);
            names[i] = (user.deleted ? getString(R.string.ModDeletedBot) + " · " : "") + name
                    + (user.username == null ? " #" + user.id : " @" + user.username);
        }
        AlertDialog picker = new AlertDialog.Builder(host.getParentActivity(), host.getResourceProvider())
                .setTitle(getString(R.string.ModReviewBots))
                .setItems(names, (d, index) -> {
                    if (host.getParentActivity() == null) return;
                    long id = bots.get(index).id;
                    AlertDialog confirm = new AlertDialog.Builder(host.getParentActivity(), host.getResourceProvider())
                            .setTitle(names[index]).setMessage(getString(R.string.ModBotDeleteConfirm))
                            .setNegativeButton(getString(R.string.Cancel), null)
                            .setPositiveButton(getString(R.string.Delete), (dialog, button) -> {
                                TLRPC.User user = controller.getUser(id);
                                if (user != null && user.bot && host.getCurrentAccount() == account
                                        && host.getUserConfig().getClientUserId() == owner
                                        && ModPrivacy.isVisibleActivatedAccount(account)) {
                                    controller.deleteDialog(id, 0, false);
                                }
                            }).create();
                    if (confirm.getWindow() != null) confirm.getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
                    if (host.showDialog(confirm) != null) confirm.redPositive();
                }).setNegativeButton(getString(R.string.Cancel), null).create();
        if (picker.getWindow() != null) picker.getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        host.showDialog(picker);
    }
}
