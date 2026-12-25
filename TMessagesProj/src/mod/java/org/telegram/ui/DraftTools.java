package org.telegram.ui;

import static org.telegram.messenger.AndroidUtilities.dp;
import static org.telegram.messenger.LocaleController.getString;

import android.app.Activity;
import android.content.Context;
import android.content.res.ColorStateList;
import android.content.res.Configuration;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.os.SystemClock;
import android.text.Editable;
import android.text.InputFilter;
import android.text.InputType;
import android.text.Layout;
import android.text.Spannable;
import android.text.SpannableString;
import android.text.Spanned;
import android.text.TextUtils;
import android.text.style.BackgroundColorSpan;
import android.text.style.CharacterStyle;
import android.text.style.ForegroundColorSpan;
import android.text.style.ParagraphStyle;
import android.text.style.SuggestionSpan;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewParent;
import android.view.inputmethod.BaseInputConnection;
import android.view.inputmethod.EditorInfo;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Space;
import android.widget.TextView;
import android.widget.Toast;

import androidx.core.graphics.ColorUtils;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.Emoji;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.R;
import org.telegram.messenger.UserConfig;
import org.telegram.messenger.forkgram.CustomUiConfig;
import org.telegram.messenger.utils.TextWatcherImpl;
import org.telegram.ui.ActionBar.AlertDialog;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Components.Bulletin;
import org.telegram.ui.Components.BulletinFactory;
import org.telegram.ui.Components.ChatActivityEnterView;
import org.telegram.ui.Components.CustomUiDrawHelper;
import org.telegram.ui.Components.DialogCapturePolicy;
import org.telegram.ui.Components.LayoutHelper;

import java.util.List;
import java.util.Locale;

/** Local, preview-only transformations until Apply. Leave structured drafts to the rich editor. */
final class DraftTools {
    private DraftTools() {}

    private record Draft(ChatActivityEnterView composer, EditText editor, int account, long owner, long dialogId, long topicId,
                         Revision revision, MessageTextTools.TextSelection selection) {
        String text() {
            return revision.text;
        }

        boolean sameEditor(Draft now) {
            return now != null && composer == now.composer && editor == now.editor && account == now.account
                    && owner == now.owner && dialogId == now.dialogId && topicId == now.topicId;
        }

        boolean matches(Draft now) {
            return !revision.changed && sameEditor(now) && text().equals(now.text());
        }

        boolean hasOriginalSelection() {
            return editor.getSelectionStart() == selection.start() && editor.getSelectionEnd() == selection.end();
        }
    }

    /** A send or edit invalidates every open step, even if the same text is typed again. */
    private static final class Revision implements TextWatcherImpl, View.OnAttachStateChangeListener {
        private final String text;
        private boolean changed;
        private int dialogs;

        Revision(String text) {
            this.text = text;
        }

        @Override public void onTextChanged(CharSequence value, int start, int before, int count) {
            if (!changed && !text.contentEquals(value)) changed = true;
        }

        void open(EditText field) {
            if (dialogs++ == 0) {
                field.addTextChangedListener(this);
                field.addOnAttachStateChangeListener(this);
            }
        }

        @Override public void onViewAttachedToWindow(View view) {}
        @Override public void onViewDetachedFromWindow(View view) {
            changed = true;
            close((EditText) view);
        }

        void close(EditText field) {
            // A dismissal can happen inside a different TextWatcher, or while opening the next step.
            AndroidUtilities.runOnUIThread(() -> {
                if (dialogs == 0) return;
                dialogs--;
                if (changed || dialogs == 0) {
                    dialogs = 0;
                    field.removeTextChangedListener(this);
                    field.removeOnAttachStateChangeListener(this);
                }
            });
        }
    }

    private record FieldState(String text, MessageTextTools.TextSelection selection) {
        static FieldState capture(EditText field) {
            String text = field.getText().toString();
            return new FieldState(text, MessageTextTools.TextSelection.capture(text, field.getSelectionStart(), field.getSelectionEnd()));
        }

        void restoreSelection(EditText field) {
            field.setSelection(selection.start(), selection.end());
        }
    }
    private record ReplacementInput(FieldState find, FieldState replace, boolean editingReplacement,
                                    boolean firstOnly, boolean selectionOnly) {}

    /** A search has a form to return to. A direct tool may instead offer a second, selection-only result. */
    private record DraftPreview(String whole, MessageTextTools.Replacement edit, ReplacementInput form, boolean scoped) {
        static DraftPreview tool(Draft draft, String result, MessageTextTools.DraftOperation operation, Locale locale) {
            MessageTextTools.TextSelection range = draft.selection();
            int length = Math.abs(range.start() - range.end());
            if (length > 0 && length < draft.text().length() && draft.hasOriginalSelection()) {
                MessageTextTools.Replacement part = operation.inSelection(draft.text(), range, locale);
                if (part.status() == MessageTextTools.ReplacementStatus.READY) {
                    return new DraftPreview(result, part, null, false);
                }
            }
            return new DraftPreview(result, null, null, false);
        }

        boolean canToggle() {
            return form == null && edit != null && !whole.equals(edit.text());
        }

        MessageTextTools.TextSelection selectionForApply(Draft draft) {
            if (form != null || scoped) return edit.selection();
            // If only the selected fragment changes, keep it selected without offering
            // two identical previews. Never revive a range the user has since moved.
            return edit != null && !canToggle() && draft.hasOriginalSelection() ? edit.selection() : null;
        }

        DraftPreview toggle() {
            return new DraftPreview(whole, edit, null, !scoped);
        }
    }

    private static Activity activeActivity(ChatActivity host) {
        // The previous screen resumes before the outgoing chat finishes its animation.
        if (host == null || host.isFinished || host.isPaused() || host.isRemovingFromStack()) return null;
        Activity activity = host.getParentActivity();
        return activity == null || activity.isFinishing() || activity.isDestroyed() ? null : activity;
    }

    private static Draft draft(ChatActivity host) {
        if (activeActivity(host) == null || !host.canNavigateHistory()) return null;
        ChatActivityEnterView composer = host.getChatActivityEnterView();
        EditText field = composer == null ? null : composer.getEditField();
        if (field == null || composer.isEditingMessage()
                || composer.isRichDraftActive() || composer.hasAudioToSend() || composer.isRecordingAudioVideo()) return null;
        CharSequence value = composer.getFieldText();
        if (TextUtils.isEmpty(value)) return null;
        if (value instanceof Spanned spans) {
            for (CharacterStyle span : spans.getSpans(0, value.length(), CharacterStyle.class)) {
                if (!(span instanceof Emoji.EmojiSpan || span instanceof SuggestionSpan)) return null;
            }
            if (spans.getSpans(0, value.length(), ParagraphStyle.class).length > 0) return null;
        }
        int account = host.getCurrentAccount();
        return new Draft(composer, field, account, UserConfig.getInstance(account).getClientUserId(),
                host.getDialogId(), host.getTopicId(), new Revision(value.toString()),
                MessageTextTools.TextSelection.capture(value, field.getSelectionStart(), field.getSelectionEnd()));
    }

