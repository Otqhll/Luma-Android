package org.telegram.lumaassistant;

import static android.view.ViewGroup.LayoutParams.MATCH_PARENT;
import static android.view.ViewGroup.LayoutParams.WRAP_CONTENT;
import static org.telegram.messenger.AndroidUtilities.dp;
import static org.telegram.messenger.LocaleController.getString;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Color;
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
import android.util.TypedValue;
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
import org.telegram.ui.ActionBar.AlertDialog;
import org.telegram.ui.LumaScreenPalette;
import org.telegram.ui.Components.CustomUiDrawHelper;

import java.util.ArrayList;
import java.util.List;

/** A single scrolling conversation with a fixed, keyboard-aware composer. */
final class AssistantChatView extends LinearLayout {
    private final AssistantActivity host;
    private final ScrollView scroll;
    private final LinearLayout column, modes, thread, composer, scrollContent, notices, readingPane;
    private final TextView chat, setup, status, undo, diffSummary, catchUp, ideas;
    private final ArrayList<TextView> starters = new ArrayList<>(2);
    // View-only state; no prompts or settings are persisted.
    private View lastSpeaker, lastReply;
    private String chosenStarter; // Only the localized preset, never a copy of user input.
    private long shownIdentity, shownConversation;
    private final ImageButton send;
    private final EditText prompt;
    private final ArrayList<Runnable> colors = new ArrayList<>();
    private final AssistantViewport viewport = new AssistantViewport();
    private final Runnable catchUpTask = () -> {
        catchUpQueued = false;
        updateCatchUp();
    };
    private boolean settings, busy, compact, shortLabels, catchUpQueued, hasHistory;
    private int page, ink, muted, accent, panel, edge, floatingInk, floatingMuted, floatingAccent;
    private boolean wallpaperVisible;

    AssistantChatView(Context context, AssistantActivity host) {
        super(context);
        this.host = host;
        setOrientation(VERTICAL);
        setLayoutDirection(LocaleController.isRTL ? LAYOUT_DIRECTION_RTL : LAYOUT_DIRECTION_LTR);
        setSaveEnabled(false);
        // Telegram renders its own app language with android:supportsRtl="false" in release.
        boolean reverseRows = LocaleController.isRTL && (context.getApplicationInfo().flags
                & android.content.pm.ApplicationInfo.FLAG_SUPPORTS_RTL) == 0;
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
        modes.addView(setup, reverseRows ? 0 : modes.getChildCount(), new LayoutParams(0, MATCH_PARENT, 1));
        chat.setId(View.generateViewId());
        setup.setId(View.generateViewId());
        chat.setAccessibilityTraversalBefore(setup.getId());
        chat.setNextFocusForwardId(setup.getId());
        modes.setGravity(Gravity.CENTER_VERTICAL);
        column.addView(modes, margins(MATCH_PARENT, 16, 8, 16, 2));

        scroll = new ScrollView(context) {
            @Override protected void onScrollChanged(int x, int y, int oldX, int oldY) {
                super.onScrollChanged(x, y, oldX, oldY);
                updateCatchUp();
            }
        };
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
        readingPane = new LinearLayout(context);
        readingPane.setOrientation(VERTICAL);
        readingPane.addView(scroll, new LayoutParams(MATCH_PARENT, 0, 1));
        catchUp = button(R.string.LumaCloudAssistantLatestReply, this::jumpToReply);
        catchUp.setVisibility(GONE);
        catchUp.setCompoundDrawablePadding(dp(6));
        LayoutParams cue = margins(WRAP_CONTENT, 12, 0, 12, 0);
        cue.gravity = endEdge();
        readingPane.addView(catchUp, cue);
        readingPane.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> updateCatchUp());
        column.addView(readingPane, new LayoutParams(MATCH_PARENT, 0, 1));

