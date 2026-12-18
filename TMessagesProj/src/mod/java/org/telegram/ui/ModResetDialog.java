package org.telegram.ui;

import static org.telegram.messenger.LocaleController.getString;
import static org.telegram.ui.ModDialogChoices.acceptsClick;
import static org.telegram.ui.ModDialogChoices.choice;
import static org.telegram.ui.ModDialogChoices.isCurrentOwner;
import static org.telegram.ui.ModDialogChoices.updateButton;

import android.app.Activity;
import android.text.TextUtils;
import android.widget.LinearLayout;
import android.widget.Toast;

import org.telegram.messenger.LocaleController;
import org.telegram.messenger.R;
import org.telegram.messenger.forkgram.CustomUiConfig;
import org.telegram.messenger.forkgram.GiftReleaseAlerts;
import org.telegram.messenger.forkgram.MainScreenBackground;
import org.telegram.messenger.forkgram.ModPrivacy;
import org.telegram.messenger.forkgram.ModResetGroup;
import org.telegram.messenger.forkgram.ModResetSelection;
import org.telegram.messenger.forkgram.ModTabs;
import org.telegram.ui.ActionBar.AlertDialog;
import org.telegram.ui.ActionBar.BaseFragment;
import org.telegram.ui.Cells.CheckBoxCell;
import org.telegram.ui.Components.DialogCapturePolicy;

import java.util.Arrays;
import java.util.EnumMap;
import java.util.EnumSet;

final class ModResetDialog {
    private static String label(ModResetGroup group) {
        return getString(switch (group) {
            case CHAT_TOOLS -> R.string.ModChatTools;
            case MESSAGES -> R.string.ModMessageTools;
            case MUSIC -> R.string.ModMusicTitle;
            case PROFILES -> R.string.ModResetProfiles;
            case NOTIFICATIONS -> R.string.ModFastNotifications;
            case GIFTS -> R.string.ModGiftAnimations;
            case MODE -> R.string.CustomStudioModeRow;
            case WALLPAPER -> R.string.ModResetWallpaper;
            case MOTION -> R.string.ModResetMotion;
            case HOME -> R.string.ModResetHome;
            case APPEARANCE -> R.string.CustomStudioSectionTitle;
            case BUTTONS -> R.string.CustomStudioCatButtons;
            case PANELS -> R.string.CustomStudioCatPanels;
            case ROWS -> R.string.CustomStudioCatRows;
            case CHAT -> R.string.CustomStudioCatChat;
            case GLASS -> R.string.ChatStyleMenuItem;
        });
    }

    private static String slotLabel(int index) {
        return LocaleController.formatString(R.string.ModResetSlot, index + 1);
    }

    static void show(BaseFragment host) {
        Activity context = host.getParentActivity();
        int account = host.getCurrentAccount();
        if (!isCurrentOwner(host, context, account)) return;
        EnumSet<ModResetGroup> available = CustomUiConfig.savedGroups();
        boolean hasDock = ModTabs.isHidden(account);
        boolean hasGiftAlerts = GiftReleaseSettings.watching(account);
        long giftConsent = GiftReleaseAlerts.consentVersion(account);
        ModResetSelection selected = new ModResetSelection();
        CustomUiConfig.SavedStyle[] shown = new CustomUiConfig.SavedStyle[ModResetSelection.SLOT_COUNT];
        boolean[] masking = maskingState();
        String title = available.contains(ModResetGroup.HOME) ? MainScreenBackground.getCustomClientTitleRaw() : null;
        LinearLayout options = new LinearLayout(context);
        options.setOrientation(LinearLayout.VERTICAL);
        AlertDialog picker = new AlertDialog.Builder(context, host.getResourceProvider())
                .setTitle(getString(R.string.ModResetTitle))
                .setMessage(getString(R.string.ModResetHint))
                .setView(options)
                .setNeutralButton(ModPersonalOptionReset.hasSaved() ? getString(R.string.LumaResetOne) : null,
                        (dialog, which) -> {
                            if (host.getVisibleDialog() == dialog && acceptsClick(host, context, account, dialog)) {
                                ModPersonalOptionReset.show(host, context, account);
                            }
                        })
                .setNegativeButton(getString(R.string.Cancel), null)
                .setPositiveButton(getString(R.string.Continue), (d, which) -> {
                    if (!acceptsClick(host, context, account, d)) return;
                    if (selected.isEmpty() || !selectionMatches(context, selected, shown, masking, title)) return;
                    confirm(host, context, account, selected.snapshot(), shown, masking, title, giftConsent);
                }).create();

        if (!available.isEmpty() || hasDock || hasGiftAlerts) {
            CheckBoxCell all = choice(host, options, getString(R.string.ModResetSelectSettings));
            EnumMap<ModResetGroup, CheckBoxCell> cells = new EnumMap<>(ModResetGroup.class);
            for (ModResetGroup group : available) cells.put(group, choice(host, options, label(group)));
            CheckBoxCell dock = hasDock ? choice(host, options, getString(R.string.ModHideDock)) : null;
            CheckBoxCell gift = hasGiftAlerts ? choice(host, options, getString(R.string.ModGiftAlertsTitle)) : null;
            Runnable refresh = () -> {
                all.setChecked(selected.allSettings(available, hasDock) && (!hasGiftAlerts || selected.giftAlerts), true);
                for (ModResetGroup group : available) cells.get(group).setChecked(selected.groups.contains(group), true);
                if (dock != null) dock.setChecked(selected.dock, true);
                if (gift != null) gift.setChecked(selected.giftAlerts, true);
                updateButton(picker, !selected.isEmpty());
            };
            all.setOnClickListener(v -> {
                boolean select = !(selected.allSettings(available, hasDock) && (!hasGiftAlerts || selected.giftAlerts));
                selected.selectSettings(available, hasDock, select);
                selected.giftAlerts = select && hasGiftAlerts;
                refresh.run();
            });
            for (ModResetGroup group : available) {
                cells.get(group).setOnClickListener(v -> {
                    if (!selected.groups.add(group)) selected.groups.remove(group);
                    refresh.run();
                });
            }
            if (gift != null) gift.setOnClickListener(v -> {
                selected.giftAlerts = !selected.giftAlerts;
                refresh.run();
            });
            if (dock != null) dock.setOnClickListener(v -> {
                selected.dock = !selected.dock;
                refresh.run();
            });
        }

        for (int i = 0; i < ModResetSelection.SLOT_COUNT; i++) {
            final int slot = i;
            if (!CustomUiConfig.hasSlotSettings(slot)) continue;
            shown[slot] = CustomUiConfig.getSavedStyle(slot);
            CheckBoxCell cell = choice(host, options, slotLabel(slot));
            cell.setOnClickListener(v -> {
                selected.toggleSlot(slot);
                cell.setChecked(selected.slot(slot), true);
                updateButton(picker, !selected.isEmpty());
            });
        }
        if (masking != null) {
            CheckBoxCell cell = choice(host, options, getString(R.string.ModResetMasking));
            cell.setOnClickListener(v -> {
                selected.masking = !selected.masking;
                cell.setChecked(selected.masking, true);
                updateButton(picker, !selected.isEmpty());
            });
        }
        DialogCapturePolicy.inherit(picker, context);
        if (options.getChildCount() == 0) {
            Toast.makeText(context, getString(R.string.ModResetEmpty), Toast.LENGTH_SHORT).show();
        } else if (host.showDialog(picker) != null) {
            updateButton(picker, false);
        }
    }

