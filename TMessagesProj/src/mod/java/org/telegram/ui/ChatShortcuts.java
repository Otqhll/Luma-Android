package org.telegram.ui;

import static org.telegram.messenger.AndroidUtilities.dp;
import static org.telegram.messenger.LocaleController.getString;

import android.app.Activity;
import android.app.Dialog;
import android.content.DialogInterface;
import android.os.Build;
import android.os.Bundle;
import android.text.InputType;
import android.view.KeyEvent;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.TextView;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.R;
import org.telegram.messenger.UserConfig;
import org.telegram.messenger.utils.TextWatcherImpl;
import org.telegram.ui.ActionBar.AlertDialog;
import org.telegram.ui.ActionBar.BottomSheet;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Components.AlertsCreator;
import org.telegram.ui.Components.DialogCapturePolicy;
import org.telegram.ui.Components.LayoutHelper;

import java.text.DateFormat;
import java.util.Calendar;
import java.util.GregorianCalendar;
import java.util.Locale;
import java.util.TimeZone;

final class ChatShortcuts {
    private ChatShortcuts() {}

    private static boolean active(ChatActivity host) {
        if (host == null) return false;
        Activity activity = host.getParentActivity();
        return activity != null && !activity.isFinishing() && !activity.isDestroyed()
                && !host.isFinished && !host.isRemovingFromStack() && !host.isPaused() && host.canNavigateHistory();
    }

    /** Do not apply a queued shortcut to a different account, screen or conversation. */
    private record Session(ChatActivity host, Activity activity, int account, long self, long peer, long topic) {
        boolean accepts(DialogInterface source) {
            return source instanceof Dialog dialog && dialog.isShowing() && host.getVisibleDialog() == dialog
                    && !(dialog instanceof AlertDialog alert && alert.isDismissed())
                    && !(dialog instanceof BottomSheet sheet && sheet.isDismissed())
                    && active(host) && host.getParentActivity() == activity && host.getCurrentAccount() == account
                    && host.getDialogId() == peer && host.getTopicId() == topic
                    && UserConfig.getInstance(account).getClientUserId() == self;
        }
    }

    static void show(ChatActivity host) {
        if (!active(host)) return;
        int account = host.getCurrentAccount();
        long self = UserConfig.getInstance(account).getClientUserId();
        Session session = new Session(host, host.getParentActivity(), account, self, host.getDialogId(), host.getTopicId());
        long migratedPeer = host.lumaMigratedHistoryPeer();
        String[] actions = {getString(R.string.JumpToDate), getString(R.string.ModJumpToNumber),
                host.getDialogId() == self ? null : getString(R.string.SavedMessages), getString(R.string.ModMusicTitle),
                DraftTools.available(host) ? getString(R.string.ModDraftTools) : null,
                migratedPeer != 0 ? getString(R.string.ModJumpToMigratedNumber) : null};
        int[] icons = {R.drawable.msg_calendar, R.drawable.msg_search, R.drawable.msg_saved, R.drawable.msg_filled_data_music,
                R.drawable.msg_text_outlined, R.drawable.msg_search};
        CompactDialogHeading title = CompactDialogHeading.forHost(host, R.string.ModChatShortcuts);
        AlertDialog.Builder builder = title.header(
                new AlertDialog.Builder(host.getParentActivity(), host.getResourceProvider()), null)
                .setItems(actions, icons, (d, index) -> {
                    if (!session.accepts(d)) return;
                    switch (index) {
                        case 0 -> calendar(session);
                        case 1 -> askDestination(session, false, 0);
                        case 2 -> {
                            Bundle args = new Bundle();
                            args.putLong("user_id", self);
                            ChatActivity saved = new ChatActivity(args);
                            saved.setCurrentAccount(account);
                            host.presentFragment(saved);
                        }
                        case 3 -> host.presentFragment(new MusicFolderActivity(account));
                        case 4 -> DraftTools.show(host);
                        case 5 -> askDestination(session, false, migratedPeer);
                    }
                }).setNegativeButton(getString(R.string.Cancel), null);
        boolean hasQuickDates = ChatDatePresets.dates(System.currentTimeMillis(), TimeZone.getDefault()).length > 0;
        boolean narrow = session.activity().getResources().getConfiguration().screenWidthDp < 384;
        if (hasQuickDates) {
            builder.setNeutralButton(getString(narrow ? R.string.ModQuickDatesShort : R.string.ModQuickDates), (d, which) -> {
                if (session.accepts(d)) quickDates(session);
            });
        }
        AlertDialog menu = builder.create();
        DialogCapturePolicy.inherit(menu, session.activity());
        if (host.showDialog(menu) == null) return;
        title.afterShow(menu);
        if (hasQuickDates && menu.getWindow() != null && menu.getButton(DialogInterface.BUTTON_NEUTRAL) instanceof TextView action) {
            String full = getString(R.string.ModQuickDates);
            String compact = getString(R.string.ModQuickDatesShort);
            action.setContentDescription(full);
            menu.getWindow().getDecorView().addOnLayoutChangeListener((v, l, t, r, b, oldL, oldT, oldR, oldB) -> {
                if (r <= l || r - l == oldR - oldL) return;
                String caption = r - l < dp(352) ? compact : full;
                if (!caption.contentEquals(action.getText())) action.setText(caption);
            });
        }
    }

