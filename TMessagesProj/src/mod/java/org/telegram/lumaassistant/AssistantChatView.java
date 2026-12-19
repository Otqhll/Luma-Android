package org.telegram.lumaassistant;

import static android.view.ViewGroup.LayoutParams.MATCH_PARENT;
import static android.view.ViewGroup.LayoutParams.WRAP_CONTENT;
import static org.telegram.messenger.AndroidUtilities.dp;
import static org.telegram.messenger.LocaleController.getString;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.os.Build;
import android.text.Editable;
import android.text.InputFilter;
import android.text.InputType;
import android.text.TextWatcher;
import android.text.TextUtils;
import android.view.DragEvent;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.accessibility.AccessibilityNodeInfo;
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
import org.telegram.ui.LumaScreenPalette;
import org.telegram.ui.Components.CustomUiDrawHelper;

import java.util.ArrayList;
import java.util.List;

/** A single scrolling conversation with a fixed, keyboard-aware composer. */
final class AssistantChatView extends LinearLayout {
    private final AssistantActivity host;
    private final ScrollView scroll;
    private final LinearLayout column, modes, thread, composer, scrollContent, notices;
    private final TextView chat, setup, status, undo;
    private final ImageButton send;
    private final EditText prompt;
    private final ArrayList<Runnable> colors = new ArrayList<>();
    private final AssistantViewport viewport = new AssistantViewport();
    private boolean settings, busy, compact, shortLabels;
    private int page, ink, muted, accent, panel, edge, floatingInk, floatingMuted, floatingAccent;
    private boolean wallpaperVisible;

    AssistantChatView(Context context, AssistantActivity host) {
        super(context);
        this.host = host;
        setOrientation(VERTICAL);
        setLayoutDirection(LocaleController.isRTL ? LAYOUT_DIRECTION_RTL : LAYOUT_DIRECTION_LTR);
        setSaveEnabled(false);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            setImportantForContentCapture(IMPORTANT_FOR_CONTENT_CAPTURE_NO_EXCLUDE_DESCENDANTS);
        }

        // Keep long answers and the two tabs readable on tablets and in landscape.
        setGravity(Gravity.CENTER_HORIZONTAL);
        column = new LinearLayout(context) {
            @Override protected void onMeasure(int width, int height) {
                if (MeasureSpec.getMode(width) != MeasureSpec.UNSPECIFIED && MeasureSpec.getSize(width) > dp(680)) {
                    width = MeasureSpec.makeMeasureSpec(dp(680), MeasureSpec.EXACTLY);
                }
                if (MeasureSpec.getMode(height) != MeasureSpec.UNSPECIFIED) fitControls(MeasureSpec.getSize(width), MeasureSpec.getSize(height));
                super.onMeasure(width, height);
            }
        };
        column.setOrientation(VERTICAL);
        addView(column, new LayoutParams(MATCH_PARENT, MATCH_PARENT));

        modes = new LinearLayout(context);
        modes.setPadding(dp(3), dp(3), dp(3), dp(3));
        chat = button(R.string.LumaCloudAssistantChatMode, () -> host.selectMode(false));
        setup = button(R.string.LumaCloudAssistantSettingsMode, () -> host.selectMode(true));
        modes.addView(chat, new LayoutParams(0, MATCH_PARENT, 1));
        modes.addView(setup, new LayoutParams(0, MATCH_PARENT, 1));
        modes.setGravity(Gravity.CENTER_VERTICAL);
        column.addView(modes, margins(MATCH_PARENT, 16, 8, 16, 2));

        scroll = new ScrollView(context);
        scroll.setSaveEnabled(false);
        scroll.setFillViewport(true);
        scroll.setVerticalScrollBarEnabled(false);
        thread = new LinearLayout(context);
        thread.setOrientation(VERTICAL);
        thread.setPadding(dp(16), dp(12), dp(16), dp(12));
        scrollContent = new LinearLayout(context);
        scrollContent.setOrientation(VERTICAL);
        scrollContent.addView(thread, new LayoutParams(MATCH_PARENT, WRAP_CONTENT, 1));
        scroll.addView(scrollContent, new ScrollView.LayoutParams(MATCH_PARENT, WRAP_CONTENT));
        column.addView(scroll, new LayoutParams(MATCH_PARENT, 0, 1));

