package org.telegram.ui;

import static org.telegram.messenger.AndroidUtilities.dp;
import static org.telegram.messenger.LocaleController.getString;

import android.app.Activity;
import android.content.Context;
import android.content.DialogInterface;
import android.content.res.Configuration;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.InsetDrawable;
import android.os.Build;
import android.text.Editable;
import android.text.InputType;
import android.text.Layout;
import android.text.Spannable;
import android.text.style.BackgroundColorSpan;
import android.text.style.ForegroundColorSpan;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.ViewConfiguration;
import android.view.View;
import android.view.ViewParent;
import android.view.WindowManager;
import android.view.accessibility.AccessibilityNodeInfo;
import android.view.inputmethod.EditorInfo;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageButton;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.R;
import org.telegram.messenger.utils.TextWatcherImpl;
import org.telegram.ui.ActionBar.AlertDialog;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Components.CustomUiDrawHelper;
import org.telegram.ui.Components.DialogCapturePolicy;
import org.telegram.ui.Components.LayoutHelper;

/** A single local reading session, reached only through the existing MessageTools eligibility checks. */
final class MessageReader {
    private final ChatActivity host;
    private final String text;
    private final TextView body;
    private int availableWidth, availableHeight;
    private final ReaderMatches matches = new ReaderMatches();
    private final BackgroundColorSpan highlight;
    private final ForegroundColorSpan ink;
    private EditText query;
    private TextView counter;
    private FrameLayout navigation;
    private ImageButton clear, previous, next;
    private AlertDialog dialog;
    private int sizeSp = 26;
    private int beforeSearch = -1;
    private int pendingAnchor = -1;
    private boolean scrollQueued;
    private boolean centerPending;
    private int enterKey;
    private int enterDevice;
    private long enterDownTime;
    private int enterModifiers;

    MessageReader(ChatActivity host, String text) {
        this.host = host;
        this.text = text;
        int selection = CustomUiDrawHelper.readableText(host.getThemedColor(Theme.key_dialogButton),
                host.getThemedColor(Theme.key_dialogBackground));
        highlight = new BackgroundColorSpan(selection);
        ink = new ForegroundColorSpan(CustomUiDrawHelper.contrastText(selection));
        body = new TextView(host.getParentActivity());
        body.setTextColor(host.getThemedColor(Theme.key_dialogTextBlack));
        body.setText(text, TextView.BufferType.SPANNABLE);
        body.setSaveEnabled(false);
        body.setTextSize(TypedValue.COMPLEX_UNIT_SP, sizeSp);
    }

