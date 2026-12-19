package org.telegram.ui;

import static org.telegram.messenger.LocaleController.getString;

import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.widget.Toast;

import org.telegram.messenger.ApplicationLoader;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.R;
import org.telegram.messenger.UserConfig;
import org.telegram.messenger.forkgram.GiftReleaseAlerts;
import org.telegram.messenger.forkgram.ModPrivacy;
import org.telegram.ui.ActionBar.AlertDialog;
import org.telegram.ui.ActionBar.BaseFragment;
import org.telegram.ui.Components.DialogCapturePolicy;

/** Settings row action and status. Status reads never request catalog/permission changes. */
final class GiftReleaseSettings {
    private GiftReleaseSettings() { }

    static boolean allowsSettings(int account) {
        return GiftReleaseAlerts.foregroundUnlocked(account) && ModPrivacy.isVisibleActivatedAccount(account);
    }

    static boolean watching(int account) {
        return allowsSettings(account) && GiftReleaseAlerts.enabled(account);
    }

    static String detail(int account, boolean watching) {
        if (!watching || !allowsSettings(account)) return getString(R.string.ModGiftAlertsHint);
        long last = GiftReleaseAlerts.lastVerified(account);
        String verification = last == 0 ? getString(R.string.ModGiftAlertsNoVerification)
                : LocaleController.formatString(R.string.ModGiftAlertsChecked,
                LocaleController.formatDateTime(last / 1000, true));
        return verification + "\n" + waitingReason(account);
    }

    private static String waitingReason(int account) {
        if (!GiftReleaseAlerts.storeAvailable(account)) return getString(R.string.ModGiftAlertsStoreUnavailable);
        if (!GiftReleaseAlerts.canNotify(false)) return getString(R.string.ModGiftAlertsNotificationsPaused);
        if (!ApplicationLoader.isNetworkOnline()) return getString(R.string.ModGiftAlertsOffline);

        long until = GiftReleaseAlerts.nextAllowedAt(account);
        long retry = GiftReleaseAlerts.nextRetryAt(account);
        // Report the later gate if both are active; it is a lower bound, not an appointment.
        if (retry > until) return LocaleController.formatString(R.string.ModGiftAlertsRetry,
                LocaleController.formatDateTime(retry / 1000, true));
        if (until > 0) return LocaleController.formatString(R.string.ModGiftAlertsWait,
                LocaleController.formatDateTime(until / 1000, true));
        return getString(GiftReleaseAlerts.hasBaseline(account) ? R.string.ModGiftAlertsChecking : R.string.ModGiftAlertsPending);
    }

    static void toggle(BaseFragment host) {
        final Activity owner = host.getParentActivity();
        final int account = host.getCurrentAccount();
        if (!ModDialogChoices.isCurrentOwner(host, owner, account) || !allowsSettings(account)) return;
        final boolean watching = GiftReleaseAlerts.enabled(account);
        if (watching) {
            // If Android muted an existing subscription, give the owner a way to repair it
            // without turning it off and accidentally discarding its deduplication history.
            if (!GiftReleaseAlerts.storeAvailable(account) || GiftReleaseAlerts.canNotify(false)) {
                GiftReleaseAlerts.reset(account);
                return;
            }
        } else if (GiftReleaseAlerts.enable(account)) return;
        final long ownerId = UserConfig.getInstance(account).getClientUserId();
        final long consent = GiftReleaseAlerts.consentVersion(account);
        AlertDialog.Builder help = new AlertDialog.Builder(owner, host.getResourceProvider()).setTitle(getString(R.string.ModGiftAlertsTitle));
        if (GiftReleaseAlerts.storeAvailable(account)) {
            help.setMessage(getString(watching ? R.string.ModGiftAlertsSuspended : R.string.ModGiftAlertsBlocked)).setNegativeButton(getString(R.string.Cancel), null)
                    .setPositiveButton(getString(R.string.NotificationsPermissionSettings), (dialog, which) -> {
                        if (!currentPrompt(host, owner, account, ownerId, consent, dialog)
                                || !GiftReleaseAlerts.storeAvailable(account) || GiftReleaseAlerts.canNotify(false)) return;
                        try {
                            owner.startActivity(GiftReleaseAlerts.androidSettings(owner));
                        } catch (ActivityNotFoundException | SecurityException unavailable) {
                            Toast.makeText(owner, getString(R.string.ModGiftAlertsBlocked), Toast.LENGTH_LONG).show();
                        }
                    });
            if (watching) {
                help.setNeutralButton(getString(R.string.ModGiftAlertsDisable), (dialog, which) -> {
                    if (currentPrompt(host, owner, account, ownerId, consent, dialog) && GiftReleaseAlerts.enabled(account)) {
                        GiftReleaseAlerts.reset(account);
                    }
                });
            }
        } else {
            help.setMessage(getString(R.string.ModGiftAlertsStoreUnavailable)).setPositiveButton(getString(R.string.OK), null);
        }
        AlertDialog dialog = help.create();
        DialogCapturePolicy.inherit(dialog, owner);
        host.showDialog(dialog);
    }

    private static boolean currentPrompt(BaseFragment host, Activity owner, int account, long ownerId, long consent, AlertDialog dialog) {
        return ownerId != 0 && ModDialogChoices.acceptsClick(host, owner, account, dialog)
                && host.getVisibleDialog() == dialog && UserConfig.getInstance(account).getClientUserId() == ownerId
                && allowsSettings(account)
                && GiftReleaseAlerts.consentVersion(account) == consent;
    }
}
