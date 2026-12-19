package org.telegram.lumaassistant;

import static android.view.ViewGroup.LayoutParams.MATCH_PARENT;
import static android.view.ViewGroup.LayoutParams.WRAP_CONTENT;
import static org.telegram.messenger.AndroidUtilities.dp;
import static org.telegram.messenger.LocaleController.getString;

import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.text.Editable;
import android.text.InputFilter;
import android.text.InputType;
import android.text.TextWatcher;
import android.view.DragEvent;
import android.view.Gravity;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.view.textclassifier.TextClassifier;
import android.widget.EditText;
import android.widget.ImageButton;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import androidx.core.graphics.ColorUtils;

import org.telegram.messenger.LocaleController;
import org.telegram.messenger.R;
import org.telegram.messenger.forkgram.CustomUiConfig;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Components.CustomUiDrawHelper;

import java.util.ArrayList;
import java.util.List;

/** A single scrolling conversation with a fixed, keyboard-aware composer. */
final class AssistantChatView extends LinearLayout {
    private final AssistantActivity host;
    private final ScrollView scroll;
    private final LinearLayout thread, composer;
    private final TextView chat, setup, status, undo;
    private final ImageButton send;
    private final EditText prompt;
    private final ArrayList<Runnable> colors = new ArrayList<>();
    private boolean settings, busy;
    private int page, ink, muted, accent;

    AssistantChatView(Context context, AssistantActivity host) {
        super(context);
        this.host = host;
        setOrientation(VERTICAL);
        setLayoutDirection(LocaleController.isRTL ? LAYOUT_DIRECTION_RTL : LAYOUT_DIRECTION_LTR);
        setSaveEnabled(false);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            setImportantForContentCapture(IMPORTANT_FOR_CONTENT_CAPTURE_NO_EXCLUDE_DESCENDANTS);
        }

        LinearLayout modes = new LinearLayout(context);
        chat = button(R.string.LumaCloudAssistantChatMode, () -> host.selectMode(false));
        setup = button(R.string.LumaCloudAssistantSettingsMode, () -> host.selectMode(true));
        modes.addView(chat, new LayoutParams(0, WRAP_CONTENT, 1));
        modes.addView(setup, new LayoutParams(0, WRAP_CONTENT, 1));
        modes.setGravity(Gravity.CENTER_VERTICAL);
        addView(modes, margins(MATCH_PARENT, 16, 8, 16, 4));

        scroll = new ScrollView(context);
        scroll.setSaveEnabled(false);
        scroll.setFillViewport(true);
        scroll.setVerticalScrollBarEnabled(false);
        thread = new LinearLayout(context);
        thread.setOrientation(VERTICAL);
        thread.setPadding(dp(16), dp(12), dp(16), dp(12));
        scroll.addView(thread, new ScrollView.LayoutParams(MATCH_PARENT, WRAP_CONTENT));
        addView(scroll, new LayoutParams(MATCH_PARENT, 0, 1));

        status = text(14);
        status.setAccessibilityLiveRegion(ACCESSIBILITY_LIVE_REGION_POLITE);
        status.setMaxLines(3);
        status.setVisibility(GONE);
        addView(status, margins(MATCH_PARENT, 20, 2, 20, 4));
        undo = button(R.string.LumaCloudAssistantUndo, host::undo);
        undo.setVisibility(GONE);
        addView(undo, margins(WRAP_CONTENT, 16, 0, 16, 0));

