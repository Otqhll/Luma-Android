package org.telegram.ui;

import static org.telegram.messenger.LocaleController.getString;

import android.content.Context;
import android.content.DialogInterface;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.Toast;

import org.telegram.messenger.R;
import org.telegram.messenger.forkgram.CustomUiConfig;
import org.telegram.messenger.forkgram.ModResetGroup;
import org.telegram.ui.ActionBar.AlertDialog;
import org.telegram.ui.ActionBar.BaseFragment;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Cells.CheckBoxCell;
import org.telegram.ui.Components.LayoutHelper;

import java.util.EnumSet;

final class ModResetDialog {
    private static String label(ModResetGroup group) {
        return getString(switch (group) {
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

    static void show(BaseFragment host) {
        Context context = host.getParentActivity();
        if (context == null) return;
        EnumSet<ModResetGroup> available = CustomUiConfig.savedGroups();
        if (available.isEmpty()) {
            Toast.makeText(context, getString(R.string.ModResetEmpty), Toast.LENGTH_SHORT).show();
            return;
        }
        EnumSet<ModResetGroup> selected = EnumSet.noneOf(ModResetGroup.class);
        LinearLayout options = new LinearLayout(context);
        options.setOrientation(LinearLayout.VERTICAL);
        AlertDialog picker = new AlertDialog.Builder(context, host.getResourceProvider())
                .setTitle(getString(R.string.ModResetTitle))
                .setMessage(getString(R.string.ModResetHint))
                .setView(options)
                .setNegativeButton(getString(R.string.Cancel), null)
                .setPositiveButton(getString(R.string.Continue), (d, which) -> {
                    if (!selected.isEmpty()) confirm(host, selected.clone());
                }).create();
        for (ModResetGroup group : available) {
            CheckBoxCell cell = new CheckBoxCell(context, CheckBoxCell.TYPE_CHECK_BOX_DEFAULT, host.getResourceProvider());
            cell.setText(label(group), "", false, false);
            cell.setFocusable(true);
            cell.setBackground(Theme.createSelectorDrawable(host.getThemedColor(Theme.key_listSelector), Theme.RIPPLE_MASK_ALL));
            cell.setOnClickListener(v -> {
                if (!selected.add(group)) selected.remove(group);
                cell.setChecked(selected.contains(group), true);
                updateButton(picker, !selected.isEmpty());
            });
            options.addView(cell, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));
        }
        if (host.showDialog(picker) != null) updateButton(picker, false);
    }

    private static void updateButton(AlertDialog dialog, boolean enabled) {
        View next = dialog.getButton(DialogInterface.BUTTON_POSITIVE);
        if (next != null) {
            next.setEnabled(enabled);
            next.setAlpha(enabled ? 1f : .5f);
        }
    }

    private static void confirm(BaseFragment host, EnumSet<ModResetGroup> groups) {
        Context context = host.getParentActivity();
        if (context == null) return;
        StringBuilder text = new StringBuilder();
        for (ModResetGroup group : groups) {
            if (text.length() > 0) text.append('\n');
            text.append("• ").append(label(group));
        }
        AlertDialog dialog = new AlertDialog.Builder(context, host.getResourceProvider())
                .setTitle(getString(R.string.ModResetConfirm))
                .setMessage(text)
                .setNegativeButton(getString(R.string.Cancel), null)
                .setPositiveButton(getString(R.string.Reset), (d, which) -> {
                    CustomUiConfig.resetGroups(groups);
                    Toast.makeText(context, getString(R.string.ModResetDone), Toast.LENGTH_SHORT).show();
                }).create();
        if (host.showDialog(dialog) != null) dialog.redPositive();
    }
}