        notices = new LinearLayout(context);
        notices.setOrientation(VERTICAL);
        column.addView(notices, new LayoutParams(MATCH_PARENT, WRAP_CONTENT));
        status = text(14);
        status.setAccessibilityLiveRegion(ACCESSIBILITY_LIVE_REGION_POLITE);
        status.setPaddingRelative(dp(12), dp(7), dp(12), dp(7));
        status.setVisibility(GONE);
        notices.addView(status, margins(MATCH_PARENT, 16, 2, 16, 4));
        undo = button(R.string.LumaCloudAssistantUndo, host::undo);
        undo.setVisibility(GONE);
        notices.addView(undo, margins(WRAP_CONTENT, 16, 0, 16, 0));

        composer = new LinearLayout(context);
        composer.setGravity(Gravity.BOTTOM);
        composer.setPaddingRelative(dp(16), dp(4), dp(4), dp(4));
        prompt = new EditText(context) {
            @Override public boolean onTextContextMenuItem(int id) {
                if (id == android.R.id.paste || id == android.R.id.pasteAsPlainText) return false;
                return super.onTextContextMenuItem(id);
            }

            @Override public boolean onDragEvent(DragEvent event) { return false; }
        };
        prompt.setBackground(null);
        prompt.setMinHeight(dp(48));
        prompt.setPaddingRelative(0, dp(10), dp(6), dp(10));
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
        column.addView(composer, margins(MATCH_PARENT, 12, 6, 12, 12));

        // An ordinary Enter keeps the newline; a physical keyboard may explicitly send with Ctrl/⌘+Enter.
        prompt.setOnKeyListener((v, key, event) -> {
            boolean shortcut = key == KeyEvent.KEYCODE_ENTER && (event.isCtrlPressed() || event.isMetaPressed());
            if (!shortcut) return false;
            if (event.getAction() == KeyEvent.ACTION_DOWN && event.getRepeatCount() == 0 && !busy && send.isEnabled()) {
                send.performClick();
            }
            return true;
        });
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

    private void fitControls(int widthPx, int heightPx) {
        // With the IME open, a multiline draft or a translated error must not push the send button off-screen.
        int maxLines = heightPx < dp(250) ? 1 : heightPx < dp(430) ? 2 : 4;
        if (prompt.getMaxLines() != maxLines) prompt.setMaxLines(maxLines);
        int verticalInset = dp(maxLines == 1 ? 6 : 10);
        if (prompt.getPaddingTop() != verticalInset) prompt.setPaddingRelative(0, verticalInset, dp(6), verticalInset);
        LayoutParams fieldSize = (LayoutParams) prompt.getLayoutParams();
        if (maxLines == 1) {
            android.graphics.Paint.FontMetricsInt font = prompt.getPaint().getFontMetricsInt();
            fieldSize.height = Math.max(dp(48), Math.max(prompt.getLineHeight(), font.bottom - font.top) + 2 * verticalInset);
        } else {
            fieldSize.height = WRAP_CONTENT;
        }
        float fontScale = getResources().getConfiguration().fontScale;
        boolean narrow = widthPx < dp(410) && fontScale >= 1.5f;
        if (shortLabels != narrow) {
            shortLabels = narrow;
            setup.setText(getString(narrow ? R.string.LumaCloudAssistantSetupCompact : R.string.LumaCloudAssistantSettingsMode));
            setup.setContentDescription(narrow ? getString(R.string.LumaCloudAssistantSettingsMode) : null);
            ((LayoutParams) chat.getLayoutParams()).weight = narrow ? .7f : 1f;
            ((LayoutParams) setup.getLayoutParams()).weight = narrow ? 1.3f : 1f;
        }
        boolean nextCompact = heightPx < dp(fontScale >= 1.5f ? 350 : 260);
        if (compact == nextCompact) return;
        compact = nextCompact;
        if (compact) {
            column.removeView(notices);
            scrollContent.addView(notices, new LayoutParams(MATCH_PARENT, WRAP_CONTENT));
        } else {
            scrollContent.removeView(notices);
            column.addView(notices, column.indexOfChild(composer), new LayoutParams(MATCH_PARENT, WRAP_CONTENT));
        }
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
        view.setFocusable(true);
        view.setAccessibilityDelegate(new View.AccessibilityDelegate() {
            @Override public void onInitializeAccessibilityNodeInfo(View v, AccessibilityNodeInfo info) {
                super.onInitializeAccessibilityNodeInfo(v, info);
                boolean mode = v == chat || v == setup;
                info.setClassName(mode ? android.widget.RadioButton.class.getName() : android.widget.Button.class.getName());
                if (mode) {
                    info.setCheckable(true);
                    info.setChecked(v.isSelected());
                }
            }
        });
        return view;
    }

