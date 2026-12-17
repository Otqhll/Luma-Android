package org.telegram.ui;

import static org.telegram.messenger.LocaleController.getString;

import android.text.Spanned;
import android.text.TextUtils;
import android.text.style.CharacterStyle;
import android.text.style.ParagraphStyle;
import android.text.style.SuggestionSpan;
import android.widget.Toast;

import org.telegram.messenger.Emoji;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.R;
import org.telegram.ui.ActionBar.AlertDialog;
import org.telegram.ui.Components.ChatActivityEnterView;
import org.telegram.ui.Components.DialogCapturePolicy;

import java.util.Locale;

/** Local, preview-only transformations until Apply. Leave structured drafts to the rich editor. */
final class DraftTools {
    private DraftTools() {}

    private static String draft(ChatActivity host) {
        ChatActivityEnterView composer = host.getChatActivityEnterView();
        if (host.isFinished || host.isPaused() || host.getParentActivity() == null || !host.canNavigateHistory()
                || composer == null || composer.getEditField() == null || composer.isEditingMessage()
                || composer.isRichDraftActive() || composer.hasAudioToSend() || composer.isRecordingAudioVideo()) return null;
        CharSequence value = composer.getFieldText();
        if (TextUtils.isEmpty(value)) return null;
        if (value instanceof Spanned spans) {
            for (CharacterStyle span : spans.getSpans(0, value.length(), CharacterStyle.class)) {
                if (!(span instanceof Emoji.EmojiSpan || span instanceof SuggestionSpan)) return null;
            }
            if (spans.getSpans(0, value.length(), ParagraphStyle.class).length > 0) return null;
        }
        return value.toString();
    }

    static boolean available(ChatActivity host) {
        return draft(host) != null;
    }

    static void show(ChatActivity host) {
        String source = draft(host);
        if (source == null) return;
        String[] labels = {getString(R.string.ModDraftToRu), getString(R.string.ModDraftToEn),
                getString(R.string.ModDraftUpper), getString(R.string.ModDraftLower), getString(R.string.ModDraftSpaces),
                getString(R.string.ModDraftJoinLines)};
        String[] results = {MessageTextTools.keyboard(source, true), MessageTextTools.keyboard(source, false),
                source.toUpperCase(Locale.getDefault()), source.toLowerCase(Locale.getDefault()),
                MessageTextTools.cleanSpaces(source), MessageTextTools.joinWrappedLines(source)};
        for (int i = 0; i < labels.length; i++) {
            if (results[i].isEmpty() || source.equals(results[i])) labels[i] = null;
        }
        AlertDialog choices = new AlertDialog.Builder(host.getParentActivity(), host.getResourceProvider())
                .setTitle(getString(R.string.ModDraftTools))
                .setMessage(LocaleController.formatString(R.string.ModMsgStats,
                        MessageTextTools.characters(source), MessageTextTools.words(source)))
                .setItems(labels, (d, index) -> preview(host, source, results[index]))
                .setNegativeButton(getString(R.string.Cancel), null).create();
        DialogCapturePolicy.inherit(choices, host.getParentActivity());
        host.showDialog(choices);
    }

    private static void preview(ChatActivity host, String source, String result) {
        if (!source.equals(draft(host))) return;
        AlertDialog dialog = new AlertDialog.Builder(host.getParentActivity(), host.getResourceProvider())
                .setTitle(getString(R.string.ModDraftPreview))
                .setMessage(result)
                .setNegativeButton(getString(R.string.Cancel), null)
                .setPositiveButton(getString(R.string.Apply), (d, i) -> {
                    if (!source.equals(draft(host))) {
                        if (host.getParentActivity() != null) {
                            Toast.makeText(host.getParentActivity(), getString(R.string.ModDraftChanged), Toast.LENGTH_SHORT).show();
                        }
                        return;
                    }
                    ChatActivityEnterView composer = host.getChatActivityEnterView();
                    composer.setFieldText(Emoji.replaceEmoji(result, composer.getEditField().getPaint().getFontMetricsInt(), false));
                }).create();
        DialogCapturePolicy.inherit(dialog, host.getParentActivity());
        host.showDialog(dialog);
    }
}
