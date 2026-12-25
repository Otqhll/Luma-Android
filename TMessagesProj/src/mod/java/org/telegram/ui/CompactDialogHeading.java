package org.telegram.ui;

import static org.telegram.messenger.AndroidUtilities.dp;
import static org.telegram.messenger.LocaleController.getString;

import android.content.Context;
import android.os.Build;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.LocaleController;
import org.telegram.ui.ActionBar.AlertDialog;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.ActionBar.ThemeBind;

/** The window can shrink after opening. Keep the heading in Telegram's own scroll area. */
record CompactDialogHeading(TextView label) {
    static CompactDialogHeading forHost(ChatActivity host, int id) {
        return create(host.getParentActivity(), host.getResourceProvider(), id);
    }

    static CompactDialogHeading create(Context context, Theme.ResourcesProvider resources, int id) {
        TextView label = new TextView(context);
        label.setText(getString(id));
        label.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 20);
        label.setTypeface(AndroidUtilities.bold());
        label.setLetterSpacing(-0.015f);
        label.setLineSpacing(dp(2), 1.05f);
        label.setTextDirection(LocaleController.isRTL ? View.TEXT_DIRECTION_RTL : View.TEXT_DIRECTION_LTR);
        label.setGravity((LocaleController.isRTL ? Gravity.RIGHT : Gravity.LEFT) | Gravity.TOP);
        ThemeBind.textColor(label, Theme.key_dialogTextBlack, resources);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) label.setAccessibilityHeading(true);
        return new CompactDialogHeading(label);
    }

    AlertDialog.Builder header(AlertDialog.Builder builder, CharSequence content) {
        // With no message Telegram already includes space above the list or editor.
        label.setPadding(dp(2), dp(content == null ? 6 : 16), dp(2), dp(content == null ? 4 : 6));
        return builder.aboveMessageView(label).setMessage(content);
    }

    void afterShow(AlertDialog dialog) {
        ModActionKeys.enableButtons(dialog);
        if (dialog.getItemsCount() != 0 && dialog.isShowing() && dialog.getWindow() != null) {
            enableMenuKeys(dialog.getWindow().getDecorView());
        }
        // Preserve the window title after Telegram has built the scrolling content.
        dialog.setTitle(label.getText());
        if (dialog.getWindow() != null) dialog.getWindow().setTitle(label.getText());
    }

    // Iterate actual rows, not their tags: unavailable choices leave gaps.
    private static void enableMenuKeys(View view) {
        if (view instanceof AlertDialog.AlertDialogCell) {
            ModActionKeys.bind(view);
        } else if (view instanceof ViewGroup group) {
            for (int i = 0; i < group.getChildCount(); i++) enableMenuKeys(group.getChildAt(i));
        }
    }
}