    private static GradientDrawable pill(int color, int radius) {
        GradientDrawable fill = new GradientDrawable();
        fill.setCornerRadius(dp(radius));
        fill.setColor(color);
        return fill;
    }

    private GradientDrawable outlined(int color, int radius, int stroke) {
        GradientDrawable fill = pill(color, radius);
        fill.setStroke(dp(1), stroke);
        return fill;
    }

    private Drawable control(int fill, int radius, int stroke, int rippleInk) {
        return new RippleDrawable(ColorStateList.valueOf(ColorUtils.setAlphaComponent(rippleInk, 46)),
                outlined(fill, radius, stroke), null);
    }

    private Drawable icon(int resource, int size, int tint) {
        Drawable result = getContext().getDrawable(resource);
        if (result == null) return null;
        result = result.mutate();
        result.setBounds(0, 0, dp(size), dp(size));
        result.setTint(tint);
        return result;
    }

    void setWallpaperVisible(boolean visible) {
        if (visible == wallpaperVisible) return;
        wallpaperVisible = visible;
        repaint();
    }

    void repaint() {
        LumaScreenPalette palette = LumaScreenPalette.from(host.getResourceProvider());
        page = palette.page();
        ink = palette.text();
        muted = palette.secondary();
        accent = palette.accent();
        panel = palette.surface();
        edge = ColorUtils.blendARGB(panel, palette.surfaceText(), .17f);
        int scrim = wallpaperVisible ? AssistantWallpaperInk.scrim(page) : page;
        // Precompute three floating roles once per repaint, not once for every message.
        floatingInk = wallpaperVisible ? AssistantWallpaperInk.onScrim(ink, scrim) : ink;
        floatingMuted = wallpaperVisible ? AssistantWallpaperInk.onScrim(muted, scrim) : muted;
        floatingAccent = wallpaperVisible ? AssistantWallpaperInk.onScrim(accent, scrim) : accent;
        setBackgroundColor(scrim);
        modes.setBackground(outlined(panel, 19, edge));
        styleTab(chat, !settings);
        styleTab(setup, settings);
        int tint = ColorUtils.blendARGB(panel, palette.rawAccent(), .10f);
        undo.setBackground(control(tint, 14, tint, accent));
        undo.setTextColor(CustomUiDrawHelper.readableText(accent, tint));
        status.setBackground(pill(panel, 12));
        status.setTextColor(palette.surfaceSecondary());
        composer.setBackground(outlined(panel, 26, edge));
        prompt.setTextColor(palette.surfaceText());
        prompt.setHintTextColor(palette.surfaceSecondary());
        send.setBackground(control(palette.accentFill(), 22, palette.accentFill(), palette.onAccent()));
        send.setColorFilter(palette.onAccent());
        for (Runnable painter : colors) painter.run();
    }

    private void styleTab(TextView tab, boolean active) {
        tab.setSelected(active);
        int bg = active ? ColorUtils.blendARGB(page, accent, .17f) : panel;
        int border = active ? ColorUtils.blendARGB(page, accent, .55f) : panel;
        tab.setBackground(control(bg, 16, border, accent));
        tab.setTextColor(CustomUiDrawHelper.readableText(active ? accent : muted, bg));
        tab.setTypeface(Typeface.DEFAULT, active ? Typeface.BOLD : Typeface.NORMAL);
    }

    void render(boolean settings, long conversationId, long identity, List<WorkerAssistantClient.Message> messages, String draft,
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
        AssistantViewport.Change viewportChange = viewport.change(identity, settings, conversationId, messages, pending,
                scroll.getScrollY());
        if (!viewportChange.rebuild()) {
            // In particular, resuming the same view must not discard text selection or TalkBack focus.
            repaint();
            return;
        }
        Integer restore = viewportChange.restoreY();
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
        // Anchor long replies at their speaker label rather than halfway through the text.
        View anchor = thread.getChildAt(empty ? 0 : thread.getChildCount() - 2);
        scroll.post(() -> {
            if (anchor == null || anchor.getParent() != thread) return;
            scroll.scrollTo(0, empty ? 0 : restore != null ? restore : Math.max(0, anchor.getTop() - dp(8)));
        });
    }