    void show() {
        LinearLayout search = searchBar(body.getContext());
        AlertDialog.Builder builder = new AlertDialog.Builder(host.getParentActivity(), host.getResourceProvider())
                .setTopView(search)
                .setView(body)
                .setNeutralButton("A−", (d, i) -> resize(-2))
                .setNegativeButton(getString(R.string.Close), (d, i) -> d.dismiss())
                .setPositiveButton("A+", (d, i) -> resize(2));
        // A fixed header keeps the controls reachable when the message scrolls.
        builder.setTopViewAspectRatio(-1);
        // Keep the 16dp gap above a standalone custom view inside the search header,
        // so it can disappear if the user later shrinks the same window.
        builder.setItems(new String[0], null);
        dialog = builder.create();
        dialog.setDismissDialogByButtons(false);
        dialog.setOnKeyListener((d, key, event) -> shortcut(key, event));
        DialogCapturePolicy.inherit(dialog, host.getParentActivity());
        if (host.showDialog(dialog) == null) return;
        ModActionKeys.enableButtons(dialog);
        dialog.setFocusable(true);
        ScrollView scroll = viewport();
        if (scroll != null) {
            scroll.setOnTouchListener(new PinchZoom());
            scroll.setOnScrollChangeListener((v, x, y, oldX, oldY) -> search.invalidate());
            View.OnLayoutChangeListener reflow = (v, l, t, r, b, ll, tt, rr, bb) -> search.invalidate();
            scroll.addOnLayoutChangeListener(reflow);
            body.addOnLayoutChangeListener(reflow);
        }
        View buttons = dialog.getButtonsLayout();
        if (buttons != null && body.getResources().getConfiguration().screenHeightDp < 260) {
            buttons.setPadding(dp(8), 0, dp(8), 0);
        }
        if (dialog.getWindow() != null) {
            dialog.getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE
                    | WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN);
        }
        View smaller = dialog.getButton(DialogInterface.BUTTON_NEUTRAL);
        if (smaller != null) smaller.setContentDescription(getString(R.string.ModFontSmaller));
        View larger = dialog.getButton(DialogInterface.BUTTON_POSITIVE);
        if (larger != null) larger.setContentDescription(getString(R.string.ModFontLarger));
    }

    private boolean shortcut(int key, KeyEvent event) {
        boolean find = key == KeyEvent.KEYCODE_F && event.hasModifiers(KeyEvent.META_CTRL_ON);
        boolean repeat = key == KeyEvent.KEYCODE_F3 && (event.hasNoModifiers() || event.hasModifiers(KeyEvent.META_SHIFT_ON));
        if (!find && !repeat) return false;
        if (event.getAction() == KeyEvent.ACTION_DOWN && !event.isCanceled() && event.getRepeatCount() == 0
                && dialog.isShowing() && !dialog.isDismissed() && !host.isFinished && !host.isPaused()) {
            enterKey = KeyEvent.KEYCODE_UNKNOWN;
            if (find || matches.count() == 0) {
                query.requestFocus();
                query.selectAll();
            } else {
                navigate(!event.isShiftPressed());
            }
        }
        return true;
    }

    private LinearLayout searchBar(Context context) {
        LinearLayout input = new LinearLayout(context);
        LinearLayout bar = new LinearLayout(context) {
            private final Paint strip = new Paint(Paint.ANTI_ALIAS_FLAG);

            @Override
            public void onDrawForeground(Canvas canvas) {
                super.onDrawForeground(canvas);
                ScrollView scroll = viewport();
                if (scroll == null || scroll.getChildCount() == 0) return;
                int visible = scroll.getHeight() - scroll.getPaddingTop() - scroll.getPaddingBottom();
                int range = scroll.getChildAt(0).getHeight() - visible;
                if (range <= 0 || visible <= 0) return;
                float inset = dp(12);
                float width = getWidth() - 2 * inset;
                if (width <= 0) return;
                float fraction = Math.max(0f, Math.min(1f, (float) scroll.getScrollY() / range));
                float amount = Math.round(fraction * width);
                float top = getHeight() - dp(2);
                strip.setColor(highlight.getBackgroundColor());
                strip.setAlpha(44);
                canvas.drawRoundRect(inset, top, inset + width, getHeight(), dp(1), dp(1), strip);
                if (amount <= 0) return;
                strip.setAlpha(255);
                float left = LocaleController.isRTL ? inset + width - amount : inset;
                canvas.drawRoundRect(left, top, left + amount, getHeight(), dp(1), dp(1), strip);
            }

            @Override
            protected void onConfigurationChanged(Configuration configuration) {
                // TextView discards its Layout on a configuration change.
                preserveLocation();
                super.onConfigurationChanged(configuration);
            }

            @Override
            protected void onMeasure(int widthSpec, int heightSpec) {
                // AlertDialog measures the top view including its own shadow padding.
                if (getParent() instanceof View frame) {
                    int width = MeasureSpec.getSize(widthSpec) - frame.getPaddingLeft() - frame.getPaddingRight();
                    widthSpec = MeasureSpec.makeMeasureSpec(Math.max(0, width), MeasureSpec.EXACTLY);
                }
                adjustViewport(this, input, MeasureSpec.getSize(widthSpec), MeasureSpec.getSize(heightSpec));
                super.onMeasure(widthSpec, heightSpec);
            }
        };
        bar.setWillNotDraw(false);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setLayoutDirection(LocaleController.isRTL ? View.LAYOUT_DIRECTION_RTL : View.LAYOUT_DIRECTION_LTR);
        bar.setFocusableInTouchMode(true);
        bar.requestFocus();
        input.setGravity(Gravity.CENTER_VERTICAL);
        bar.addView(input, LayoutHelper.createLinear(0, LayoutHelper.WRAP_CONTENT, 1f, 10, 0, 0, 0));
        query = new EditText(context) {
            @Override public void onWindowFocusChanged(boolean hasWindowFocus) {
                super.onWindowFocusChanged(hasWindowFocus);
                if (!hasWindowFocus) enterKey = KeyEvent.KEYCODE_UNKNOWN;
            }
        };
        query.setHint(getString(R.string.ModReaderFind));
        query.setTextColor(host.getThemedColor(Theme.key_dialogSearchText));
        query.setHintTextColor(host.getThemedColor(Theme.key_dialogSearchHint));
        query.setSingleLine(true);
        query.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        query.setMinHeight(dp(48));
        query.setBackground(null);
        query.setPadding(dp(10), dp(4), dp(4), dp(4));
        query.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        query.setSaveEnabled(false);
        int options = EditorInfo.IME_ACTION_SEARCH | EditorInfo.IME_FLAG_NO_FULLSCREEN | EditorInfo.IME_FLAG_NO_EXTRACT_UI;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            options |= EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING;
            query.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO);
        }
        query.setImeOptions(options);
        input.addView(query, LayoutHelper.createLinear(0, LayoutHelper.WRAP_CONTENT, 1f));
        clear = button(input, R.drawable.msg_close, R.string.ModReaderClear, v -> query.setText(""));
        ModActionKeys.bind(clear);
        clear.setVisibility(View.GONE);
        navigation = new FrameLayout(context);
        bar.addView(navigation, LayoutHelper.createLinear(96, 48));
        LinearLayout arrows = new LinearLayout(context);
        navigation.addView(arrows);
        previous = button(arrows, R.drawable.caption_arrow_up, R.string.ModReaderPrevious, v -> navigate(false));
        next = button(arrows, R.drawable.caption_arrow_down, R.string.ModReaderNext, v -> navigate(true));
        edgeAction(previous, false, R.string.ModReaderFirst);
        edgeAction(next, true, R.string.ModReaderLast);
        counter = new TextView(context);
        counter.setMaxLines(1);
        counter.setIncludeFontPadding(false);
        counter.setTextDirection(View.TEXT_DIRECTION_LTR);
        counter.setGravity(Gravity.CENTER_HORIZONTAL);
        counter.setTextColor(host.getThemedColor(Theme.key_dialogTextGray));
        counter.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        navigation.addView(counter, new FrameLayout.LayoutParams(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));
        navigation.setVisibility(View.GONE);
        setNavigationEnabled(false);
        query.addTextChangedListener(new TextWatcherImpl() {
            @Override public void afterTextChanged(Editable s) { search(s); }
        });
        // A hardware Shift+Enter would otherwise insert a newline, and older platforms
        // do not forward numpad Enter to the editor action listener.
        query.setOnFocusChangeListener((v, focused) -> {
            if (!focused) enterKey = KeyEvent.KEYCODE_UNKNOWN;
        });
        query.setOnKeyListener((v, key, event) -> enter(event));
        query.setOnEditorActionListener((v, action, event) -> {
            if (event != null) return enter(event);
            if (action != EditorInfo.IME_ACTION_SEARCH && action != EditorInfo.IME_ACTION_DONE) return false;
            enterKey = KeyEvent.KEYCODE_UNKNOWN;
            AndroidUtilities.hideKeyboard(query);
            if (matches.count() > 0) reveal(matches.start(), true);
            return true;
        });
        return bar;
    }

    // Telegram measures the search header before the scrolling text. Capture a text
    // offset here, while it still belongs to the old line wrapping, not a pixel scroll.
    private void adjustViewport(LinearLayout bar, View input, int width, int height) {
        if (width <= 0 || height <= 0 || width == availableWidth && height == availableHeight) return;
        preserveLocation();
        int oldHeight = availableHeight;
        availableWidth = width;
        availableHeight = height;
        // The clear button and two 48dp targets can leave no editable pixels
        // in a narrow split pane. Stack navigation only if a line still fits.
        boolean stack = width < dp(224) && height >= dp(224);
        boolean moved = stack != (bar.getOrientation() == LinearLayout.VERTICAL);
        if (moved) {
            bar.setOrientation(stack ? LinearLayout.VERTICAL : LinearLayout.HORIZONTAL);
            LinearLayout.LayoutParams field = (LinearLayout.LayoutParams) input.getLayoutParams();
            field.width = stack ? LayoutHelper.MATCH_PARENT : 0;
            field.weight = stack ? 0f : 1f;
            field.rightMargin = stack ? dp(10) : 0;
            ((LinearLayout.LayoutParams) navigation.getLayoutParams()).gravity = stack ? Gravity.CENTER_HORIZONTAL : -1;
        }
        boolean compact = height < dp(260);
        if (oldHeight == 0 || moved || compact != (oldHeight < dp(260))) {
            int gap = compact ? 0 : dp(8);
            ((LinearLayout.LayoutParams) input.getLayoutParams()).topMargin = gap;
            ((LinearLayout.LayoutParams) navigation.getLayoutParams()).topMargin = stack ? 0 : gap;
            View buttons = dialog.getButtonsLayout();
            if (buttons != null && buttons.getPaddingTop() != gap) {
                buttons.setPadding(dp(8), gap, dp(8), gap);
                // The button row was already measured during this pass.
                buttons.post(buttons::requestLayout);
            }
        }
        boolean veryShort = height < dp(stack ? 256 : 208);
        if (oldHeight == 0 || moved || veryShort != (oldHeight < dp(stack ? 256 : 208))) {
            body.setPadding(dp(24), veryShort ? 0 : dp(8), dp(24), dp(12));
            body.setLineSpacing(0, veryShort ? 1f : 1.1f);
            // In tiny windows keep the progress strip inside the field's touch area.
            bar.setPadding(0, 0, 0, veryShort ? 0 : dp(20));
            Drawable field = Theme.createRoundRectDrawable(dp(14), host.getThemedColor(Theme.key_dialogSearchBackground));
            input.setBackground(veryShort ? new InsetDrawable(field, 0, 0, 0, dp(4)) : field);
            input.setPadding(0, 0, 0, 0);
        }
    }

    private void preserveLocation() {
        if (availableWidth > 0 && pendingAnchor < 0 && body.getLayout() != null) {
            pendingAnchor = resizeAnchor();
            centerPending = pendingAnchor == matches.start();
            queueReveal();
        }
    }

    private boolean enter(KeyEvent event) {
        int key = event.getKeyCode();
        if (key != KeyEvent.KEYCODE_ENTER && key != KeyEvent.KEYCODE_NUMPAD_ENTER) return false;
        if (event.getAction() == KeyEvent.ACTION_DOWN && event.getRepeatCount() == 0) {
            enterModifiers = event.isShiftPressed() ? KeyEvent.META_SHIFT_ON : 0;
            enterKey = canNavigate() && !event.isCanceled() && event.hasModifiers(enterModifiers)
                    ? key : KeyEvent.KEYCODE_UNKNOWN;
            enterDevice = event.getDeviceId();
            enterDownTime = event.getDownTime();
        } else if (event.getAction() == KeyEvent.ACTION_UP && key == enterKey
                && event.getDeviceId() == enterDevice && event.getDownTime() == enterDownTime) {
            enterKey = KeyEvent.KEYCODE_UNKNOWN;
            if (!event.isCanceled() && event.hasModifiers(enterModifiers)) navigate(enterModifiers == 0);
        }
        return true;
    }

    private ImageButton button(LinearLayout parent, int icon, int label, View.OnClickListener action) {
        ImageButton button = new ImageButton(parent.getContext());
        button.setImageResource(icon);
        button.setColorFilter(host.getThemedColor(Theme.key_dialogButton));
        button.setContentDescription(getString(label));
        button.setBackground(Theme.getRoundRectSelectorDrawable(dp(12), host.getThemedColor(Theme.key_dialogButtonSelector)));
        button.setOnClickListener(action);
        parent.addView(button, LayoutHelper.createLinear(48, 48));
        return button;
    }

    private void edgeAction(ImageButton button, boolean last, int label) {
        // The click may still be queued when a hardware key-up arrives.
        button.setOnTouchListener((v, event) -> {
            if (event.getActionMasked() == MotionEvent.ACTION_UP && v.isPressed()) {
                enterKey = KeyEvent.KEYCODE_UNKNOWN;
            }
            return false;
        });
        button.setOnLongClickListener(v -> {
            if (canNavigate()) {
                matches.edge(last);
                displayMatch();
            }
            return true;
        });
        ModActionKeys.bindLongPress(button);
        button.setAccessibilityDelegate(new View.AccessibilityDelegate() {
            @Override public void onInitializeAccessibilityNodeInfo(View host, AccessibilityNodeInfo info) {
                super.onInitializeAccessibilityNodeInfo(host, info);
                if (host.isEnabled()) {
                    info.addAction(new AccessibilityNodeInfo.AccessibilityAction(
                            AccessibilityNodeInfo.ACTION_LONG_CLICK, getString(label)));
                }
            }
        });
    }

    private void setNavigationEnabled(boolean enabled) {
        previous.setEnabled(enabled);
        next.setEnabled(enabled);
        previous.setAlpha(enabled ? 1f : .4f);
        next.setAlpha(enabled ? 1f : .4f);
    }

    private static void cancelTap(View button) {
        button.cancelPendingInputEvents();
        button.setPressed(false);
    }

    private void search(Editable input) {
        // Queued taps from the previous query must not erase the new text or skip the first hit.
        enterKey = KeyEvent.KEYCODE_UNKNOWN;
        cancelTap(clear);
        cancelTap(previous);
        cancelTap(next);
        boolean empty = input == null || input.length() == 0;
        if (!empty) {
            // An IME may clear and replace the query before the old reading position is restored.
            if (beforeSearch < 0) beforeSearch = pendingAnchor >= 0 ? pendingAnchor : firstVisible();
            pendingAnchor = -1;
        }
        clear.setVisibility(empty ? View.GONE : View.VISIBLE);
        matches.find(text, input);
        query.setError(matches.tooLong()
                ? LocaleController.formatString(R.string.ModReaderLong, ReaderMatches.MAX_QUERY) : null);
        navigation.setVisibility(empty ? View.GONE : View.VISIBLE);
        setNavigationEnabled(matches.count() != 0);
        displayMatch();
        if (empty && beforeSearch >= 0) {
            reveal(beforeSearch, false);
            beforeSearch = -1;
        }
    }

    private boolean canNavigate() {
        return matches.count() > 0 && dialog.isShowing() && !dialog.isDismissed()
                && !host.isFinished && !host.isPaused();
    }

    private void navigate(boolean forward) {
        if (!canNavigate()) return;
        matches.move(forward);
        displayMatch();
    }

    private void displayMatch() {
        // A touch, mouse or accessibility action supersedes a pending Enter.
        enterKey = KeyEvent.KEYCODE_UNKNOWN;
        Spannable rendered = (Spannable) body.getText();
        rendered.removeSpan(highlight);
        rendered.removeSpan(ink);
        if (matches.count() == 0) {
            position("0");
            counter.setContentDescription(getString(R.string.ModReaderEmpty));
            return;
        }
        rendered.setSpan(highlight, matches.start(), matches.end(), Spannable.SPAN_EXCLUSIVE_EXCLUSIVE);
        rendered.setSpan(ink, matches.start(), matches.end(), Spannable.SPAN_EXCLUSIVE_EXCLUSIVE);
        position(matches.number() + "/" + matches.count());
        counter.setContentDescription(LocaleController.formatString(R.string.ModReaderMatch, matches.number(), matches.count()));
        reveal(matches.start(), true);
    }

    private void position(String label) {
        counter.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        float width = counter.getPaint().measureText(label);
        if (width > dp(94)) {
            counter.setTextSize(TypedValue.COMPLEX_UNIT_PX, (float) Math.floor(counter.getTextSize() * dp(94) / width));
        }
        counter.setText(label);
        int padding = Math.min(dp(30), counter.getLineHeight());
        previous.setPadding(0, padding, 0, 0);
        next.setPadding(0, padding, 0, 0);
    }

    /** Leave one-finger scrolling and touch exploration to Android. The platform scale detector
     * needs a wide span in both directions, which leaves almost no travel in a narrow dialog. */
    private final class PinchZoom implements View.OnTouchListener {
        private final int slop = 2 * ViewConfiguration.get(body.getContext()).getScaledTouchSlop();
        private float start;
        private int size, anchor;
        private boolean claimed;

        private boolean canZoom() {
            Activity activity = host.getParentActivity();
            return activity != null && activity == body.getContext() && !activity.isFinishing() && !activity.isDestroyed()
                    && dialog.isShowing() && !dialog.isDismissed() && !host.isFinished && !host.isPaused()
                    && !AndroidUtilities.isAccessibilityScreenReaderEnabled();
        }

        @Override public boolean onTouch(View view, MotionEvent event) {
            int action = event.getActionMasked();
            if (action == MotionEvent.ACTION_DOWN) claimed = false;
            if (event.getPointerCount() != 2 || action == MotionEvent.ACTION_CANCEL
                    || action == MotionEvent.ACTION_POINTER_UP || !canZoom()) {
                start = 0;
                return claimed;
            }
            float span = (float) Math.hypot(event.getX(1) - event.getX(0), event.getY(1) - event.getY(0));
            if (action == MotionEvent.ACTION_POINTER_DOWN && !claimed
                    && event.getToolType(0) == MotionEvent.TOOL_TYPE_FINGER
                    && event.getToolType(1) == MotionEvent.TOOL_TYPE_FINGER) {
                start = span;
                size = sizeSp;
            } else if (action == MotionEvent.ACTION_MOVE && start > 0) {
                float delta = span - start;
                if (!claimed) {
                    if (Math.abs(delta) <= slop) return false;
                    claimed = true;
                    anchor = resizeAnchor();
                    // End ScrollView's drag without flinging as the last finger lifts.
                    MotionEvent cancel = MotionEvent.obtain(event);
                    cancel.setAction(MotionEvent.ACTION_CANCEL);
                    try {
                        view.onTouchEvent(cancel);
                    } finally {
                        cancel.recycle();
                    }
                }
                float distance = Math.copySign(Math.max(0, Math.abs(delta) - slop), delta);
                int value = 2 * Math.round(size * (1f + distance / Math.max(1f, Math.max(dp(72), start))) / 2f);
                applySize(Math.max(18, Math.min(48, value)), anchor);
            }
            return claimed;
        }
    }

    private int resizeAnchor() {
        ScrollView scroll = viewport();
        Layout layout = body.getLayout();
        if (matches.count() > 0 && layout != null && scroll != null) {
            int y = textTop(scroll) + layout.getLineTop(layout.getLineForOffset(matches.start())) - scroll.getScrollY();
            if (y >= 0 && y < scroll.getHeight()) return matches.start();
        }
        return firstVisible();
    }

    private void resize(int delta) {
        applySize(Math.max(18, Math.min(48, sizeSp + delta)), resizeAnchor());
    }

    private void applySize(int value, int anchor) {
        if (value == sizeSp) return;
        sizeSp = value;
        body.setTextSize(TypedValue.COMPLEX_UNIT_SP, sizeSp);
        View smaller = dialog.getButton(DialogInterface.BUTTON_NEUTRAL);
        View larger = dialog.getButton(DialogInterface.BUTTON_POSITIVE);
        if (smaller != null) {
            if (sizeSp == 18) cancelTap(smaller);
            smaller.setEnabled(sizeSp > 18);
        }
        if (larger != null) {
            if (sizeSp == 48) cancelTap(larger);
            larger.setEnabled(sizeSp < 48);
        }
        reveal(anchor, anchor == matches.start());
    }

    private ScrollView viewport() {
        for (ViewParent p = body.getParent(); p != null; p = p.getParent()) {
            if (p instanceof ScrollView scroll) return scroll;
        }
        return null;
    }

    private int textTop(ScrollView scroll) {
        int[] location = new int[2];
        body.getLocationInWindow(location);
        int top = location[1] + body.getTotalPaddingTop();
        scroll.getLocationInWindow(location);
        return top - location[1] + scroll.getScrollY();
    }

    private int firstVisible() {
        ScrollView scroll = viewport();
        Layout layout = body.getLayout();
        if (scroll == null || layout == null) return Math.max(0, pendingAnchor);
        int line = layout.getLineForVertical(Math.max(0, scroll.getScrollY() - textTop(scroll)));
        return layout.getLineStart(line);
    }

    private void reveal(int offset, boolean centered) {
        pendingAnchor = offset;
        centerPending = centered;
        ScrollView scroll = viewport();
        if (scroll != null && !scroll.isLayoutRequested() && !body.isLayoutRequested() && body.getLayout() != null) {
            scrollToAnchor();
        } else {
            queueReveal();
        }
    }

    private void queueReveal() {
        if (!scrollQueued) {
            // Coalesce rapid typing, font and keyboard geometry changes into the final request.
            scrollQueued = true;
            AndroidUtilities.doOnPreDraw(body, () -> {
                scrollQueued = false;
                scrollToAnchor();
            });
            body.getRootView().invalidate();
        }
    }

    private void scrollToAnchor() {
        if (pendingAnchor < 0 || !body.isAttachedToWindow() || dialog.isDismissed()) return;
        ScrollView scroll = viewport();
        Layout layout = body.getLayout();
        if (scroll == null || layout == null) return;
        int line = layout.getLineForOffset(Math.min(pendingAnchor, layout.getText().length()));
        int y = textTop(scroll) + layout.getLineTop(line);
        if (centerPending) {
            int room = scroll.getHeight() - layout.getLineBottom(line) + layout.getLineTop(line);
            y -= Math.max(0, room) / 3;
        }
        scroll.scrollTo(0, pendingAnchor == 0 ? 0 : Math.max(0, y));
        pendingAnchor = -1;
    }
}