    private static AlertDialog.Builder draftDialog(ChatActivity host, Draft draft) {
        return new AlertDialog.Builder(host.getParentActivity(), host.getResourceProvider())
                .setOnPreDismissListener(d -> draft.revision().close(draft.editor()));
    }

    private static boolean showDialog(ChatActivity host, Draft draft, AlertDialog dialog) {
        DialogCapturePolicy.inherit(dialog, host.getParentActivity());
        if (host.showDialog(dialog) == null) return false;
        draft.revision().open(draft.editor());
        return true;
    }

    private static boolean current(ChatActivity host, Draft expected, boolean requireSelection) {
        if (expected.matches(draft(host)) && (!requireSelection || expected.hasOriginalSelection())) return true;
        notifyChanged(host);
        return false;
    }

    private static void notifyChanged(ChatActivity host) {
        Activity activity = activeActivity(host);
        if (activity != null) {
            Toast.makeText(activity, getString(R.string.ModDraftChanged), Toast.LENGTH_SHORT).show();
        }
    }

    private static boolean writable(ChatActivity host, EditText field) {
        if (activeActivity(host) == null
                || !field.isAttachedToWindow() || !field.isShown() || !field.isEnabled()) return false;
        Spannable text = field.getText();
        if (text == null || BaseInputConnection.getComposingSpanStart(text) >= 0) return false;
        // Custom input methods can mark their own spans without BaseInputConnection's marker.
        for (Object span : text.getSpans(0, text.length(), Object.class)) {
            if ((text.getSpanFlags(span) & Spanned.SPAN_COMPOSING) != 0) return false;
        }
        return true;
    }

    private static String actionLabel(int upstream, int bundled, String englishDefault) {
        String label = getString(upstream);
        // Keep downloaded translations, but use our bundled one when the base app falls back to English.
        return englishDefault.equals(label) ? getString(bundled) : label;
    }

    private static String cancelLabel() {
        return actionLabel(R.string.Cancel, R.string.ModDraftCancel, "Cancel");
    }

    private static void describeAction(AlertDialog dialog, int button, String fullLabel) {
        View action = dialog.getButton(button);
        if (action != null) action.setContentDescription(fullLabel);
    }

    // Telegram can resize the existing horizontal button row after rotation without
    // re-creating this dialog. Keep the form and the IME alive; only fit its actions.
    private static void fitResizedActions(AlertDialog dialog, int shortPrimary, int shortOther) {
        if (!(dialog.getButton(AlertDialog.BUTTON_POSITIVE) instanceof TextView primary)
                || !(primary.getParent() instanceof FrameLayout row)
                || !(dialog.getButton(AlertDialog.BUTTON_NEGATIVE) instanceof TextView cancel)
                || !(dialog.getButton(AlertDialog.BUTTON_NEUTRAL) instanceof TextView other)) return;
        CharSequence regular = primary.getText(), secondary = other.getText();
        String compact = getString(shortPrimary);
        int spacing = row.getPaddingLeft() + row.getPaddingRight() + 2 * dp(8);
        int fixed = spacing + actionWidth(cancel, cancel.getText()) + actionWidth(other, secondary);
        int normalWidth = fixed + actionWidth(primary, regular);
        int compactWidth = fixed + actionWidth(primary, compact);
        row.addOnLayoutChangeListener((view, left, top, right, bottom, oldLeft, oldTop, oldRight, oldBottom) -> {
            int width = right - left;
            if (width <= 0 || width == oldRight - oldLeft) return;
            view.post(() -> {
                if (!dialog.isShowing() || row.getWidth() != width) return;
                boolean small = width < normalWidth;
                caption(primary, small ? compact : regular);
                if (shortOther != 0) {
                    caption(other, small ? getString(shortOther) : secondary);
                } else if (width < compactWidth) {
                    // The stock row also counts hidden children when measuring Cancel.
                    if (other.getParent() == row) row.removeView(other);
                } else if (other.getParent() == null) {
                    row.addView(other);
                }
            });
        });
    }

    private static void caption(TextView button, CharSequence label) {
        if (TextUtils.equals(button.getText(), label)) return;
        if (TextUtils.isEmpty(button.getContentDescription())) button.setContentDescription(button.getText());
        button.setText(label);
    }

    private static int actionWidth(TextView button, CharSequence label) {
        return Math.max(button.getMinWidth(), (int) Math.ceil(button.getPaint().measureText(label.toString()))
                + button.getPaddingLeft() + button.getPaddingRight());
    }

    static boolean available(ChatActivity host) {
        return draft(host) != null;
    }

    static void show(ChatActivity host) {
        Draft draft = draft(host);
        if (draft == null) return;
        String source = draft.text();
        Locale locale = Locale.getDefault();
        MessageTextTools.DraftOperation[] operations = MessageTextTools.DraftOperation.values();
        String[] labels = new String[operations.length + 1];
        int[] icons = new int[operations.length + 1];
        labels[0] = getString(R.string.ModDraftFindReplace);
        icons[0] = R.drawable.msg_search;
        String[] results = new String[operations.length];
        for (int i = 0; i < operations.length; i++) {
            results[i] = operations[i].apply(source, locale);
            if (source.equals(results[i]) || MessageTextTools.isBlankDraft(results[i])) continue;
            labels[i + 1] = getString(switch (operations[i]) {
                case TO_RU -> R.string.ModDraftToRu;
                case TO_EN -> R.string.ModDraftToEn;
                case UPPER -> R.string.ModDraftUpper;
                case LOWER -> R.string.ModDraftLower;
                case SPACES -> R.string.ModDraftSpaces;
                case JOIN_LINES -> R.string.ModDraftJoinLines;
                case BLANK_LINES -> R.string.ModDraftBlankLines;
            });
            icons[i + 1] = switch (operations[i]) {
                case TO_RU, TO_EN -> R.drawable.msg_translate;
                case UPPER, LOWER -> R.drawable.msg_text_outlined;
                case SPACES, BLANK_LINES -> R.drawable.msg_clear;
                case JOIN_LINES -> R.drawable.msg_list;
            };
        }
        CompactDialogHeading title = CompactDialogHeading.forHost(host, R.string.ModDraftTools);
        String stats = LocaleController.formatString(R.string.ModMsgStats,
                MessageTextTools.characters(source), MessageTextTools.words(source));
        AlertDialog choices = title.header(draftDialog(host, draft), stats)
                .setItems(labels, icons, (d, index) -> {
                    if (!(d instanceof AlertDialog menu) || !menu.isShowing()) return;
                    if (index == 0) findAndReplace(host, draft, null);
                    else preview(host, draft, DraftPreview.tool(draft, results[index - 1], operations[index - 1], locale));
                })
                .setNegativeButton(cancelLabel(), null).create();
        if (showDialog(host, draft, choices)) title.afterShow(choices);
    }