    private void updateSend() {
        boolean enabled = busy || AssistantConversations.hasPromptContent(prompt.getText());
        send.setEnabled(enabled);
        send.setAlpha(enabled ? 1f : .38f);
    }

    void status(CharSequence message) {
        CharSequence next = message == null ? "" : message;
        int visibility = TextUtils.isEmpty(next) ? GONE : VISIBLE;
        if (status.getVisibility() == visibility && TextUtils.equals(status.getText(), next)) return;
        status.setText(next);
        status.setVisibility(visibility);
        if (compact && visibility == VISIBLE) {
            status.post(() -> {
                if (compact && status.getVisibility() == VISIBLE && TextUtils.equals(status.getText(), next)) {
                    scroll.scrollTo(0, notices.getTop());
                }
            });
        }
    }

    private void welcome() {
        TextView title = text(25);
        title.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
        title.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        title.setText(getString(settings ? R.string.LumaCloudAssistantSettingsTitle : R.string.LumaCloudAssistantEmptyChat));
        thread.addView(title, margins(MATCH_PARENT, 4, 12, 4, 8));
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) title.setAccessibilityHeading(true);
        title.setCompoundDrawablePadding(dp(10));
        colors.add(() -> {
            title.setTextColor(floatingInk);
            title.setCompoundDrawablesRelative(icon(settings ? R.drawable.msg_theme : R.drawable.msg_msgbubble,
                    24, floatingAccent), null, null, null);
        });

        TextView subtitle = text(15);
        subtitle.setGravity(Gravity.START);
        subtitle.setLineSpacing(dp(2), 1f);
        subtitle.setText(getString(settings ? R.string.LumaCloudAssistantSettingsNote : R.string.LumaCloudAssistantChatNote));
        thread.addView(subtitle, margins(MATCH_PARENT, 4, 0, 4, 16));
        colors.add(() -> subtitle.setTextColor(floatingMuted));

        TextView examples = text(13);
        examples.setText(getString(R.string.LumaCloudAssistantExamples));
        examples.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        thread.addView(examples, margins(MATCH_PARENT, 4, 4, 4, 2));
        colors.add(() -> examples.setTextColor(floatingMuted));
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
        suggestion.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
        suggestion.setTypeface(Typeface.DEFAULT, Typeface.NORMAL);
        suggestion.setPaddingRelative(dp(16), dp(10), dp(16), dp(10));
        suggestion.setCompoundDrawablePadding(dp(12));
        thread.addView(suggestion, margins(MATCH_PARENT, 0, 6, 0, 0));
        colors.add(() -> {
            suggestion.setBackground(control(panel, 15, edge, accent));
            suggestion.setTextColor(CustomUiDrawHelper.readableText(ink, panel));
            Drawable arrow = icon(R.drawable.msg_arrowright, 18, CustomUiDrawHelper.readableText(accent, panel));
            if (arrow != null) arrow.setAutoMirrored(true);
            suggestion.setCompoundDrawablesRelative(null, null, arrow, null);
        });
    }

    private void bubble(boolean user, String message) {
        TextView speaker = text(13);
        speaker.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        speaker.setText(getString(user ? R.string.LumaCloudAssistantYou : R.string.LumaCloudAssistantTitle));
        LayoutParams name = margins(WRAP_CONTENT, user ? 0 : 4, 8, user ? 4 : 0, 0);
        name.gravity = user ? Gravity.END : Gravity.START;
        thread.addView(speaker, name);
        colors.add(() -> speaker.setTextColor(user ? floatingMuted : floatingAccent));

        TextView body = text(16);
        body.setText(message);
        body.setTextIsSelectable(true);
        body.setLineSpacing(dp(2), 1f);
        body.setPadding(user ? dp(14) : dp(4), user ? dp(9) : dp(3), user ? dp(14) : dp(4), user ? dp(9) : dp(3));
        LayoutParams params = margins(WRAP_CONTENT, user ? 32 : 0, 3, 0, 4);
        params.gravity = user ? Gravity.END : Gravity.START;
        thread.addView(body, params);
        colors.add(() -> {
            int fill = user ? ColorUtils.blendARGB(page, accent, .13f) : page;
            if (user) body.setBackground(pill(fill, 19));
            body.setTextColor(user ? CustomUiDrawHelper.readableText(ink, fill) : floatingInk);
        });
    }
}