        composer = new LinearLayout(context);
        composer.setGravity(Gravity.BOTTOM);
        composer.setPadding(dp(14), dp(4), dp(4), dp(4));
        prompt = new EditText(context) {
            @Override public boolean onTextContextMenuItem(int id) {
                if (id == android.R.id.paste || id == android.R.id.pasteAsPlainText) return false;
                return super.onTextContextMenuItem(id);
            }

            @Override public boolean onDragEvent(DragEvent event) { return false; }
        };
        prompt.setBackground(null);
        prompt.setMinHeight(dp(48));
        prompt.setPadding(0, dp(10), dp(6), dp(10));
        prompt.setTextSize(16);
        prompt.setMaxLines(4);
        prompt.setGravity(Gravity.CENTER_VERTICAL | Gravity.START);
        prompt.setFilters(new InputFilter[]{new InputFilter.LengthFilter(4000)});
        prompt.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE
                | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        prompt.setImeOptions(EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING | EditorInfo.IME_FLAG_NO_EXTRACT_UI);
        prompt.setSaveEnabled(false);
        prompt.setFreezesText(false);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            prompt.setImportantForAutofill(IMPORTANT_FOR_AUTOFILL_NO);
            prompt.setTextClassifier(TextClassifier.NO_OP);
        }
        composer.addView(prompt, new LayoutParams(0, WRAP_CONTENT, 1));
        send = new ImageButton(context);
        send.setPadding(dp(11), dp(11), dp(11), dp(11));
        send.setOnClickListener(v -> host.sendOrStop());
        composer.addView(send, new LayoutParams(dp(48), dp(48)));
        addView(composer, margins(MATCH_PARENT, 12, 6, 12, 12));

        prompt.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) {
                if (!busy) host.draftChanged(s.toString());
                updateSend();
            }
            @Override public void afterTextChanged(Editable s) {}
        });
        repaint();
    }

    private static LayoutParams margins(int width, int start, int top, int end, int bottom) {
        LayoutParams p = new LayoutParams(width, WRAP_CONTENT);
        p.setMarginStart(dp(start));
        p.setMarginEnd(dp(end));
        p.topMargin = dp(top);
        p.bottomMargin = dp(bottom);
        return p;
    }

    private TextView text(int size) {
        TextView view = new TextView(getContext());
        view.setTextSize(size);
        view.setSaveEnabled(false);
        return view;
    }

    private TextView button(int label, Runnable callback) {
        TextView view = text(14);
        view.setText(getString(label));
        view.setGravity(Gravity.CENTER);
        view.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        view.setMinHeight(dp(48));
        view.setPadding(dp(12), dp(6), dp(12), dp(6));
        view.setOnClickListener(v -> callback.run());
        return view;
    }

    private static GradientDrawable pill(int color, int radius) {
        GradientDrawable fill = new GradientDrawable();
        fill.setCornerRadius(dp(radius));
        fill.setColor(color);
        return fill;
    }

    void repaint() {
        page = host.getThemedColor(Theme.key_windowBackgroundWhite) | Color.BLACK;
        ink = CustomUiDrawHelper.readableText(host.getThemedColor(Theme.key_windowBackgroundWhiteBlackText), page);
        muted = CustomUiDrawHelper.readableText(host.getThemedColor(Theme.key_windowBackgroundWhiteGrayText2), page);
        accent = CustomUiDrawHelper.readableText(CustomUiConfig.getEffectiveAccent(
                host.getThemedColor(Theme.key_featuredStickers_addButton)), page);
        setBackgroundColor(page);
        styleTab(chat, !settings);
        styleTab(setup, settings);
        undo.setTextColor(accent);
        status.setTextColor(muted);
        int field = ColorUtils.blendARGB(page, ink, .065f);
        composer.setBackground(pill(field, 28));
        prompt.setTextColor(ink);
        prompt.setHintTextColor(CustomUiDrawHelper.readableText(muted, field));
        send.setBackground(pill(accent, 24));
        send.setColorFilter(CustomUiDrawHelper.readableText(Color.WHITE, accent));
        for (Runnable painter : colors) painter.run();
    }

    private void styleTab(TextView tab, boolean active) {
        tab.setSelected(active);
        tab.setBackground(active ? pill(ColorUtils.blendARGB(page, accent, .12f), 24) : null);
        tab.setTextColor(active ? CustomUiDrawHelper.readableText(accent,
                ColorUtils.blendARGB(page, accent, .12f)) : muted);
    }

    void render(boolean settings, List<WorkerAssistantClient.Message> messages, String draft,
                String pending, boolean canUndo) {
        this.settings = settings;
        busy = pending != null;
        chat.setEnabled(!busy);
        setup.setEnabled(!busy);
        undo.setVisibility(settings && canUndo && !busy ? VISIBLE : GONE);
        prompt.setHint(getString(settings ? R.string.LumaCloudAssistantSettingsHint : R.string.LumaCloudAssistantAsk));
        prompt.setEnabled(!busy);
        send.setImageResource(busy ? R.drawable.msg_close : R.drawable.msg_send);
        send.setContentDescription(getString(busy ? R.string.LumaCloudAssistantStop : R.string.LumaCloudAssistantSend));
        String content = busy ? "" : draft;
        if (!content.contentEquals(prompt.getText())) {
            prompt.setText(content);
            prompt.setSelection(prompt.length());
        }
        updateSend();
        thread.removeAllViews();
        colors.clear();
        boolean empty = messages.isEmpty() && !busy;
        thread.setGravity(empty ? Gravity.CENTER : Gravity.BOTTOM);
        if (empty) {
            welcome();
        } else {
            for (WorkerAssistantClient.Message message : messages) bubble("user".equals(message.role()), message.content());
            if (busy) bubble(true, pending);
        }
        repaint();
        View last = thread.getChildAt(thread.getChildCount() - 1);
        scroll.post(() -> {
            if (last == null || last.getParent() != thread) return;
            scroll.scrollTo(0, empty ? 0 : Math.max(0, last.getTop() - dp(12)));
        });
    }

    private void updateSend() {
        boolean enabled = busy || AssistantConversations.hasPromptContent(prompt.getText());
        send.setEnabled(enabled);
        send.setAlpha(enabled ? 1f : .38f);
    }

    void status(CharSequence message) {
        status.setText(message);
        status.setVisibility(message == null ? GONE : VISIBLE);
    }

    private void welcome() {
        TextView title = text(25);
        title.setGravity(Gravity.CENTER);
        title.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        title.setText(getString(settings ? R.string.LumaCloudAssistantSettingsTitle : R.string.LumaCloudAssistantEmptyChat));
        thread.addView(title, margins(MATCH_PARENT, 0, 0, 0, 12));
        colors.add(() -> title.setTextColor(ink));
        if (settings) {
            TextView subtitle = text(14);
            subtitle.setGravity(Gravity.CENTER);
            subtitle.setText(getString(R.string.LumaCloudAssistantSettingsNote));
            thread.addView(subtitle, margins(MATCH_PARENT, 12, 0, 12, 12));
            colors.add(() -> subtitle.setTextColor(muted));
        }
        sample(settings ? R.string.LumaCloudAssistantSampleSettings : R.string.LumaCloudAssistantSampleChat);
        sample(settings ? R.string.LumaCloudAssistantSampleStyle : R.string.LumaCloudAssistantSampleIdeas);
    }

    private void sample(int label) {
        TextView suggestion = button(label, () -> {
            if (!AssistantConversations.hasPromptContent(prompt.getText())) {
                prompt.setText(getString(label));
                prompt.setSelection(prompt.length());
            }
            prompt.requestFocus();
            org.telegram.messenger.AndroidUtilities.showKeyboard(prompt);
        });
        thread.addView(suggestion, margins(WRAP_CONTENT, 0, 8, 0, 0));
        colors.add(() -> {
            suggestion.setBackground(pill(ColorUtils.blendARGB(page, accent, .07f), 20));
            suggestion.setTextColor(CustomUiDrawHelper.readableText(accent, ColorUtils.blendARGB(page, accent, .07f)));
        });
    }

    private void bubble(boolean user, String message) {
        TextView body = text(16);
        body.setText(message);
        body.setTextIsSelectable(true);
        body.setLineSpacing(dp(2), 1f);
        body.setPadding(user ? dp(15) : dp(2), dp(10), user ? dp(15) : dp(2), dp(10));
        LayoutParams params = margins(WRAP_CONTENT, user ? 38 : 0, 6, user ? 0 : 20, 6);
        params.gravity = user ? Gravity.END : Gravity.START;
        thread.addView(body, params);
        colors.add(() -> {
            int fill = user ? ColorUtils.blendARGB(page, accent, .13f) : page;
            if (user) body.setBackground(pill(fill, 19));
            body.setTextColor(CustomUiDrawHelper.readableText(ink, fill));
        });
    }
}