    private static void findAndReplace(ChatActivity host, Draft draft, ReplacementInput previous) {
        if (!current(host, draft, previous != null && previous.selectionOnly())) return;
        if (draft.text().length() > MessageTextTools.DRAFT_REPLACEMENT_LIMIT) {
            Toast.makeText(host.getParentActivity(), getString(R.string.ModDraftReplaceTooLong), Toast.LENGTH_SHORT).show();
            return;
        }
        LinearLayout form = new LinearLayout(host.getParentActivity());
        form.setOrientation(LinearLayout.VERTICAL);
        form.setLayoutDirection(LocaleController.isRTL ? View.LAYOUT_DIRECTION_RTL : View.LAYOUT_DIRECTION_LTR);
        form.setPadding(dp(24), dp(4), dp(24), dp(12));
        String fragment = draft.hasOriginalSelection() ? MessageTextTools.selectedFragment(draft.text(), draft.selection()) : null;
        Button useSelection = fragment != null && !MessageTextTools.isBlankDraft(fragment)
                ? textAction(host, R.string.ModDraftUseSelection) : null;
        EditText find = addReplacementField(host, form, R.string.ModDraftFind, previous == null ? "" : previous.find().text(), useSelection);
        EditText replace = addReplacementField(host, form, R.string.ModDraftReplaceWith, previous == null ? "" : previous.replace().text(), null);
        boolean[] editingReplacement = {previous != null && previous.editingReplacement()};
        EditText active = editingReplacement[0] ? replace : find;

        TextView error = new TextView(form.getContext());
        int errorSurface = opaqueDialogSurface(host);
        boolean errorDark = ColorUtils.calculateLuminance(errorSurface) < 0.45;
        int rawError = host.getThemedColor(Theme.key_text_RedRegular);
        int errorFill = ColorUtils.setAlphaComponent(rawError, errorDark ? 30 : 18);
        GradientDrawable errorChip = new GradientDrawable();
        errorChip.setCornerRadius(dp(10));
        errorChip.setColor(errorFill);
        errorChip.setStroke(Math.max(1, dp(0.75f)), ColorUtils.setAlphaComponent(rawError, errorDark ? 86 : 62));
        error.setBackground(errorChip);
        error.setPadding(dp(10), dp(6), dp(10), dp(6));
        error.setTextColor(CustomUiDrawHelper.readableText(rawError, ColorUtils.compositeColors(errorFill, errorSurface)));
        error.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        error.setVisibility(View.GONE);
        form.addView(error, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 0, 0, 4));

        CheckBox firstOnly = addOption(host, form, error, R.string.ModDraftReplaceFirstOnly, previous != null && previous.firstOnly());
        CheckBox selectionOnly = fragment != null ? addOption(host, form, error, R.string.ModDraftReplaceSelectionOnly,
                previous != null && previous.selectionOnly()) : null;

