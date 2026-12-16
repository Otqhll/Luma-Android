package org.telegram.ui;

import static org.telegram.messenger.LocaleController.getString;

import android.content.Context;
import android.content.DialogInterface;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.Toast;

import org.telegram.messenger.LocaleController;
import org.telegram.messenger.R;
import org.telegram.messenger.forkgram.CustomUiConfig;
import org.telegram.messenger.forkgram.ModResetGroup;
import org.telegram.messenger.forkgram.ModResetSelection;
import org.telegram.messenger.forkgram.ModTabs;
import org.telegram.ui.ActionBar.AlertDialog;
import org.telegram.ui.ActionBar.BaseFragment;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Cells.CheckBoxCell;
import org.telegram.ui.Components.LayoutHelper;

import java.util.EnumMap;
import java.util.EnumSet;

final class ModResetDialog {
    private static String label(ModResetGroup group) {
        return getString(switch (group) {
            case GHOST -> R.string.ModGhost;
            case SPONSORED -> R.string.ModHideSponsored;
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

    private static CheckBoxCell choice(BaseFragment host, LinearLayout options, String title) {
        CheckBoxCell cell = new CheckBoxCell(options.getContext(), CheckBoxCell.TYPE_CHECK_BOX_DEFAULT, host.getResourceProvider());
        cell.setText(title, "", false, false);
        cell.setFocusable(true);
        cell.setBackground(Theme.createSelectorDrawable(host.getThemedColor(Theme.key_listSelector), Theme.RIPPLE_MASK_ALL));
        options.addView(cell, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));
        return cell;
    }

    static void show(BaseFragment host) {
        Context context = host.getParentActivity();
        if (context == null) return;
        EnumSet<ModResetGroup> available = CustomUiConfig.savedGroups();
        boolean hasDock = ModTabs.isHidden(host.getCurrentAccount());
        ModResetSelection selected = new ModResetSelection();
        LinearLayout options = new LinearLayout(context);
        options.setOrientation(LinearLayout.VERTICAL);
        AlertDialog picker = new AlertDialog.Builder(context, host.getResourceProvider())
                .setTitle(getString(R.string.ModResetTitle))
                .setMessage(getString(R.string.ModResetHint))
                .setView(options)
                .setNegativeButton(getString(R.string.Cancel), null)
                .setPositiveButton(getString(R.string.Continue), (d, which) -> {
                    if (!selected.isEmpty()) confirm(host, selected);
                }).create();

        if (!available.isEmpty() || hasDock) {
            CheckBoxCell all = choice(host, options, getString(R.string.ModResetSelectSettings));
            EnumMap<ModResetGroup, CheckBoxCell> cells = new EnumMap<>(ModResetGroup.class);
            for (ModResetGroup group : available) cells.put(group, choice(host, options, label(group)));
            CheckBoxCell dock = hasDock ? choice(host, options, getString(R.string.ModHideDock)) : null;
            Runnable refresh = () -> {
                all.setChecked(selected.allSettings(available, hasDock), true);
                for (ModResetGroup group : available) cells.get(group).setChecked(selected.groups.contains(group), true);
                if (dock != null) dock.setChecked(selected.dock, true);
                updateButton(picker, !selected.isEmpty());
            };
            all.setOnClickListener(v -> {
                selected.selectSettings(available, hasDock, !selected.allSettings(available, hasDock));
                refresh.run();
            });
            for (ModResetGroup group : available) {
                cells.get(group).setOnClickListener(v -> {
                    if (!selected.groups.add(group)) selected.groups.remove(group);
                    refresh.run();
                });
            }
            if (dock != null) dock.setOnClickListener(v -> {
                selected.dock = !selected.dock;
                refresh.run();
            });
        }

        for (int i = 0; i < ModResetSelection.SLOT_COUNT; i++) {
            final int slot = i;
            if (!CustomUiConfig.hasSlotSettings(slot)) continue;
            CheckBoxCell cell = choice(host, options, slotLabel(slot));
            cell.setOnClickListener(v -> {
                selected.toggleSlot(slot);
                cell.setChecked(selected.slot(slot), true);
                updateButton(picker, !selected.isEmpty());
            });
        }
        if (options.getChildCount() == 0) {
            Toast.makeText(context, getString(R.string.ModResetEmpty), Toast.LENGTH_SHORT).show();
        } else if (host.showDialog(picker) != null) {
            updateButton(picker, false);
        }
    }

    private static void updateButton(AlertDialog dialog, boolean enabled) {
        View next = dialog.getButton(DialogInterface.BUTTON_POSITIVE);
        if (next != null) {
            next.setEnabled(enabled);
            next.setAlpha(enabled ? 1f : .5f);
        }
    }

    private static void confirm(BaseFragment host, ModResetSelection selected) {
        Context context = host.getParentActivity();
        if (context == null) return;
        StringBuilder text = new StringBuilder();
        for (ModResetGroup group : selected.groups) text.append("• ").append(label(group)).append('\n');
        if (selected.dock) text.append("• ").append(getString(R.string.ModHideDock)).append('\n');
        for (int i = 0; i < ModResetSelection.SLOT_COUNT; i++) {
            if (selected.slot(i)) text.append("• ").append(slotLabel(i)).append('\n');
        }
        AlertDialog dialog = new AlertDialog.Builder(context, host.getResourceProvider())
                .setTitle(getString(R.string.ModResetConfirm))
                .setMessage(text)
                .setNegativeButton(getString(R.string.Cancel), null)
                .setPositiveButton(getString(R.string.Reset), (d, which) -> {
                    CustomUiConfig.resetGroups(selected, host.getCurrentAccount());
                    Toast.makeText(context, getString(R.string.ModResetDone), Toast.LENGTH_SHORT).show();
                }).create();
        if (host.showDialog(dialog) != null) dialog.redPositive();
    }
}