        notices = new LinearLayout(context);
        notices.setOrientation(VERTICAL);
        column.addView(notices, new LayoutParams(MATCH_PARENT, WRAP_CONTENT));
        status = text(14);
        status.setAccessibilityLiveRegion(ACCESSIBILITY_LIVE_REGION_POLITE);
        status.setPaddingRelative(dp(12), dp(7), dp(12), dp(7));
        status.setCompoundDrawablePadding(dp(8));
        status.setVisibility(GONE);
        notices.addView(status, margins(MATCH_PARENT, 16, 2, 16, 4));
        diffSummary = text(12);
        diffSummary.setMaxLines(2);
        diffSummary.setEllipsize(TextUtils.TruncateAt.END);
        diffSummary.setPaddingRelative(dp(12), dp(5), dp(12), dp(3));
        diffSummary.setVisibility(GONE);
        notices.addView(diffSummary, margins(MATCH_PARENT, 16, 0, 16, 2));
        undo = button(R.string.LumaCloudAssistantUndo, host::undo);
        undo.setVisibility(GONE);
        undo.setCompoundDrawablePadding(dp(8));
        notices.addView(undo, margins(WRAP_CONTENT, 16, 0, 16, 0));

        composer = new LinearLayout(context);
        composer.setGravity(Gravity.BOTTOM);
        inlinePadding(composer, dp(16), dp(4), dp(4), dp(4));
        prompt = new EditText(context) {
            @Override public boolean onTextContextMenuItem(int id) {
                if (id == android.R.id.paste || id == android.R.id.pasteAsPlainText) return false;
                return super.onTextContextMenuItem(id);
            }

            @Override public boolean onDragEvent(DragEvent event) { return false; }
        };
        prompt.setBackground(null);
        prompt.setMinHeight(dp(48));
        inlinePadding(prompt, 0, dp(10), dp(6), dp(10));
        prompt.setTextSize(16);
        prompt.setMaxLines(4);
        prompt.setGravity(Gravity.CENTER_VERTICAL | startEdge());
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
        ideas = button(R.string.LumaCloudAssistantIdeasButton, this::showExamples);
        ideas.setVisibility(GONE);
        ideas.setContentDescription(getString(R.string.LumaCloudAssistantIdeasTitle));
        composer.addView(ideas, reverseRows ? 0 : composer.getChildCount(), new LayoutParams(WRAP_CONTENT, WRAP_CONTENT));
        send = new ImageButton(context);
        send.setPadding(dp(11), dp(11), dp(11), dp(11));
        send.setOnClickListener(v -> host.sendOrStop());
        composer.addView(send, reverseRows ? 0 : composer.getChildCount(), new LayoutParams(dp(48), dp(48)));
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
                if (chosenStarter != null && !TextUtils.equals(chosenStarter, s)) chosenStarter = null;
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
        if (prompt.getPaddingTop() != verticalInset) inlinePadding(prompt, 0, verticalInset, dp(6), verticalInset);
        LayoutParams fieldSize = (LayoutParams) prompt.getLayoutParams();
        if (maxLines == 1) {
            android.graphics.Paint.FontMetricsInt font = prompt.getPaint().getFontMetricsInt();
            fieldSize.height = Math.max(dp(48), Math.max(prompt.getLineHeight(), font.bottom - font.top) + 2 * verticalInset);
        } else {
            fieldSize.height = WRAP_CONTENT;
        }
        float fontScale = getResources().getConfiguration().fontScale;
        boolean showScrollHint = fontScale >= 1.5f || heightPx < dp(430);
        if (scroll.isVerticalScrollBarEnabled() != showScrollHint) scroll.setVerticalScrollBarEnabled(showScrollHint);
        boolean narrow = widthPx < dp(410) && fontScale >= 1.5f;
        if (shortLabels != narrow) {
            shortLabels = narrow;
            updatePromptHint();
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

    private static int startEdge() { return LocaleController.isRTL ? Gravity.RIGHT : Gravity.LEFT; }
    private static int endEdge() { return LocaleController.isRTL ? Gravity.LEFT : Gravity.RIGHT; }

    private static void inlinePadding(View v, int start, int top, int end, int bottom) {
        v.setPadding(LocaleController.isRTL ? end : start, top, LocaleController.isRTL ? start : end, bottom);
    }

    private static void inlineIcons(TextView v, Drawable leading, Drawable trailing) {
        v.setCompoundDrawables(LocaleController.isRTL ? trailing : leading, null,
                LocaleController.isRTL ? leading : trailing, null);
    }

    private static LayoutParams margins(int width, int start, int top, int end, int bottom) {
        LayoutParams p = new LayoutParams(width, WRAP_CONTENT);
        p.leftMargin = dp(LocaleController.isRTL ? end : start);
        p.rightMargin = dp(LocaleController.isRTL ? start : end);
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
        fill.setStroke(Math.max(1, dp(0.65f)), stroke);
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
        edge = ColorUtils.blendARGB(panel, palette.surfaceText(), .10f);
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
        int undoInk = CustomUiDrawHelper.readableText(accent, tint);
        undo.setTextColor(undoInk);
        Drawable back = icon(R.drawable.chats_undo, 18, undoInk);
        if (back != null) back.setAutoMirrored(true);
        inlineIcons(undo, back, null);
        int cueInk = CustomUiDrawHelper.readableText(accent, panel);
        catchUp.setTextColor(cueInk);
        catchUp.setBackground(control(panel, 22, edge, accent));
        inlineIcons(catchUp, icon(R.drawable.msg_go_down, 18, cueInk), null);
        status.setBackground(pill(panel, 12));
        status.setTextColor(palette.surfaceSecondary());
        diffSummary.setTextColor(muted);
        inlineIcons(status, icon(busy ? R.drawable.msg_recent : R.drawable.msg_info, 16, palette.surfaceSecondary()), null);
        composer.setBackground(outlined(panel, 26, edge));
        prompt.setTextColor(palette.surfaceText());
        prompt.setHintTextColor(palette.surfaceSecondary());
        ideas.setBackground(control(tint, 20, tint, accent));
        ideas.setTextColor(CustomUiDrawHelper.readableText(accent, tint));
        send.setBackground(control(palette.accentFill(), 22, palette.accentFill(), palette.onAccent()));
        send.setColorFilter(palette.onAccent());
        for (Runnable painter : colors) painter.run();
    }

    private void styleTab(TextView tab, boolean active) {
        tab.setSelected(active);
        int bg = active ? ColorUtils.blendARGB(page, accent, .18f) : Color.TRANSPARENT;
        tab.setBackground(new RippleDrawable(ColorStateList.valueOf(ColorUtils.setAlphaComponent(accent, 42)),
                pill(bg, 16), null));
        tab.setTextColor(CustomUiDrawHelper.readableText(active ? accent : muted, active ? bg : panel));
        tab.setTypeface(Typeface.DEFAULT, active ? Typeface.BOLD : Typeface.NORMAL);
    }

    void render(boolean settings, long conversationId, long identity, List<WorkerAssistantClient.Message> messages, String draft,
                String pending, boolean canUndo) {
        // Do not pull a person out of an older turn they chose to read while Qwen was working.
        // Never carry this scroll target across an account, chat or mode switch.
        boolean keepReading = this.settings == settings && identity == shownIdentity && conversationId == shownConversation
                && busy && pending == null && !messages.isEmpty() && belowVisiblePane(lastSpeaker);
        int readingY = scroll.getScrollY();
        if (keepReading) {
            // At the in-memory history cap a whole old turn can disappear as the reply arrives.
            // Keep the surviving words in place, rather than jumping ahead by that turn's height.
            int dropped = viewport.droppedPrefix(messages.get(0));
            View survivor = dropped == 0 ? null : thread.getChildAt(dropped * 2);
            if (survivor != null) readingY = Math.max(0, readingY - (survivor.getTop() - thread.getChildAt(0).getTop()));
        }
        if (settings != this.settings || identity != shownIdentity || conversationId != shownConversation || pending != null) {
            chosenStarter = null;
        }
        this.settings = settings;
        shownIdentity = identity;
        shownConversation = conversationId;
        busy = pending != null;
        hasHistory = !messages.isEmpty();
        chat.setEnabled(!busy);
        setup.setEnabled(!busy);
        undo.setVisibility(settings && canUndo && !busy ? VISIBLE : GONE);
        if (!settings || !canUndo || busy) diffSummary.setVisibility(GONE);
        updatePromptHint();
        prompt.setEnabled(!busy);
        send.setImageResource(busy ? R.drawable.msg_close : R.drawable.msg_send);
        String sendAction = getString(busy ? R.string.LumaCloudAssistantStop : R.string.LumaCloudAssistantSend);
        send.setContentDescription(sendAction);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) send.setTooltipText(sendAction);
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
        Integer restore = keepReading ? Integer.valueOf(readingY) : viewportChange.restoreY();
        lastSpeaker = lastReply = null;
        catchUp.setVisibility(GONE);
        thread.removeAllViews();
        colors.clear();
        starters.clear();
        boolean empty = messages.isEmpty() && !busy;
        thread.setGravity(empty ? Gravity.CENTER : Gravity.BOTTOM);
        if (empty) {
            welcome();
        } else {
        String diffTitle = settings ? getString(R.string.LumaDiffTitle) : null;
        String receiptTitle = settings ? getString(R.string.LumaCloudAssistantSettingApplied) : null;
        for (WorkerAssistantClient.Message message : messages) {
            boolean fromUser = "user".equals(message.role());
            bubble(fromUser, message.content());
            String matchedTitle = null;
            if (!fromUser && diffTitle != null && message.content().startsWith(diffTitle)
                    && message.content().startsWith("\n• ", diffTitle.length())) {
                matchedTitle = diffTitle;
            } else if (!fromUser && receiptTitle != null && message.content().startsWith(receiptTitle)
                    && message.content().startsWith("\n• ", receiptTitle.length())) {
                matchedTitle = receiptTitle;
            }
            if (matchedTitle != null) {
                int end = thread.getChildCount();
                TextView card = (TextView) thread.getChildAt(end - 1);
                int count = styleReceipt(card, message.content(), matchedTitle.length());
                // Count the entries shown, not the number of preference values that actually changed.
                TextView speaker = (TextView) thread.getChildAt(end - 2);
                speaker.setText(LocaleController.formatString(R.string.LumaCloudAssistantReceiptCount, count));
            }
        }
            if (busy) bubble(true, pending);
        }
        repaint();
        // Anchor long replies at their speaker label rather than halfway through the text.
        View anchor = thread.getChildAt(empty ? 0 : thread.getChildCount() - 2);
        if (!empty) lastSpeaker = anchor;
        if (!busy && !messages.isEmpty() && "assistant".equals(messages.get(messages.size() - 1).role())) lastReply = anchor;
        scroll.post(() -> {
            if (anchor == null || anchor.getParent() != thread) return;
            scroll.scrollTo(0, empty ? 0 : restore != null ? restore : Math.max(0, anchor.getTop() - dp(8)));
            updateCatchUp();
        });
    }