    private static void calendar(Session session) {
        ChatActivity host = session.host();
        class Selection {
            Dialog sheet;
            void pick(int date) {
                if (session.accepts(sheet)) host.jumpToDate(date);
            }
        }
        Selection selection = new Selection();
        selection.sheet = AlertsCreator.createCalendarPickerDialog(session.activity(),
                ChatDatePresets.FIRST_DATE_MILLIS, selection::pick, host.getResourceProvider()).create();
        DialogCapturePolicy.inherit(selection.sheet, session.activity());
        host.showDialog(selection.sheet);
    }

    private static void quickDates(Session session) {
        int[] dates = ChatDatePresets.dates(System.currentTimeMillis(), TimeZone.getDefault());
        ChatActivity host = session.host();
        int[] labels = {R.string.ModQuickYesterday, R.string.ModQuickWeek, R.string.ModQuickMonth};
        String[] items = new String[dates.length + 1];
        items[dates.length] = getString(R.string.ModEnterDate);
        for (int i = 0; i < dates.length; i++) {
            items[i] = LocaleController.formatString(labels[i], LocaleController.formatSmallDateChat(dates[i]));
        }
        CompactDialogHeading title = CompactDialogHeading.forHost(host, R.string.JumpToDate);
        AlertDialog menu = title.header(new AlertDialog.Builder(session.activity(), host.getResourceProvider()), null)
                .setItems(items, (d, index) -> {
                    if (!session.accepts(d)) return;
                    if (index == dates.length) askDestination(session, true, 0);
                    else if (index >= 0 && index < dates.length) host.jumpToDate(dates[index]);
                })
                .setNegativeButton(getString(R.string.Cancel), null).create();
        DialogCapturePolicy.inherit(menu, session.activity());
        if (host.showDialog(menu) != null) title.afterShow(menu);
    }

    private static int destination(CharSequence value, boolean date) {
        return date ? ChatDatePresets.enteredDate(value, System.currentTimeMillis(), TimeZone.getDefault())
                : MessageTextTools.messageId(value);
    }

