package org.telegram.ui;

import static org.telegram.messenger.AndroidUtilities.dp;
import static org.telegram.messenger.LocaleController.getString;

import android.app.Dialog;
import android.content.DialogInterface;
import android.os.Bundle;
import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.view.inputmethod.EditorInfo;
import android.widget.EditText;
import android.widget.FrameLayout;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.R;
import org.telegram.messenger.UserConfig;
import org.telegram.ui.ActionBar.AlertDialog;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Components.AlertsCreator;
import org.telegram.ui.Components.DialogCapturePolicy;
import org.telegram.ui.Components.LayoutHelper;

final class ChatShortcuts {
    private ChatShortcuts() {}

    private static boolean active(ChatActivity host) {
        return !host.isFinished && !host.isPaused() && host.getParentActivity() != null && host.canNavigateHistory();
    }

    static void show(ChatActivity host) {
        if (!active(host)) return;
        int account = host.getCurrentAccount();
        long self = UserConfig.getInstance(account).getClientUserId();
        String[] actions = {getString(R.string.JumpToDate), getString(R.string.ModJumpToNumber),
                host.getDialogId() == self ? null : getString(R.string.SavedMessages), getString(R.string.ModMusicTitle),
                DraftTools.available(host) ? getString(R.string.ModDraftTools) : null};
        int[] icons = {R.drawable.msg_calendar, R.drawable.msg_search, R.drawable.msg_saved, R.drawable.msg_filled_data_music, R.drawable.msg_text_outlined};
        AlertDialog menu = new AlertDialog.Builder(host.getParentActivity(), host.getResourceProvider())
                .setTitle(getString(R.string.ModChatShortcuts))
                .setItems(actions, icons, (d, index) -> {
                    if (!active(host) || host.getCurrentAccount() != account) return;
                    switch (index) {
                        case 0 -> {
                            Dialog calendar = AlertsCreator.createCalendarPickerDialog(host.getParentActivity(), 1375315200000L,
                                    date -> {
                                        if (active(host)) host.jumpToDate(date);
                                    }, host.getResourceProvider()).create();
                            DialogCapturePolicy.inherit(calendar, host.getParentActivity());
                            host.showDialog(calendar);
                        }
                        case 1 -> askMessageId(host);
                        case 2 -> {
                            Bundle args = new Bundle();
                            args.putLong("user_id", self);
                            ChatActivity saved = new ChatActivity(args);
                            saved.setCurrentAccount(account);
                            host.presentFragment(saved);
                        }
                        case 3 -> host.presentFragment(new MusicFolderActivity(account));
                        case 4 -> DraftTools.show(host);
                    }
                }).setNegativeButton(getString(R.string.Cancel), null).create();
        DialogCapturePolicy.inherit(menu, host.getParentActivity());
        host.showDialog(menu);
    }

    private static void askMessageId(ChatActivity host) {
        FrameLayout box = new FrameLayout(host.getParentActivity());
        box.setPadding(dp(20), 0, dp(20), dp(8));
        EditText field = new EditText(host.getParentActivity());
        field.setTextColor(host.getThemedColor(Theme.key_dialogTextBlack));
        field.setHintTextColor(host.getThemedColor(Theme.key_dialogTextGray));
        field.setHint(getString(R.string.ModMessageNumber));
        field.setSingleLine();
        field.setInputType(InputType.TYPE_CLASS_NUMBER);
        field.setImeOptions(EditorInfo.IME_ACTION_GO);
        box.addView(field, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));
        AlertDialog dialog = new AlertDialog.Builder(host.getParentActivity(), host.getResourceProvider())
                .setTitle(getString(R.string.ModJumpToNumber)).setView(box)
                .setNegativeButton(getString(R.string.Cancel), null)
                .setPositiveButton(getString(R.string.ModGoToMessage), (d, i) -> {
                    int id = MessageTextTools.messageId(field.getText());
                    if (id > 0 && active(host)) host.scrollToMessageId(id, 0, true, 0, false, 0);
                }).create();
        DialogCapturePolicy.inherit(dialog, host.getParentActivity());
        dialog.setFocusable(true);
        if (host.showDialog(dialog) == null) return;
        android.view.View go = dialog.getButton(DialogInterface.BUTTON_POSITIVE);
        go.setEnabled(false);
        field.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override public void afterTextChanged(Editable s) {}
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) {
                go.setEnabled(MessageTextTools.messageId(s) > 0);
            }
        });
        field.setOnEditorActionListener((v, action, event) ->
                action == EditorInfo.IME_ACTION_GO && go.isEnabled() && go.performClick());
        field.requestFocus();
        field.post(() -> {
            if (dialog.isShowing()) AndroidUtilities.showKeyboard(field);
        });
    }
}