    private void updatePromptHint() {
        int key = settings
                ? (shortLabels ? R.string.LumaCloudAssistantGoalShort : R.string.LumaCloudAssistantSettingsHint)
                : (shortLabels ? R.string.LumaCloudAssistantAskShort : R.string.LumaCloudAssistantAsk);
        String hint = getString(key);
        if (!TextUtils.equals(prompt.getHint(), hint)) prompt.setHint(hint);
    }

    private boolean belowVisiblePane(View label) {
        return label != null && label.getParent() == thread && label.isLaidOut() && scroll.getHeight() > 0
                && label.getTop() + thread.getTop() >= scroll.getScrollY() + scroll.getHeight();
    }

    private void updateCatchUp() {
        if (catchUp == null) return;
        // A visibility change during ScrollView.onLayout can be swallowed by the parent traversal.
        if (isInLayout()) {
            if (!catchUpQueued) {
                catchUpQueued = true;
                postOnAnimation(catchUpTask);
            }
            return;
        }
        // Reserve a separate line: the shortcut never covers selectable message text.
        // If a software keyboard leaves little space, keep that space for the transcript.
        boolean roomy = readingPane.getHeight() >= Math.max(dp(150), catchUp.getMeasuredHeight() * 2 + dp(36));
        int visibility = roomy && belowVisiblePane(lastReply) ? VISIBLE : GONE;
        if (catchUp.getVisibility() != visibility) catchUp.setVisibility(visibility);
    }