        int width = form.getResources().getConfiguration().screenWidthDp;
        boolean narrow = width < 368;
        String cancel = cancelLabel();
        String previewLabel = getString(narrow ? R.string.ModDraftPreviewShort : R.string.ModDraftShowPreview);
        String swap = swapLabel(width, previewLabel, cancel);
        CompactDialogHeading title = CompactDialogHeading.forHost(host, R.string.ModDraftFindReplace);
        AlertDialog dialog = title.header(draftDialog(host, draft), getString(R.string.ModDraftReplaceHint))
                .setView(form)
                .setNegativeButton(cancel, (d, i) -> d.cancel())
                .setNeutralButton(swap, (d, i) -> {
                    if (!d.isShowing() || d.isDismissed() || host.getVisibleDialog() != d
                            || d.getButton(AlertDialog.BUTTON_NEUTRAL) == null || !canSwap(find, replace)
                            || !writable(host, find) || !writable(host, replace)
                            || !current(host, draft, selectionOnly != null && selectionOnly.isChecked())) return;
                    FieldState query = FieldState.capture(find);
                    FieldState replacement = FieldState.capture(replace);
                    find.setText(replacement.text());
                    replace.setText(query.text());
                    replacement.restoreSelection(find);
                    query.restoreSelection(replace);
                })
                .setPositiveButton(previewLabel, (d, i) -> {
                    if (!d.isShowing()) return;
                    boolean scoped = selectionOnly != null && selectionOnly.isChecked();
                    if (!current(host, draft, scoped)) {
                        d.dismiss();
                        return;
                    }
                    if (Math.max(find.length(), replace.length()) > MessageTextTools.DRAFT_REPLACEMENT_LIMIT) {
                        showReplacementError(error, R.string.ModDraftReplaceTooLong);
                        return;
                    }
                    boolean replaceFocused = replace.isFocused() || (!find.isFocused() && editingReplacement[0]);
                    ReplacementInput input = new ReplacementInput(FieldState.capture(find), FieldState.capture(replace),
                            replaceFocused, firstOnly.isChecked(), scoped);
                    String needle = input.find().text(), substitute = input.replace().text();
                    MessageTextTools.Replacement result = scoped
                            ? MessageTextTools.replaceInSelection(draft.text(), needle, substitute, draft.selection(), input.firstOnly())
                            : MessageTextTools.replaceLiteral(draft.text(), needle, substitute, draft.selection(), input.firstOnly());
                    int errorId = switch (result.status()) {
                        case READY -> 0;
                        case EMPTY_QUERY -> R.string.ModDraftReplaceEmptyQuery;
                        case NO_MATCH -> scoped ? R.string.ModDraftReplaceSelectionNoMatch : R.string.ModDraftReplaceNoMatch;
                        case NO_CHANGE -> R.string.ModDraftReplaceNoChange;
                        case EMPTY_RESULT -> R.string.ModDraftReplaceEmptyResult;
                        case TOO_LONG -> R.string.ModDraftReplaceTooLong;
                        case INVALID_TEXT -> R.string.ModDraftReplaceInvalidText;
                        case UNSAFE_SELECTION -> R.string.ModDraftReplacePartialCharacter;
                    };
                    if (errorId != 0) {
                        showReplacementError(error, errorId);
                        return;
                    }
                    AndroidUtilities.hideKeyboard(find);
                    preview(host, draft, new DraftPreview(result.text(), result, input, scoped));
                }).create();
        long[] inputRevision = {0};
        guardInput(find, dialog, error, inputRevision);
        guardInput(replace, dialog, error, inputRevision);
        if (useSelection != null) {
            useSelection.setEnabled(find.length() == 0);
            find.addTextChangedListener(new TextWatcherImpl() {
                @Override public void onTextChanged(CharSequence value, int start, int before, int count) {
                    if (useSelection.isEnabled() && value.length() != 0) cancelPress(useSelection);
                    useSelection.setEnabled(value.length() == 0);
                }
            });
            useSelection.setOnClickListener(v -> {
                if (!dialog.isShowing() || find.length() != 0 || !current(host, draft, true) || !writable(host, find)) return;
                CustomUiDrawHelper.performHaptic(v, false);
                find.setText(fragment);
                find.setSelection(find.length());
            });
            ModActionKeys.bind(useSelection);
        }
        dialog.setDismissDialogByButtons(false);
        dialog.setFocusable(true);
        if (!showDialog(host, draft, dialog)) return;
        title.afterShow(dialog);
        if (narrow) describeAction(dialog, AlertDialog.BUTTON_POSITIVE, getString(R.string.ModDraftShowPreview));
        if (swap != null) {
            View button = dialog.getButton(AlertDialog.BUTTON_NEUTRAL);
            if (button != null) {
                String hint = getString(R.string.ModDraftSwapHint);
                button.setContentDescription(hint);
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) button.setTooltipText(hint);
                button.setEnabled(canSwap(find, replace));
                TextWatcherImpl update = new TextWatcherImpl() {
                    @Override public void afterTextChanged(Editable editable) {
                        button.setEnabled(canSwap(find, replace));
                    }
                };
                find.addTextChangedListener(update);
                replace.addTextChangedListener(update);
                fitResizedActions(dialog, R.string.ModDraftPreviewShort, 0);
            }
        }
        // Multiline Enter belongs to the field. Only a complete Ctrl+Enter in the
        // same editor and revision may open the existing, non-writing preview.
        class PreviewKeys implements View.OnFocusChangeListener, View.OnKeyListener {
            int pressed = KeyEvent.KEYCODE_UNKNOWN;
            int device;
            long time, version;

            @Override public void onFocusChange(View view, boolean focused) {
                pressed = KeyEvent.KEYCODE_UNKNOWN;
                if (focused) editingReplacement[0] = view == replace;
            }

            void scopeChanged() {
                pressed = KeyEvent.KEYCODE_UNKNOWN;
                cancelPress(dialog.getButton(AlertDialog.BUTTON_POSITIVE));
            }

            boolean ready(View view) {
                return view.isFocused() && dialog.isShowing() && !dialog.isDismissed()
                        && host.getVisibleDialog() == dialog && writable(host, find) && writable(host, replace);
            }

            @Override public boolean onKey(View view, int key, KeyEvent event) {
                if (key != KeyEvent.KEYCODE_ENTER && key != KeyEvent.KEYCODE_NUMPAD_ENTER) return false;
                boolean ctrl = event.hasModifiers(KeyEvent.META_CTRL_ON);
                if (event.getAction() == KeyEvent.ACTION_DOWN && event.getRepeatCount() == 0) {
                    pressed = ctrl && !event.isCanceled() && ready(view) ? key : KeyEvent.KEYCODE_UNKNOWN;
                    device = event.getDeviceId();
                    time = event.getDownTime();
                    version = inputRevision[0];
                } else if (event.getAction() == KeyEvent.ACTION_UP && pressed != KeyEvent.KEYCODE_UNKNOWN) {
                    boolean matches = pressed == key && device == event.getDeviceId() && time == event.getDownTime();
                    pressed = KeyEvent.KEYCODE_UNKNOWN;
                    if (matches && ctrl && !event.isCanceled() && version == inputRevision[0] && ready(view)) {
                        dialog.getButton(AlertDialog.BUTTON_POSITIVE).performClick();
                    }
                    return true;
                }
                return ctrl || pressed == key;
            }
        }
        PreviewKeys keys = new PreviewKeys();
        find.setOnFocusChangeListener(keys);
        replace.setOnFocusChangeListener(keys);
        find.setOnKeyListener(keys);
        replace.setOnKeyListener(keys);
        firstOnly.setOnCheckedChangeListener((button, checked) -> keys.scopeChanged());
        if (selectionOnly != null) {
            selectionOnly.setOnCheckedChangeListener((button, checked) -> keys.scopeChanged());
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O
                && form.getResources().getConfiguration().keyboard == Configuration.KEYBOARD_QWERTY) {
            View positive = dialog.getButton(AlertDialog.BUTTON_POSITIVE);
            if (positive != null) {
                positive.setTooltipText(getString(R.string.ModDraftShowPreview) + " (Ctrl+Enter)");
            }
        }
        boolean screenReader = AndroidUtilities.isAccessibilityScreenReaderEnabled();
        if (!screenReader) active.requestFocus();
        if (previous != null) {
            previous.find().restoreSelection(find);
            previous.replace().restoreSelection(replace);
        }
        if (screenReader) return;
        active.post(() -> {
            if (dialog.isShowing() && active.isFocused() && draft.matches(draft(host))) {
                AndroidUtilities.showKeyboard(active);
            }
        });
    }

    private static void cancelPress(View action) {
        if (action == null) return;
        // A pending tap and a still-held hardware key are independent on Android 6–7.
        action.cancelPendingInputEvents();
        action.setPressed(false);
    }

    private static void guardInput(EditText field, AlertDialog dialog, TextView error, long[] revision) {
        InputFilter limit = (source, start, end, dest, dstart, dend) -> {
            int incoming = end - start;
            int retained = dest.length() - (dend - dstart);
            // setText supplies an empty destination, even when replacing a nonempty field.
            boolean assigning = dest.length() == 0 && field.length() != 0;
            CharSequence old = assigning ? field.getText() : dest;
            int replaced = assigning ? old.length() : dend - dstart;
            // An unchanged IME commit must not cancel an action or clear a pending error.
            if (incoming == replaced && TextUtils.regionMatches(source, start, old, dstart, incoming)) return null;
            long edit = ++revision[0];
            cancelPress(dialog.getButton(AlertDialog.BUTTON_POSITIVE));
            cancelPress(dialog.getButton(AlertDialog.BUTTON_NEUTRAL));
            if (incoming == 0 || incoming <= MessageTextTools.DRAFT_REPLACEMENT_LIMIT - retained) {
                error.setVisibility(View.GONE);
                return null;
            }
            // Reject the whole oversized edit instead of silently turning it into another query.
            error.post(() -> {
                if (dialog.isShowing() && !dialog.isDismissed() && revision[0] == edit) {
                    showReplacementError(error, R.string.ModDraftReplaceTooLong);
                }
            });
            return assigning ? old.toString() : dest.subSequence(dstart, dend);
        };
        field.setFilters(new InputFilter[]{limit});
    }

    private static boolean canSwap(EditText find, EditText replace) {
        return find.length() > 0 && replace.length() > 0 && !TextUtils.equals(find.getText(), replace.getText());
    }

    /** The optional action must never force Preview/Cancel onto a second row. */
    private static String swapLabel(int widthDp, String preview, String cancel) {
        // Match Telegram's phone width cap, edge padding and two inter-button gaps.
        int screen = Math.min(AndroidUtilities.displaySize.x, dp(widthDp));
        int room = Math.min(dp(356), screen - dp(48)) - 4 * dp(8);
        Paint paint = new Paint();
        paint.setTextSize(dp(16));
        paint.setTypeface(AndroidUtilities.bold());
        room -= actionWidth(paint, preview) + actionWidth(paint, cancel);
        if (room < dp(64)) return null;
        String full = getString(R.string.ModDraftSwap);
        if (actionWidth(paint, full) <= room) return full;
        return paint.hasGlyph("⇄") && actionWidth(paint, "⇄") <= room ? "⇄" : null;
    }

    private static int actionWidth(Paint paint, String label) {
        // Include the larger horizontal padding of the mod's custom button styles.
        return Math.max(dp(64), (int) Math.ceil(paint.measureText(label)) + 2 * dp(14));
    }

    private static int opaqueDialogSurface(ChatActivity host) {
        int bg = host.getThemedColor(Theme.key_dialogBackground);
        if (Color.alpha(bg) == 255) return bg;
        int fallback = ColorUtils.setAlphaComponent(host.getThemedColor(Theme.key_windowBackgroundWhite), 255);
        return Color.alpha(bg) > 0 ? ColorUtils.compositeColors(bg, fallback) : fallback;
    }

    private static int fieldAccent(ChatActivity host, int surface) {
        return CustomUiDrawHelper.ensureContrast(
                CustomUiConfig.getEffectiveAccent(host.getThemedColor(Theme.key_dialogInputFieldActivated)), surface, 3.0);
    }

    private static void showReplacementError(TextView error, int message) {
        boolean newlyShown = error.getVisibility() != View.VISIBLE;
        error.setVisibility(View.VISIBLE);
        error.setText(getString(message));
        if (newlyShown) CustomUiDrawHelper.performHaptic(error, false);
        // Scroll after layout and focus handling, which can move the input's ScrollView first.
        AndroidUtilities.doOnPreDraw(error, () -> error.post(() -> {
            if (error.isShown()) error.requestRectangleOnScreen(new Rect(0, 0, error.getWidth(), error.getHeight()), true);
        }));
    }

    private static CheckBox addOption(ChatActivity host, LinearLayout form, TextView error, int labelId, boolean checked) {
        int surface = opaqueDialogSurface(host);
        int accent = fieldAccent(host, surface);
        CheckBox option = new CheckBox(form.getContext());
        option.setText(getString(labelId));
        option.setTextColor(CustomUiDrawHelper.readableText(host.getThemedColor(Theme.key_dialogTextBlack), surface));
        option.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
        option.setSingleLine(false);
        option.setMinimumHeight(dp(48));
        option.setSaveEnabled(false);
        option.setButtonTintList(new ColorStateList(
                new int[][]{{android.R.attr.state_checked}, {}},
                new int[]{accent, CustomUiDrawHelper.ensureContrast(host.getThemedColor(Theme.key_dialogTextGray), surface, 3.0)}));
        option.setChecked(checked);
        option.setOnClickListener(view -> error.setVisibility(View.GONE));
        ModActionKeys.bind(option);
        form.addView(option, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));
        return option;
    }

    private static Button textAction(ChatActivity host, int text) {
        Button button = new Button(host.getParentActivity(), null, android.R.attr.borderlessButtonStyle) {
            @Override
            public void setPressed(boolean pressed) {
                super.setPressed(pressed);
                CustomUiDrawHelper.applyPressBounce(this, pressed);
            }
        };
        button.setText(getString(text));
        button.setSaveEnabled(false);
        button.setAllCaps(false);
        button.setSingleLine(false);
        button.setMinimumHeight(dp(48));
        button.setPadding(dp(4), 0, dp(4), 0);
        int surface = opaqueDialogSurface(host);
        int ink = CustomUiDrawHelper.readableText(
                CustomUiConfig.getEffectiveAccent(host.getThemedColor(Theme.key_dialogInputFieldActivated)), surface);
        button.setTextColor(new ColorStateList(new int[][]{{android.R.attr.state_enabled}, {}},
                new int[]{ink, host.getThemedColor(Theme.key_dialogTextGray)}));
        return button;
    }

    private static EditText addReplacementField(ChatActivity host, LinearLayout form, int labelId, String value, Button action) {
        Context context = form.getContext();
        int surface = opaqueDialogSurface(host);
        int accent = fieldAccent(host, surface);
        EditText field = new EditText(context);
        field.setId(View.generateViewId());
        field.setSaveEnabled(false);
        field.setTextColor(CustomUiDrawHelper.readableText(host.getThemedColor(Theme.key_dialogTextBlack), surface));
        field.setBackgroundTintList(new ColorStateList(
                new int[][]{{android.R.attr.state_focused}, {}},
                new int[]{accent, host.getThemedColor(Theme.key_dialogInputField)}));
        field.setHighlightColor(ColorUtils.setAlphaComponent(accent, 72));
        field.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
        field.setTextDirection(View.TEXT_DIRECTION_FIRST_STRONG);
        field.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        // Ask landscape keyboards to keep both fields and the preview action visible.
        int options = EditorInfo.IME_FLAG_NO_FULLSCREEN | EditorInfo.IME_FLAG_NO_EXTRACT_UI;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            field.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO);
            options |= EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING;
        }
        field.setImeOptions(options);
        field.setMaxLines(3);
        field.setMinimumHeight(dp(48));
        field.setText(value);

        TextView label = new TextView(context);
        label.setText(getString(labelId));
        label.setTextColor(CustomUiDrawHelper.readableText(host.getThemedColor(Theme.key_dialogTextGray), surface));
        label.setLabelFor(field.getId());
        if (action == null) {
            form.addView(label, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));
        } else {
            Configuration size = form.getResources().getConfiguration();
            if (size.screenHeightDp < 248 && size.screenWidthDp < 384) {
                // In a short split window, two wrapped lines can be taller than the entire scroll area.
                label.setTextSize(TypedValue.COMPLEX_UNIT_PX, Math.min(label.getTextSize(), dp(18)));
                action.setTextSize(TypedValue.COMPLEX_UNIT_PX, Math.min(action.getTextSize(), dp(18)));
            }
            LinearLayout row = new LinearLayout(context);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.addView(label, LayoutHelper.createLinear(0, LayoutHelper.WRAP_CONTENT, 1f));
            row.addView(action, LayoutHelper.createLinear(0, LayoutHelper.WRAP_CONTENT, 2f));
            form.addView(row, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));
        }
        form.addView(field, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 0, 0, 8));
        return field;
    }

    private static CharSequence previewText(ChatActivity host, String result, MessageTextTools.Replacement replacement) {
        if (replacement == null || replacement.insertedRanges().isEmpty()) return result;
        int surface = opaqueDialogSurface(host);
        boolean dark = ColorUtils.calculateLuminance(surface) < 0.45;
        int text = host.getThemedColor(Theme.key_dialogTextBlack);
        int accent = CustomUiConfig.getEffectiveAccent(host.getThemedColor(Theme.key_dialogInputFieldActivated));
        int fillAlpha = dark ? 68 : 60;
        int fill = ColorUtils.compositeColors(ColorUtils.setAlphaComponent(accent, fillAlpha), surface);
        if (ColorUtils.calculateContrast(fill, surface) < 1.22) {
            int fallback = CustomUiDrawHelper.contrastText(surface);
            fill = ColorUtils.compositeColors(ColorUtils.setAlphaComponent(fallback, fillAlpha), surface);
        }
        int ink = CustomUiDrawHelper.readableText(text, fill);
        // Never pass these display-only spans to the composer or its undo action.
        SpannableString display = new SpannableString(result);
        for (MessageTextTools.TextSelection range : replacement.insertedRanges()) {
            display.setSpan(new BackgroundColorSpan(fill), range.start(), range.end(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            display.setSpan(new ForegroundColorSpan(ink), range.start(), range.end(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        }
        return display;
    }

    private static void revealFirstChange(AlertDialog dialog, int offset) {
        TextView message = dialog.getMessageTextView();
        if (message == null || AndroidUtilities.isAccessibilityScreenReaderEnabled()) return;
        // Once, before drawing. Don't request focus or override a user's own scrolling.
        AndroidUtilities.doOnPreDraw(message, () -> {
            Layout lines = message.getLayout();
            if (!dialog.isShowing() || dialog.isDismissed() || !message.isShown()
                    || lines == null || offset >= lines.getText().length()) return;
            Rect viewport = new Rect();
            if (!message.getLocalVisibleRect(viewport) || viewport.top > 0) return;
            int row = lines.getLineForOffset(offset);
            int top = message.getTotalPaddingTop() + lines.getLineTop(row);
            int bottom = message.getTotalPaddingTop() + lines.getLineBottom(row);
            if (bottom <= viewport.bottom) return;
            int context = viewport.height() >= 4 * (bottom - top) ? bottom - top : 0;
            message.requestRectangleOnScreen(new Rect(0, top, message.getWidth(), Math.min(message.getHeight(), bottom + context)), true);
        });
    }

    private static ScrollView scrollParent(View child) {
        ViewParent parent = child.getParent();
        while (parent != null && !(parent instanceof ScrollView)) parent = parent.getParent();
        return parent instanceof ScrollView scroll ? scroll : null;
    }

    // Rotation changes the wrapping, so the same scrollY can point at a different
    // paragraph. Remember the top character, never a copy of the message.
    private static void keepPreviewPosition(AlertDialog dialog) {
        TextView message = dialog.getMessageTextView();
        if (message == null || AndroidUtilities.isAccessibilityScreenReaderEnabled()) return;
        ScrollView scroll = scrollParent(message);
        if (scroll == null) return;
        class Anchor {
            final Rect visible = new Rect();
            int offset;
            boolean pending;

            void remember() {
                Layout lines = message.getLayout();
                if (pending || lines == null || !message.getLocalVisibleRect(visible)) return;
                int y = Math.max(0, visible.top - message.getTotalPaddingTop());
                offset = lines.getLineStart(lines.getLineForVertical(y));
            }

            void reflow() {
                if (pending || offset == 0) return;
                pending = true;
                AndroidUtilities.doOnPreDraw(message, () -> {
                    Layout lines = message.getLayout();
                    if (dialog.isShowing() && !dialog.isDismissed() && !AndroidUtilities.isAccessibilityScreenReaderEnabled()
                            && lines != null && message.getLocalVisibleRect(visible)) {
                        int top = message.getTotalPaddingTop() + lines.getLineTop(lines.getLineForOffset(offset));
                        scroll.scrollBy(0, top - visible.top);
                    }
                    pending = false;
                });
            }
        }
        Anchor anchor = new Anchor();
        scroll.setOnScrollChangeListener((v, x, y, oldX, oldY) -> anchor.remember());
        message.addOnLayoutChangeListener((v, l, t, r, b, oldL, oldT, oldR, oldB) -> {
            if (oldR > oldL && r - l != oldR - oldL) anchor.reflow();
        });
    }

    // Step to the next offscreen insertion. Derive it from the visible lines so
    // manual scrolling, a new wrap or a larger window never leave a stale index.
    private static void bindNextChange(ChatActivity host, Draft draft, AlertDialog dialog, FrameLayout header,
                                       Button next, List<MessageTextTools.TextSelection> ranges) {
        TextView message = dialog.getMessageTextView();
        ScrollView pane = message == null ? null : scrollParent(message);
        if (pane == null) return;
        Runnable update = () -> {
            Layout lines = message.getLayout();
            if (lines == null || !dialog.isShowing() || dialog.isDismissed()) return;
            int first = lines.getLineForOffset(ranges.get(0).start());
            int last = lines.getLineForOffset(ranges.get(ranges.size() - 1).start());
            boolean needed = pane.getHeight() > 0 && lines.getLineBottom(last) - lines.getLineTop(first) > pane.getHeight();
            if (needed && next.getParent() == null) {
                header.addView(next);
            } else if (!needed && next.getParent() == header) {
                cancelPress(next);
                header.removeView(next);
            }
        };
        View.OnLayoutChangeListener changes = (v, l, t, r, b, oldL, oldT, oldR, oldB) -> message.post(update);
        pane.addOnLayoutChangeListener(changes);
        message.addOnLayoutChangeListener(changes);
        message.post(update);
        next.setOnClickListener(v -> {
            if (!v.isEnabled() || !v.isShown() || !dialog.isShowing() || dialog.isDismissed()
                    || host.getVisibleDialog() != dialog || !draft.matches(draft(host))) return;
            Layout lines = message.getLayout();
            Rect viewport = new Rect();
            if (lines == null || !message.getLocalVisibleRect(viewport)) return;
            int padding = message.getTotalPaddingTop();
            int target = 0;
            for (int i = 0; i < ranges.size(); i++) {
                if (padding + lines.getLineBottom(lines.getLineForOffset(ranges.get(i).start())) > viewport.bottom) {
                    target = i;
                    break;
                }
            }
            int line = lines.getLineForOffset(ranges.get(target).start());
            int top = padding + lines.getLineTop(line), bottom = padding + lines.getLineBottom(line);
            int context = Math.max(0, (viewport.height() - (bottom - top)) / 2);
            CustomUiDrawHelper.performHaptic(v, false);
            message.requestRectangleOnScreen(new Rect(0, Math.max(0, top - context), message.getWidth(),
                    Math.min(message.getHeight(), bottom + context)), true);
            if (AndroidUtilities.isAccessibilityScreenReaderEnabled() && dialog.isShowing() && host.getVisibleDialog() == dialog) {
                AndroidUtilities.makeAccessibilityAnnouncement(
                        LocaleController.formatString(R.string.ModDraftChangeIndex, target + 1, ranges.size()));
            }
        });
        ModActionKeys.bind(next);
    }

    // Keep the result, count and actions in the same window when a folding or
    // split-screen change leaves too little room for the regular two-line title.
    private static FrameLayout previewHeader(ChatActivity host, String title, boolean hasCount, Button next) {
        TextView label = CompactDialogHeading.forHost(host, R.string.ModDraftPreview).label();
        String shortTitle = getString(R.string.ModDraftShowPreview);
        FrameLayout top = new FrameLayout(label.getContext()) {
            @Override protected void onMeasure(int widthSpec, int heightSpec) {
                if (getParent() instanceof View frame) {
                    int width = MeasureSpec.getSize(widthSpec) - frame.getPaddingLeft() - frame.getPaddingRight();
                    widthSpec = MeasureSpec.makeMeasureSpec(Math.max(0, width), MeasureSpec.EXACTLY);
                }
                boolean low = getResources().getConfiguration().screenHeightDp < 248;
                if (hasCount) label.setVisibility(low ? GONE : VISIBLE);
                else caption(label, low ? shortTitle : title);
                if (next != null) {
                    int room = MeasureSpec.getSize(widthSpec) - 2 * dp(24);
                    int reserve = next.getLayoutParams().width;
                    int full = actionWidth(label, title);
                    LayoutParams params = (LayoutParams) label.getLayoutParams();
                    Paint.FontMetricsInt metrics = label.getPaint().getFontMetricsInt();
                    // The title must already fit on one line and leave a complete touch target.
                    boolean show = !low && next.getParent() == this && full <= room && actionWidth(label, shortTitle) + reserve <= room
                            && metrics.bottom - metrics.top + params.topMargin + params.bottomMargin >= next.getLayoutParams().height;
                    if (!show && next.getVisibility() == VISIBLE) cancelPress(next);
                    next.setVisibility(show ? VISIBLE : GONE);
                    params.leftMargin = dp(24) + (show && LocaleController.isRTL ? reserve : 0);
                    params.rightMargin = dp(24) + (show && !LocaleController.isRTL ? reserve : 0);
                    caption(label, show && full + reserve > room ? shortTitle : title);
                }
                super.onMeasure(widthSpec, heightSpec);
            }
        };
        top.addView(label, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT,
                Gravity.TOP, 24, 19, 24, hasCount ? 2 : 10));
        if (next != null) {
            // Some fallback fonts need more than a standard 48dp target with its padding.
            int width = actionWidth(next, next.getText());
            next.measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY), View.MeasureSpec.UNSPECIFIED);
            FrameLayout.LayoutParams params = new FrameLayout.LayoutParams(width, Math.max(dp(48), next.getMeasuredHeight()),
                    Gravity.TOP | (LocaleController.isRTL ? Gravity.LEFT : Gravity.RIGHT));
            params.leftMargin = params.rightMargin = dp(16);
            next.setLayoutParams(params);
        }
        return top;
    }

    private static void preview(ChatActivity host, Draft draft, DraftPreview preview) {
        boolean scoped = preview.scoped();
        if (!current(host, draft, scoped)) return;
        boolean toggle = preview.canToggle();
        MessageTextTools.Replacement replacement = preview.form() != null || scoped ? preview.edit() : null;
        String result = replacement == null ? preview.whole() : replacement.text();
        // On a very short window the full title, count and stacked actions can displace the entire preview.
        Configuration size = host.getParentActivity().getResources().getConfiguration();
        boolean smallActions = size.screenHeightDp < 352 && (toggle || (preview.form() != null && size.screenWidthDp < 384));
        String title = toggle ? getString(scoped ? R.string.ModDraftReplaceSelectionOnly : R.string.ModDraftScopeWhole)
                : getString(R.string.ModDraftPreview);
        String apply = actionLabel(R.string.Apply, R.string.ModDraftApply, "Apply");
        AlertDialog.Builder builder = draftDialog(host, draft)
                .setTitle(toggle ? title : null)
                .setMessage(previewText(host, result, replacement))
                .setNegativeButton(cancelLabel(), null)
                .setPositiveButton(smallActions ? getString(R.string.ModDraftApplyShort) : apply, (d, i) -> {
                    if (!d.isShowing()) return;
                    // Consume this preview before any composer callback can deliver another event.
                    d.dismiss();
                    if (!current(host, draft, scoped)) return;
                    if (!writable(host, draft.editor())) {
                        notifyChanged(host);
                        return;
                    }
                    write(draft, result, preview.selectionForApply(draft));
                    DraftUndo.offer(host, draft, result);
                });
        Button next = null;
        if (preview.form() != null && replacement.count() > 1 && replacement.count() == replacement.insertedRanges().size()) {
            next = textAction(host, R.string.ModDraftNextChange);
            next.setContentDescription(getString(R.string.ModDraftNextChangeHint));
            next.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 14);
            next.setTypeface(AndroidUtilities.bold());
            next.setSingleLine(true);
            next.setPadding(dp(8), dp(12), dp(8), 0);
            next.setVisibility(View.GONE);
        }
        FrameLayout header = toggle ? null : previewHeader(host, title, preview.form() != null, next);
        if (header != null) {
            builder.setTopView(header);
            builder.setTopViewAspectRatio(-1);
        }
        // Keep the trailing gap scrollable even if a tall window becomes very short.
        builder.setView(new Space(host.getParentActivity()), size.screenHeightDp < 184 ? 4 : 20).setCustomViewOffset(0);
        String neutralDescription = null;
        if (preview.form() != null) {
            int countLabel = scoped ? R.string.ModDraftReplaceSelectionCount : R.string.ModDraftReplaceCount;
            if (preview.form().replace().text().isEmpty()) {
                countLabel = scoped ? R.string.ModDraftDeleteSelectionCount : R.string.ModDraftDeleteCount;
            }
            neutralDescription = getString(R.string.ModDraftReplaceEdit);
            builder.setSubtitle(LocaleController.formatString(countLabel, replacement.count()))
                    .setNeutralButton(getString(smallActions ? R.string.ModDraftEditShort : R.string.ModDraftReplaceEdit),
                            (d, i) -> {
                                if (d.isShowing()) findAndReplace(host, draft, preview.form());
                            });
        } else if (toggle) {
            int all = smallActions ? R.string.ModDraftScopeAllShort : R.string.ModDraftScopeAll;
            int part = smallActions ? R.string.ModDraftScopePartShort : R.string.ModDraftScopePart;
            neutralDescription = getString(scoped ? R.string.ModDraftScopeWhole : R.string.ModDraftReplaceSelectionOnly);
            builder.setNeutralButton(getString(scoped ? all : part), (d, i) -> {
                if (d.isShowing() && current(host, draft, true)) preview(host, draft, preview.toggle());
            });
        }
        AlertDialog dialog = builder.create();
        if (dialog.getWindow() != null) dialog.getWindow().setTitle(title);
        if (!showDialog(host, draft, dialog)) return;
        ModActionKeys.enableButtons(dialog);
        if (!toggle) dialog.setTitle(title);
        keepPreviewPosition(dialog);
        if (next != null) bindNextChange(host, draft, dialog, header, next, replacement.insertedRanges());
        if (smallActions) describeAction(dialog, AlertDialog.BUTTON_POSITIVE, apply);
        if (smallActions || toggle) describeAction(dialog, AlertDialog.BUTTON_NEUTRAL, neutralDescription);
        if (!smallActions && (toggle || preview.form() != null)) {
            int other = preview.form() != null ? R.string.ModDraftEditShort :
                    scoped ? R.string.ModDraftScopeAllShort : R.string.ModDraftScopePartShort;
            fitResizedActions(dialog, R.string.ModDraftApplyShort, other);
        }
        if (replacement != null && !replacement.insertedRanges().isEmpty()) {
            revealFirstChange(dialog, replacement.insertedRanges().get(0).start());
        }
    }

    private static void write(Draft target, String text, MessageTextTools.TextSelection selection) {
        EditText field = target.editor();
        target.composer().setFieldText(Emoji.replaceEmoji(text, field.getPaint().getFontMetricsInt(), false));
        if (selection != null && target.composer().getEditField() == field && text.contentEquals(field.getText())) {
            field.setSelection(selection.start(), selection.end());
        }
    }

    /** One transient undo, owned by this editor and its bulletin. Never store draft history. */
    private static final class DraftUndo implements TextWatcherImpl, View.OnAttachStateChangeListener {
        private final Runnable expire = this::close;
        private final long deadline = SystemClock.elapsedRealtime() + Bulletin.DURATION_PROLONG;
        private ChatActivity host;
        private Draft original;
        private String applied;
        private Bulletin bulletin;

        static void offer(ChatActivity host, Draft original, String applied) {
            if (Math.max(original.text().length(), applied.length()) > MessageTextTools.DRAFT_REPLACEMENT_LIMIT
                    || !BulletinFactory.canShowBulletin(host) || !canRestore(host, original, applied)) return;
            DraftUndo undo = new DraftUndo();
            undo.host = host;
            undo.original = original;
            undo.applied = applied;
            Bulletin notice = BulletinFactory.of(host).createSimpleBulletin(0, getString(R.string.ModDraftEdited),
                    actionLabel(R.string.UndoNoCaps, R.string.ModDraftUndo, "Undo"), Bulletin.DURATION_PROLONG, undo::restore);
            if (notice == null) return;
            if (notice.getLayout() instanceof Bulletin.ButtonLayout layout) ModActionKeys.bind(layout.getButton());
            undo.bulletin = notice;
            EditText field = original.editor();
            field.addTextChangedListener(undo);
            field.addOnAttachStateChangeListener(undo);
            field.postDelayed(undo.expire, Bulletin.DURATION_PROLONG);
            notice.setOnHideListener(undo.expire).show();
            if (!notice.isShowing()) undo.close();
        }

        private static boolean canRestore(ChatActivity host, Draft original, String applied) {
            if (!writable(host, original.editor())) return false;
            Draft now = draft(host);
            return original.sameEditor(now) && applied.equals(now.text());
        }

        @Override
        public void beforeTextChanged(CharSequence s, int start, int count, int after) {
            // Invalidate immediately, even if a send or an edit later restores identical text.
            if (applied == null) return;
            applied = null;
            original.editor().post(expire);
        }

        @Override public void onViewAttachedToWindow(View view) {}
        @Override public void onViewDetachedFromWindow(View view) { close(); }

        private void restore() {
            if (original == null || applied == null) return;
            ChatActivity owner = host;
            Draft before = original;
            String expected = applied;
            boolean live = bulletin != null && bulletin.isShowing() && SystemClock.elapsedRealtime() < deadline;
            close();
            if (live && canRestore(owner, before, expected)) write(before, before.text(), before.selection());
        }

        private void close() {
            if (original == null) return;
            EditText field = original.editor();
            field.removeCallbacks(expire);
            // A different watcher can detach this editor mid-dispatch. Invalidate now, but
            // don't change TextView's listener list until that dispatch has returned.
            AndroidUtilities.runOnUIThread(() -> field.removeTextChangedListener(this));
            field.removeOnAttachStateChangeListener(this);
            host = null;
            original = null;
            applied = null;
            Bulletin notice = bulletin;
            bulletin = null;
            if (notice != null && notice.isShowing()) notice.hide();
        }
    }
}