    // Spell out an accepted date in the existing heading. Never displace the
    // input or the action row, and keep the original window and field labels.
    private static void showParsedDate(TextView heading, View go, int seconds) {
        String label = getString(R.string.ModEnterDate);
        String action = null;
        if (seconds > 0) {
            Locale locale = LocaleController.getInstance().getCurrentLocale();
            if (locale == null) locale = Locale.getDefault();
            Calendar day = new GregorianCalendar(TimeZone.getDefault(), Locale.ROOT);
            day.setTimeInMillis(seconds * 1000L);
            DateFormat full = DateFormat.getDateInstance(DateFormat.FULL, locale);
            full.setCalendar(day);
            String date = full.format(day.getTime());
            action = getString(R.string.ModGoToMessage) + " · " + date;
            int width = heading.getWidth() - heading.getCompoundPaddingLeft() - heading.getCompoundPaddingRight();
            if (heading.getPaint().measureText(date) > width) {
                String weekday = day.getDisplayName(Calendar.DAY_OF_WEEK, Calendar.SHORT, locale);
                DateFormat shorter = DateFormat.getDateInstance(DateFormat.MEDIUM, locale);
                shorter.setCalendar(day);
                String compact = shorter.format(day.getTime());
                date = weekday == null ? compact : weekday + " · " + compact;
                if (heading.getPaint().measureText(date) > width) date = compact;
            }
            if (heading.getPaint().measureText(date) <= width) label = date;
        }
        if (!label.contentEquals(heading.getText())) heading.setText(label);
        if (!android.text.TextUtils.equals(action, go.getContentDescription())) go.setContentDescription(action);
    }