    @Override protected void onDetachedFromWindow() {
        removeCallbacks(catchUpTask);
        catchUpQueued = false;
        super.onDetachedFromWindow();
    }

    private void jumpToReply() {
        View label = lastReply;
        if (label == null || label.getParent() != thread) return;
        if (catchUp.hasFocus() && !isInTouchMode()) {
            int index = thread.indexOfChild(label);
            View answer = index >= 0 ? thread.getChildAt(index + 1) : null;
            if (answer != null) answer.requestFocus();
        }
        scroll.scrollTo(0, Math.max(0, thread.getTop() + label.getTop() - dp(8)));
        android.view.accessibility.AccessibilityManager accessibility =
                (android.view.accessibility.AccessibilityManager) getContext().getSystemService(Context.ACCESSIBILITY_SERVICE);
        if (accessibility != null && accessibility.isTouchExplorationEnabled()) {
            label.performAccessibilityAction(AccessibilityNodeInfo.ACTION_ACCESSIBILITY_FOCUS, null);
        }
    }

    private void updateSend() {
        boolean enabled = busy || AssistantConversations.hasPromptContent(prompt.getText());
        send.setEnabled(enabled);
        boolean offerIdeas = settings && hasHistory && !enabled;
        ideas.setVisibility(offerIdeas ? VISIBLE : GONE);
        send.setVisibility(offerIdeas ? GONE : VISIBLE);
        send.setAlpha(enabled ? 1f : .38f);
        boolean canStart = !busy && (!enabled || chosenStarter != null);
        for (TextView starter : starters) {
            boolean chosen = chosenStarter != null && TextUtils.equals(chosenStarter, starter.getText());
            if (starter.isEnabled() != canStart || starter.isSelected() != chosen) {
                starter.setEnabled(canStart);
                starter.setSelected(chosen);
                paintStarter(starter);
            }
        }
    }