    // Only the local display flags, never the data they mask. Locked or absent
    // preferences are not available for reset.
    private static boolean[] maskingState() {
        if (!ModPrivacy.hasMaskingPreferences()) return null;
        ModPrivacy.Field[] fields = ModPrivacy.Field.values();
        boolean[] state = new boolean[fields.length + 1];
        state[0] = ModPrivacy.hideSensitiveData();
        for (int i = 0; i < fields.length; i++) state[i + 1] = fields[i].selected();
        return state;
    }

    private static boolean selectionMatches(Activity context, ModResetSelection selected,
                                            CustomUiConfig.SavedStyle[] shown, boolean[] masking, String title) {
        if (selected.groups.contains(ModResetGroup.HOME)
                && !TextUtils.equals(title, MainScreenBackground.getCustomClientTitleRaw())) {
            Toast.makeText(context, getString(R.string.ModResetHomeChanged), Toast.LENGTH_LONG).show();
            return false;
        }
        if (selected.masking && !Arrays.equals(masking, maskingState())) {
            Toast.makeText(context, getString(R.string.ModResetMaskingChanged), Toast.LENGTH_LONG).show();
            return false;
        }
        for (int i = 0; i < shown.length; i++) {
            if (!selected.slot(i)) continue;
            if (!CustomUiConfig.hasSlotSettings(i) || !CustomUiConfig.isCurrentSavedStyle(i, shown[i])) {
                Toast.makeText(context, getString(R.string.ModResetStyleChanged), Toast.LENGTH_LONG).show();
                return false;
            }
        }
        return true;
    }

    private static void confirm(BaseFragment host, Activity context, int account, ModResetSelection selected,
                                CustomUiConfig.SavedStyle[] shown, boolean[] masking, String title, long giftConsent) {
        StringBuilder text = new StringBuilder();
        for (ModResetGroup group : selected.groups) text.append("• ").append(label(group)).append('\n');
        if (selected.giftAlerts) text.append("• ").append(getString(R.string.ModGiftAlertsTitle)).append('\n');
        if (selected.dock) text.append("• ").append(getString(R.string.ModHideDock)).append('\n');
        for (int i = 0; i < ModResetSelection.SLOT_COUNT; i++) {
            if (selected.slot(i)) text.append("• ").append(slotLabel(i)).append('\n');
        }
        if (selected.masking) text.append("\n").append(getString(R.string.ModResetMaskingWarning));
        AlertDialog dialog = new AlertDialog.Builder(context, host.getResourceProvider())
                .setTitle(getString(R.string.ModResetConfirm))
                .setMessage(text)
                .setNegativeButton(getString(R.string.Cancel), null)
                .setPositiveButton(getString(R.string.Reset), (d, which) -> {
                    if (!acceptsClick(host, context, account, d)) return;
                    if (!selectionMatches(context, selected, shown, masking, title)) return;
                    if (selected.giftAlerts) {
                        if (!GiftReleaseSettings.watching(account) || GiftReleaseAlerts.consentVersion(account) != giftConsent) {
                            Toast.makeText(context, getString(R.string.ModGiftAlertsResetChanged), Toast.LENGTH_LONG).show();
                            return;
                        }
                        GiftReleaseAlerts.reset(account);
                    }
                    CustomUiConfig.resetGroups(selected, account);
                    Toast.makeText(context, getString(R.string.ModResetDone), Toast.LENGTH_SHORT).show();
                }).create();
        DialogCapturePolicy.inherit(dialog, context);
        if (host.showDialog(dialog) != null) dialog.redPositive();
    }
}