    private static void askDestination(Session session, boolean date, long migratedPeer) {
        ChatActivity host = session.host();
        FrameLayout box = new FrameLayout(host.getParentActivity());
        box.setPadding(dp(20), 0, dp(20), dp(8));
        class DestinationField extends EditText {
            int pressed;

            DestinationField() { super(host.getParentActivity()); }

            @Override public void onWindowFocusChanged(boolean focused) {
                if (!focused) pressed = KeyEvent.KEYCODE_UNKNOWN;
                super.onWindowFocusChanged(focused);
            }
        }
        DestinationField field = new DestinationField();
        field.setTextColor(host.getThemedColor(Theme.key_dialogTextBlack));
        field.setHintTextColor(host.getThemedColor(Theme.key_dialogTextGray));
        field.setHint(getString(date ? R.string.ModDateExample : R.string.ModMessageNumber));
        field.setSingleLine();
        // A numeric key listener silently strips signs and separators from pasted
        // text. Ask for the keypad, but validate the complete, unchanged input.
        field.setRawInputType(date ? InputType.TYPE_CLASS_DATETIME | InputType.TYPE_DATETIME_VARIATION_DATE
                : InputType.TYPE_CLASS_NUMBER);
        field.setTextDirection(View.TEXT_DIRECTION_LTR);
        if (!date) {
            String full = getString(R.string.ModMessageNumber);
            field.addOnLayoutChangeListener((v, l, t, r, b, oldL, oldT, oldR, oldB) -> {
                if (r <= l || r - l == oldR - oldL) return;
                int room = r - l - field.getCompoundPaddingLeft() - field.getCompoundPaddingRight();
                String hint = field.getPaint().measureText(full) <= room ? full : "ID";
                if (!hint.contentEquals(field.getHint())) field.setHint(hint);
            });
        }
        field.setSaveEnabled(false);
        int options = EditorInfo.IME_ACTION_GO | EditorInfo.IME_FLAG_NO_EXTRACT_UI | EditorInfo.IME_FLAG_NO_FULLSCREEN;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            options |= EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING;
            field.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO);
        }
        field.setImeOptions(options);
        box.addView(field, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));
        CompactDialogHeading title = CompactDialogHeading.forHost(host, date ? R.string.ModEnterDate
                : migratedPeer != 0 ? R.string.ModJumpToMigratedNumber : R.string.ModJumpToNumber);
        field.setId(View.generateViewId());
        title.label().setLabelFor(field.getId());
        AlertDialog dialog = title.header(new AlertDialog.Builder(host.getParentActivity(), host.getResourceProvider()), null)
                .setView(box)
                .setNegativeButton(getString(R.string.Cancel), null)
                .setPositiveButton(getString(R.string.ModGoToMessage), (d, i) -> {
                    if (!session.accepts(d)) return;
                    int target = destination(field.getText(), date);
                    if (target <= 0) return;
                    if (date) host.jumpToDate(target);
                    else if (migratedPeer == 0 || migratedPeer == host.lumaMigratedHistoryPeer()) {
                        host.scrollToMessageId(target, 0, true, migratedPeer == 0 ? 0 : 1, false, 0);
                    }
                }).create();
        DialogCapturePolicy.inherit(dialog, host.getParentActivity());
        dialog.setFocusable(true);
        if (host.showDialog(dialog) == null) return;
        title.afterShow(dialog);
        View go = dialog.getButton(DialogInterface.BUTTON_POSITIVE);
        if (go == null) return;
        go.setEnabled(false);
        if (date) {
            TextView heading = title.label();
            heading.setContentDescription(getString(R.string.ModEnterDate));
            heading.addOnLayoutChangeListener((v, l, t, r, b, oldL, oldT, oldR, oldB) -> {
                if (r > l && r - l != oldR - oldL) showParsedDate(heading, go, destination(field.getText(), true));
            });
        }
        // A hardware Enter can span an edit, focus transfer or IME action. A release
        // belongs only to its own unmodified press, never to the next date or ID.
        class Submit implements TextWatcherImpl, View.OnKeyListener {
            int device;
            long time;
            int lastTarget;

            @Override public void onTextChanged(CharSequence s, int start, int before, int count) {
                int target = destination(s, date);
                // Don't redirect an in-flight tap. Recommitting the same date
                // through the IME is harmless and should not require a second tap.
                if (target != lastTarget) {
                    field.pressed = KeyEvent.KEYCODE_UNKNOWN;
                    go.cancelPendingInputEvents();
                    go.setPressed(false);
                    lastTarget = target;
                    if (date) showParsedDate(title.label(), go, target);
                }
                go.setEnabled(target > 0);
                if (field.getError() != null) field.setError(null);
            }

            boolean confirm() {
                field.pressed = KeyEvent.KEYCODE_UNKNOWN;
                if (!session.accepts(dialog) || !field.isEnabled() || !field.isShown()) return false;
                if (go.isEnabled()) return go.performClick();
                field.setError(getString(date ? R.string.ModDateInvalid : R.string.ModMessageNumberInvalid));
                return true;
            }

            @Override public boolean onKey(View v, int key, KeyEvent event) {
                if (key != KeyEvent.KEYCODE_ENTER && key != KeyEvent.KEYCODE_NUMPAD_ENTER) return false;
                if (event.getAction() == KeyEvent.ACTION_DOWN && event.getRepeatCount() == 0) {
                    field.pressed = event.hasNoModifiers() && !event.isCanceled() && field.hasFocus()
                            && session.accepts(dialog) ? key : KeyEvent.KEYCODE_UNKNOWN;
                    device = event.getDeviceId();
                    time = event.getDownTime();
                } else if (event.getAction() == KeyEvent.ACTION_UP && key == field.pressed
                        && device == event.getDeviceId() && time == event.getDownTime()) {
                    field.pressed = KeyEvent.KEYCODE_UNKNOWN;
                    if (field.hasFocus() && event.hasNoModifiers() && !event.isCanceled()) confirm();
                }
                return true;
            }
        }
        Submit submit = new Submit();
        field.addTextChangedListener(submit);
        field.setOnKeyListener(submit);
        field.setOnFocusChangeListener((v, focused) -> field.pressed = KeyEvent.KEYCODE_UNKNOWN);
        field.setOnEditorActionListener((v, action, event) ->
                event != null ? submit.onKey(v, event.getKeyCode(), event)
                        : action == EditorInfo.IME_ACTION_GO && submit.confirm());
        field.requestFocus();
        field.post(() -> {
            if (session.accepts(dialog)) AndroidUtilities.showKeyboard(field);
        });
    }
}