    void showDiffSummary(String summary) {
        if (summary == null || summary.isEmpty()) {
            diffSummary.setVisibility(GONE);
            diffSummary.setText(null);
            return;
        }
        diffSummary.setText(summary);
        diffSummary.setTextColor(CustomUiDrawHelper.readableText(ink, panel));
        diffSummary.setBackground(outlined(panel, 12, edge));
        diffSummary.setPaddingRelative(dp(12), dp(6), dp(12), dp(6));
        diffSummary.setVisibility(VISIBLE);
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
        title.setGravity(startEdge() | Gravity.CENTER_VERTICAL);
        title.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        title.setText(getString(settings ? R.string.LumaCloudAssistantSettingsTitle : R.string.LumaCloudAssistantEmptyChat));
        thread.addView(title, margins(MATCH_PARENT, 4, 12, 4, 8));
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) title.setAccessibilityHeading(true);
        title.setCompoundDrawablePadding(dp(10));
        colors.add(() -> {
            title.setTextColor(floatingInk);
            inlineIcons(title, icon(settings ? R.drawable.msg_theme : R.drawable.msg_msgbubble, 24, floatingAccent), null);
        });

        TextView subtitle = text(15);
        subtitle.setGravity(startEdge());
        subtitle.setLineSpacing(dp(2), 1f);
        subtitle.setText(getString(settings ? R.string.LumaCloudAssistantSettingsNote : R.string.LumaCloudAssistantChatNote));
        thread.addView(subtitle, margins(MATCH_PARENT, 4, 0, 4, 16));
        colors.add(() -> subtitle.setTextColor(floatingMuted));

