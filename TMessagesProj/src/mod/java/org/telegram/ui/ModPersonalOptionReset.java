package org.telegram.ui;

import static org.telegram.messenger.AndroidUtilities.dp;
import static org.telegram.messenger.LocaleController.getString;

import android.app.Activity;
import android.content.DialogInterface;
import android.widget.LinearLayout;
import android.widget.Toast;

import java.util.ArrayList;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.ApplicationLoader;
import org.telegram.messenger.SharedConfig;
import org.telegram.messenger.forkgram.ModPrivacy;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.NotificationCenter;
import org.telegram.messenger.R;
import org.telegram.messenger.UserConfig;
import org.telegram.messenger.forkgram.ModOptionOverride;
import org.telegram.messenger.forkgram.PersonalOption;
import org.telegram.ui.ActionBar.AlertDialog;
import org.telegram.ui.ActionBar.BaseFragment;
import org.telegram.ui.Components.BulletinFactory;
import org.telegram.ui.Components.DialogCapturePolicy;
import org.telegram.ui.Components.LayoutHelper;

/** User-chosen single override. Never clears a section, notification consent, or account data. */
final class ModPersonalOptionReset {
    private ModPersonalOptionReset() {}

    static boolean hasSaved() {
        for (PersonalOption option : PersonalOption.values()) if (option.savedOverride() != null) return true;
        return false;
    }

    private static long user(int account) {
        return UserConfig.isValidAccount(account) ? UserConfig.getInstance(account).getClientUserId() : 0;
    }

    private static boolean current(BaseFragment host, Activity owner, int account, long uid) {
        return uid != 0 && uid == user(account) && ModDialogChoices.isCurrentOwner(host, owner, account)
                && ModPrivacy.isVisibleActivatedAccount(account) && !ApplicationLoader.mainInterfacePaused
                && !SharedConfig.appLocked && !SharedConfig.isWaitingForPasscodeEnter
                && (SharedConfig.passcodeHash.isEmpty() || !AndroidUtilities.needShowPasscode());
    }

    static void show(BaseFragment host, Activity owner, int account) {
        long uid = user(account);
        if (!current(host, owner, account, uid)) return;
        ArrayList<PersonalOption> options = new ArrayList<>();
        ArrayList<ModOptionOverride.Saved> saved = new ArrayList<>();
        for (PersonalOption option : PersonalOption.values()) {
            ModOptionOverride.Saved override = option.savedOverride();
            if (override == null) continue;
            options.add(option);
            saved.add(override);
        }
        if (options.isEmpty()) {
            Toast.makeText(owner, getString(R.string.ModResetEmpty), Toast.LENGTH_SHORT).show();
            return;
        }
        LinearLayout rows = new LinearLayout(owner);
        rows.setOrientation(LinearLayout.VERTICAL);
        rows.setPadding(dp(12), dp(4), dp(12), dp(6));
        AlertDialog picker = new AlertDialog.Builder(owner, host.getResourceProvider())
                .setTitle(getString(R.string.LumaResetOneTitle))
                .setView(rows)
                .setNegativeButton(getString(R.string.Cancel), null).create();
        for (int i = 0; i < options.size(); i++) {
            final int index = i;
            final PersonalOption option = options.get(i);
            final ModOptionOverride.Saved override = saved.get(i);
            String title = getString(option.label());
            String state = getString(override.value ? R.string.NotificationsOn : R.string.NotificationsOff);
            String description = LocaleController.formatString(R.string.LumaResetPickState, state, title);
            LinearLayout card = ModDialogChoices.createStateChoiceCard(
                    owner, host.getResourceProvider(), title, state, override.value, description, v -> {
                        if (host.getVisibleDialog() != picker || !current(host, owner, account, uid)
                                || !ModDialogChoices.acceptsClick(host, owner, account, picker)
                                || index < 0 || index >= options.size()) return;
                        picker.dismiss();
                        confirm(host, owner, account, uid, option, override);
                    });
            LinearLayout.LayoutParams lp = LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT);
            lp.topMargin = dp(3);
            lp.bottomMargin = dp(3);
            rows.addView(card, lp);
        }
        DialogCapturePolicy.inherit(picker, owner);
        if (host.showDialog(picker) != null) {
            ModDialogChoices.styleSecondaryButton(picker, DialogInterface.BUTTON_NEGATIVE, host.getResourceProvider());
        }
    }

    /** Direct action on a current, visible optional switch; does not change anything until confirmed. */
    static boolean showFor(BaseFragment host, PersonalOption option) {
        if (host == null || option == null || !host.isLastFragment()) return false;
        Activity owner = host.getParentActivity();
        int account = host.getCurrentAccount();
        long uid = user(account);
        if (!current(host, owner, account, uid)
                || host.getVisibleDialog() != null && host.getVisibleDialog().isShowing()) return false;
        ModOptionOverride.Saved saved = option.savedOverride();
        return saved != null && confirm(host, owner, account, uid, option, saved);
    }

    private static boolean confirm(BaseFragment host, Activity owner, int account, long uid,
                                PersonalOption option, ModOptionOverride.Saved saved) {
        String name = getString(option.label());
        AlertDialog confirm = new AlertDialog.Builder(owner, host.getResourceProvider())
                .setTitle(name)
                .setMessage(getString(saved.value ? R.string.LumaResetOneConfirm : R.string.LumaResetOneAlreadyOff))
                .setNegativeButton(getString(R.string.Cancel), null)
                .setPositiveButton(getString(R.string.Reset), (dialog, which) -> {
                    if (host.getVisibleDialog() != dialog || !current(host, owner, account, uid)
                            || !ModDialogChoices.acceptsClick(host, owner, account, dialog)) return;
                    ModOptionOverride.Undo undo = saved.reset();
                    if (undo == null) { changed(owner); return; }
                    refresh(option);
                    BulletinFactory.of(host).createUndoBulletin(
                            LocaleController.formatString(R.string.LumaResetOneDone, name), () -> {
                                if (!current(host, owner, account, uid) || !host.isLastFragment()) return;
                                if (undo.restore()) refresh(option); else changed(owner);
                            }, null).show();
                }).create();
        DialogCapturePolicy.inherit(confirm, owner);
        if (host.showDialog(confirm) == null) return false;
        confirm.redPositive();
        ModDialogChoices.styleDestructivePositive(confirm, host.getResourceProvider());
        ModDialogChoices.styleSecondaryButton(confirm, DialogInterface.BUTTON_NEGATIVE, host.getResourceProvider());
        return true;
    }

    private static void changed(Activity owner) {
        Toast.makeText(owner, getString(R.string.LumaResetOneChanged), Toast.LENGTH_LONG).show();
    }

    private static void refresh(PersonalOption option) {
        NotificationCenter.getGlobalInstance().postNotificationName(NotificationCenter.customUiStyleChangedFork);
        if (option == PersonalOption.CHANNEL_WALLPAPER) {
            NotificationCenter.getGlobalInstance().postNotificationName(NotificationCenter.mainScreenBgChangedFork);
        }
    }
}
