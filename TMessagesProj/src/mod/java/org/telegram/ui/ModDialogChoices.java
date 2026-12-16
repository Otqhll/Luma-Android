package org.telegram.ui;

import android.content.DialogInterface;
import android.view.View;
import android.widget.LinearLayout;

import org.telegram.ui.ActionBar.AlertDialog;
import org.telegram.ui.ActionBar.BaseFragment;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Cells.CheckBoxCell;
import org.telegram.ui.Components.LayoutHelper;

final class ModDialogChoices {
    private ModDialogChoices() {}

    static CheckBoxCell choice(BaseFragment host, LinearLayout options, String title) {
        CheckBoxCell cell = new CheckBoxCell(options.getContext(), CheckBoxCell.TYPE_CHECK_BOX_DEFAULT, host.getResourceProvider());
        cell.setText(title, "", false, false);
        cell.setFocusable(true);
        cell.setBackground(Theme.createSelectorDrawable(host.getThemedColor(Theme.key_listSelector), Theme.RIPPLE_MASK_ALL));
        options.addView(cell, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));
        return cell;
    }

    static void updateButton(AlertDialog dialog, boolean enabled) {
        View next = dialog.getButton(DialogInterface.BUTTON_POSITIVE);
        if (next != null) {
            next.setEnabled(enabled);
            next.setAlpha(enabled ? 1f : .5f);
        }
    }
}