        TextView examples = text(13);
        examples.setText(getString(R.string.LumaCloudAssistantExamples));
        examples.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) examples.setAccessibilityHeading(true);
        thread.addView(examples, margins(MATCH_PARENT, 4, 4, 4, 2));
        colors.add(() -> examples.setTextColor(floatingMuted));
        sample(settings ? R.string.LumaCloudAssistantSampleSettings : R.string.LumaCloudAssistantSampleChat);
        sample(settings ? R.string.LumaCloudAssistantSampleStyle : R.string.LumaCloudAssistantSampleIdeas);
    }

    /** A local editor shortcut, including for chats that no longer show the welcome card. */
    private void showExamples() {
        if (!settings || busy || !hasHistory || AssistantConversations.hasPromptContent(prompt.getText())
                || !isAttachedToWindow() || host.getParentActivity() == null) return;
        long user = shownIdentity, conversation = shownConversation;
        String[] samples = {getString(R.string.LumaCloudAssistantSampleSettings), getString(R.string.LumaCloudAssistantSampleStyle)};
        host.showDialog(new AlertDialog.Builder(host.getParentActivity(), host.getResourceProvider())
                .setTitle(getString(R.string.LumaCloudAssistantIdeasTitle))
                .setItems(samples, (dialog, index) -> {
                    if (index >= 0 && index < samples.length && settings && !busy && isAttachedToWindow()
                            && user == shownIdentity && conversation == shownConversation
                            && !AssistantConversations.hasPromptContent(prompt.getText())) {
                        fillStarter(samples[index]);
                    }
                }).setNegativeButton(getString(R.string.Cancel), null).create());
    }

    private void fillStarter(String text) {
        if (busy) return;
        if (!AssistantConversations.hasPromptContent(prompt.getText()) || chosenStarter != null) {
            chosenStarter = text;
            prompt.setText(chosenStarter);
            prompt.setSelection(prompt.length());
        }
        prompt.requestFocus();
        org.telegram.messenger.AndroidUtilities.showKeyboard(prompt);
    }

    private void sample(int label) {
        TextView suggestion = button(label, () -> fillStarter(getString(label)));
        starters.add(suggestion);
        suggestion.setEnabled(!busy && (chosenStarter != null || !AssistantConversations.hasPromptContent(prompt.getText())));
        suggestion.setSelected(chosenStarter != null && TextUtils.equals(chosenStarter, suggestion.getText()));
        suggestion.setGravity(startEdge() | Gravity.CENTER_VERTICAL);
        suggestion.setTypeface(Typeface.DEFAULT, Typeface.NORMAL);
        suggestion.setPaddingRelative(dp(16), dp(10), dp(16), dp(10));
        suggestion.setCompoundDrawablePadding(dp(12));
        thread.addView(suggestion, margins(MATCH_PARENT, 0, 6, 0, 0));
        colors.add(() -> paintStarter(suggestion));
    }

    private void paintStarter(TextView suggestion) {
        boolean enabled = suggestion.isEnabled(), chosen = suggestion.isSelected();
        int fill = chosen ? ColorUtils.blendARGB(panel, accent, .12f) : panel;
        int stroke = chosen ? ColorUtils.blendARGB(panel, accent, .30f) : edge;
        suggestion.setBackground(control(fill, 15, stroke, accent));
        suggestion.setTextColor(CustomUiDrawHelper.readableText(enabled ? ink : muted, fill));
        Drawable mark = enabled ? icon(chosen ? R.drawable.msg_edit : R.drawable.msg_add, 18,
                CustomUiDrawHelper.readableText(accent, fill)) : null;
        inlineIcons(suggestion, null, mark);
    }

    /** Format a locally generated setup diff inside a glass card. Copied and spoken text remains identical. */
    private int styleReceipt(TextView body, String message, int headingEnd) {
        android.text.SpannableString text = new android.text.SpannableString(message);
        int flags = android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE;
        text.setSpan(new android.text.style.StyleSpan(Typeface.BOLD), 0, headingEnd, flags);
        int start = headingEnd + 1, count = 0;
        while (start < message.length() && message.startsWith("• ", start)) {
            count++;
            int end = message.indexOf('\n', start);
            if (end < 0) end = message.length();
            int arrow = message.indexOf(" → ", start);
            if (arrow > start && arrow + 3 < end) {
                int colon = message.indexOf(": ", start);
                if (colon > start && colon + 2 < arrow) {
                    text.setSpan(new android.text.style.ForegroundColorSpan(muted), colon + 2, arrow, flags);
                }
                text.setSpan(new android.text.style.ForegroundColorSpan(accent), arrow, arrow + 3, flags);
                text.setSpan(new android.text.style.StyleSpan(Typeface.BOLD), arrow + 3, end, flags);
            } else {
                int separator = message.lastIndexOf(" · ", end);
                if (separator > start && separator + 3 < end) {
                    text.setSpan(new android.text.style.StyleSpan(Typeface.BOLD), separator + 3, end, flags);
                }
            }
            start = end + 1;
        }
        text.setSpan(new android.text.style.LeadingMarginSpan.Standard(0, dp(14)), headingEnd + 1,
                Math.min(start, message.length()), flags);
        body.setText(text);
        body.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 14f);
        body.setLineSpacing(dp(4), 1f);
        body.setPaddingRelative(dp(14), dp(12), dp(14), dp(12));
        LayoutParams cardLp = margins(MATCH_PARENT, 0, 4, 0, 6);
        body.setLayoutParams(cardLp);
        colors.add(() -> {
            body.setBackground(outlined(panel, 18, ColorUtils.blendARGB(panel, accent, .24f)));
            body.setTextColor(CustomUiDrawHelper.readableText(ink, panel));
        });
        body.setBackground(outlined(panel, 18, ColorUtils.blendARGB(panel, accent, .24f)));
        body.setTextColor(CustomUiDrawHelper.readableText(ink, panel));
        return count;
    }

    private void bubble(boolean user, String message) {
        TextView speaker = text(13);
        speaker.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) speaker.setAccessibilityHeading(true);
        speaker.setText(getString(user ? R.string.LumaCloudAssistantYou : R.string.LumaCloudAssistantTitle));
        LayoutParams name = margins(WRAP_CONTENT, user ? 0 : 4, 8, user ? 4 : 0, 0);
        name.gravity = user ? endEdge() : startEdge();
        thread.addView(speaker, name);
        colors.add(() -> speaker.setTextColor(user ? floatingMuted : floatingAccent));

        TextView body = text(16);
        body.setText(message);
        body.setTextIsSelectable(true);
        body.setLineSpacing(dp(2), 1f);
        body.setPadding(user ? dp(14) : dp(4), user ? dp(9) : dp(3), user ? dp(14) : dp(4), user ? dp(9) : dp(3));
        LayoutParams params = margins(WRAP_CONTENT, user ? 32 : 0, 3, 0, 4);
        params.gravity = user ? endEdge() : startEdge();
        thread.addView(body, params);
        colors.add(() -> {
            int fill = user ? ColorUtils.blendARGB(page, accent, .14f) : page;
            if (user) body.setBackground(outlined(fill, 20, ColorUtils.blendARGB(fill, accent, .20f)));
            body.setTextColor(user ? CustomUiDrawHelper.readableText(ink, fill) : floatingInk);
        });
    }
}
