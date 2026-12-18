package org.telegram.ui;

import static org.telegram.messenger.AndroidUtilities.dp;

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.StateListDrawable;
import android.os.Build;
import android.util.StateSet;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.accessibility.AccessibilityNodeInfo;
import android.view.inputmethod.EditorInfo;
import android.widget.BaseAdapter;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.ScrollView;
import android.widget.TextView;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.R;
import org.telegram.messenger.Utilities;
import org.telegram.messenger.forkgram.CustomUiConfig;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Components.CustomUiDrawHelper;

import java.util.ArrayList;

/** Shared by the appearance studio and mod settings. Choosing a result only navigates. */
final class StudioSearchList extends FrameLayout {
    interface CloseGuard {
        boolean isCurrent();
    }

    /** Local to one screen; never intercept keys at the Activity or Window level. */
    static final class FindShortcut implements View.OnKeyListener {
        private final CloseGuard active;
        private final Runnable find;

        FindShortcut(CloseGuard active, Runnable find) {
            this.active = active;
            this.find = find;
        }

        @Override
        public boolean onKey(View source, int key, KeyEvent event) {
            return handle(source, event);
        }

        boolean handle(View source, KeyEvent event) {
            if (event.getKeyCode() != KeyEvent.KEYCODE_F || event.getAction() != KeyEvent.ACTION_DOWN
                    || !event.hasModifiers(KeyEvent.META_CTRL_ON)
                    || (event.getFlags() & KeyEvent.FLAG_SOFT_KEYBOARD) != 0) return false;
            // A held shortcut must not type a literal F, even if a dialog just covered the editor.
            if (!source.isEnabled() || !source.isShown() || !source.hasWindowFocus() || !active.isCurrent()) {
                return source instanceof EditText && source.isFocused();
            }
            if (event.getRepeatCount() == 0 && !event.isCanceled()) find.run();
            return true;
        }
    }

    private ListView list;
    private boolean touchingResults;
    private int accent;
    private final ScrollView empty;
    private final TextView emptyText;
    private int emptyMessage;
    private final Results adapter;
    private final SettingsSearchIndex index;
    private EditText input;
    private boolean openingDestination;
    private int queryRevision;
    private int pressedRevision;
    private int pressedKey = KeyEvent.KEYCODE_UNKNOWN;
    private int pressedDevice;
    private long pressedAt;

    StudioSearchList(Context context, int accent, Utilities.Callback<StudioEntry> select) {
        this(context, accent, studioIndex(select));
    }

    StudioSearchList(Context context, int accent, Theme.ResourcesProvider provider, Utilities.Callback<StudioEntry> select) {
        this(context, accent, studioIndex(select), provider);
    }

    private static SettingsSearchIndex studioIndex(Utilities.Callback<StudioEntry> select) {
        SettingsSearchIndex index = new SettingsSearchIndex();
        String requiresCustom = CustomUiConfig.isCustomMode() ? ""
                : LocaleController.getString(R.string.CustomStudioSearchRequiresCustom);
        for (StudioEntry entry : StudioEntry.values()) {
            String note = entry.category == CustomInterfaceStudioActivity.CAT_WALLPAPER ? "" : requiresCustom;
            index.add(entry.title(), entry.path(), entry.section == null, entry.searchAliases(), note, () -> select.run(entry));
        }
        return index;
    }

    // Configure before ActionBar opens the IME. This is a local, ephemeral search field.
    static void configureInput(EditText input) {
        int imeOptions = EditorInfo.IME_ACTION_SEARCH | EditorInfo.IME_FLAG_NO_FULLSCREEN
                | EditorInfo.IME_FLAG_NO_EXTRACT_UI;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            imeOptions |= EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING;
        }
        input.setImeOptions(imeOptions);
        input.setGravity((input.getGravity() & ~Gravity.RELATIVE_HORIZONTAL_GRAVITY_MASK) | leadingGravity());
        input.setTextAlignment(TEXT_ALIGNMENT_GRAVITY);
        input.setSaveEnabled(false);
        input.setTextSize(TypedValue.COMPLEX_UNIT_SP, 18);
        input.setMinHeight(dp(36));
        ViewGroup.LayoutParams params = input.getLayoutParams();
        if (params != null) {
            params.height = LayoutParams.WRAP_CONTENT;
            input.setLayoutParams(params);
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            input.setImportantForAutofill(IMPORTANT_FOR_AUTOFILL_NO);
        }
        if (input.getId() == NO_ID) input.setId(View.generateViewId());
    }

    @SuppressLint("RtlHardcoded")
    private static int leadingGravity() {
        // Telegram mirrors individual screens itself; its manifest opts out of Android RTL.
        return LocaleController.isRTL ? Gravity.RIGHT : Gravity.LEFT;
    }

    private static int trailingScrollbar() {
        return LocaleController.isRTL ? SCROLLBAR_POSITION_LEFT : SCROLLBAR_POSITION_RIGHT;
    }

    private final Theme.ResourcesProvider colorProvider;
    private boolean colorsReady;
    private int oldSurface, oldPrimary, oldSecondary, oldSelector;

    StudioSearchList(Context context, int accent, SettingsSearchIndex index) {
        this(context, accent, index, null);
    }

    StudioSearchList(Context context, int accent, SettingsSearchIndex index, Theme.ResourcesProvider provider) {
        super(context);
        this.index = index;
        this.colorProvider = provider;
        setLayoutDirection(LocaleController.isRTL ? LAYOUT_DIRECTION_RTL : LAYOUT_DIRECTION_LTR);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            setAccessibilityPaneTitle(LocaleController.getString(R.string.CustomStudioSearchResults));
        }

        // At large font sizes and with a landscape keyboard, the message must still fit or scroll.
        emptyText = new TextView(context);
        emptyText.setGravity(Gravity.CENTER);
        emptyText.setPadding(dp(16), dp(12), dp(16), dp(12));
        emptyText.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        emptyText.setAccessibilityLiveRegion(ACCESSIBILITY_LIVE_REGION_POLITE);
        empty = new ScrollView(context);
        empty.setFillViewport(true);
        empty.setVerticalScrollbarPosition(trailingScrollbar());
        empty.addView(emptyText, new FrameLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));
        addView(empty, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));

        adapter = new Results();
        createList(context);
        refreshColors(accent);
        search("");
    }

    private void createList(Context context) {
        list = new ListView(context) {
            @Override
            public boolean dispatchTouchEvent(MotionEvent event) {
                if (this == list) {
                    int action = event.getActionMasked();
                    if (action == MotionEvent.ACTION_DOWN) touchingResults = true;
                    if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) touchingResults = false;
                }
                // Observe the gesture only; ListView still handles scrolling, clicks and accessibility.
                return super.dispatchTouchEvent(event);
            }
        };
        list.setId(View.generateViewId());
        list.setDivider(null);
        list.setVerticalScrollbarPosition(trailingScrollbar());
        list.setItemsCanFocus(false);
        list.setDrawSelectorOnTop(true);
        list.setEmptyView(empty);
        list.setOnItemClickListener((parent, view, position, id) -> {
            if (parent == list && input != null && view instanceof Row row && row.boundResult.id == id) {
                openingDestination = true;
                if (!index.select(position, row.boundResult)) openingDestination = false;
            }
        });
        list.setAdapter(adapter);
        addView(list, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));
    }

    private boolean replaceListWithPendingTouch() {
        // AbsListView can post a click after ACTION_UP, looking up the row again by position.
        // If that gesture (or its pressed-state callback) is still live, detach its list before
        // rebinding. The old view can never activate a row from the replacement.
        if (!touchingResults && !list.isPressed()) return false;
        ListView old = list;
        int up = old.getNextFocusUpId();
        boolean focused = old.hasFocus() && !old.isInTouchMode();
        old.setOnItemClickListener(null);
        old.cancelPendingInputEvents();
        removeView(old);
        old.setEmptyView(null);
        old.setAdapter(null);
        touchingResults = false;
        adapter.setRows(index);
        createList(old.getContext());
        list.setSelector(resultSelector(accent, oldSurface, oldSelector));
        list.setNextFocusUpId(up);
        if (focused) list.requestFocus();
        return true;
    }

    void refreshColors(int accent) {
        int surface = Theme.getColor(Theme.key_windowBackgroundWhite, colorProvider);
        int primary = Theme.getColor(Theme.key_windowBackgroundWhiteBlackText, colorProvider);
        int secondary = Theme.getColor(Theme.key_windowBackgroundWhiteGrayText, colorProvider);
        int selector = Theme.getColor(Theme.key_listSelector, colorProvider);
        if (colorsReady && accent == this.accent && surface == oldSurface && primary == oldPrimary
                && secondary == oldSecondary && selector == oldSelector) return;
        colorsReady = true;
        this.accent = accent;
        oldSurface = surface;
        oldPrimary = primary;
        oldSecondary = secondary;
        oldSelector = selector;
        setBackgroundColor(surface);
        emptyText.setTextColor(CustomUiDrawHelper.readableText(secondary, surface));
        adapter.titleColor = CustomUiDrawHelper.readableText(primary, surface);
        adapter.pathColor = CustomUiDrawHelper.readableText(accent, surface);
        list.setSelector(resultSelector(accent, surface, selector));
        // Theme transitions may tint every frame. Repaint attached rows without a data rebind
        // or a new selection, so the current scroll, press and accessibility focus stay intact.
        for (int i = 0; i < list.getChildCount(); i++) {
            if (list.getChildAt(i) instanceof Row row) row.setColors(adapter.titleColor, adapter.pathColor);
        }
    }

    private static StateListDrawable resultSelector(int accent, int surface, int ripple) {
        // An outline makes hardware focus visible even when the theme ripple is very faint.
        GradientDrawable outline = new GradientDrawable();
        outline.setColor(Color.TRANSPARENT);
        outline.setCornerRadius(dp(7));
        outline.setStroke(dp(2), CustomUiDrawHelper.ensureContrast(accent, surface, 3));
        StateListDrawable selector = new StateListDrawable();
        selector.addState(new int[]{android.R.attr.state_focused}, outline);
        selector.addState(StateSet.WILD_CARD,
                Theme.createSelectorDrawable(ripple, Theme.RIPPLE_MASK_ALL));
        return selector;
    }

    void focusQuery() {
        // A pending Enter or Down from the previous focus must not open a result on release.
        pressedKey = KeyEvent.KEYCODE_UNKNOWN;
        if (input != null && input.isShown() && input.requestFocus() && input.length() > 0) input.selectAll();
    }

    void bindInput(EditText field) {
        bindInput(field, null);
    }

    void bindInput(EditText field, FindShortcut findShortcut) {
        input = field;
        list.setNextFocusUpId(field.getId());
        field.setOnKeyListener((v, key, event) ->
                (findShortcut != null && findShortcut.handle(v, event)) || onInputKey(v, key, event));
        field.setOnEditorActionListener((v, action, event) -> {
            if (event != null || (action != EditorInfo.IME_ACTION_SEARCH && action != EditorInfo.IME_ACTION_DONE)) {
                return false;
            }
            submit();
            return true;
        });
    }

    private boolean onInputKey(View field, int key, KeyEvent event) {
        boolean toList = key == KeyEvent.KEYCODE_DPAD_DOWN;
        if (!toList && key != KeyEvent.KEYCODE_ENTER && key != KeyEvent.KEYCODE_NUMPAD_ENTER
                && key != KeyEvent.KEYCODE_SEARCH) {
            return false;
        }
        if (event.getAction() == KeyEvent.ACTION_DOWN && event.getRepeatCount() == 0) {
            if (!event.hasNoModifiers() || toList && index.size() == 0) return false;
            pressedKey = key;
            pressedDevice = event.getDeviceId();
            pressedAt = event.getDownTime();
            pressedRevision = queryRevision;
            return true;
        }
        if (key != pressedKey || event.getDeviceId() != pressedDevice || event.getDownTime() != pressedAt) return false;
        if (event.getAction() == KeyEvent.ACTION_UP) {
            pressedKey = KeyEvent.KEYCODE_UNKNOWN;
            // Consume both ends: a stray UP or a query changed while held must not choose a setting.
            if (!event.isCanceled() && event.hasNoModifiers() && queryRevision == pressedRevision) {
                if (toList) {
                    AndroidUtilities.hideKeyboard(field);
                    focusResults();
                } else {
                    submit();
                }
            }
        }
        return true;
    }

    void unbindInput() {
        if (input == null) return;
        input.setOnKeyListener(null);
        input.setOnEditorActionListener(null);
        input = null;
        pressedKey = KeyEvent.KEYCODE_UNKNOWN;
    }

    void finishSearch(View trigger, CloseGuard guard) {
        EditText field = input;
        unbindInput();
        // The caller has already unlinked the results from the ActionBar listener.
        if (field != null) field.setText("");
        // On Back, return to the search button. A selection gets its focus from the destination.
        if (!openingDestination && trigger.isShown()) {
            if (!trigger.isInTouchMode()) trigger.requestFocus();
            if (AndroidUtilities.isAccessibilityScreenReaderEnabled()) {
                // The native ActionBar still hides its editor after onSearchCollapse returns.
                AndroidUtilities.doOnPreDraw(trigger, () -> trigger.post(() -> {
                    if (guard.isCurrent() && trigger.isShown()
                            && AndroidUtilities.isAccessibilityScreenReaderEnabled()) {
                        trigger.performAccessibilityAction(AccessibilityNodeInfo.ACTION_ACCESSIBILITY_FOCUS, null);
                    }
                }));
            }
        }
    }

    void search(CharSequence text) {
        queryRevision++;
        index.search(text);
        if (!adapter.hasSameRows(index)) {
            if (!replaceListWithPendingTouch()) {
                adapter.setRows(index);
                adapter.notifyDataSetChanged();
            }
            if (index.size() > 0) list.setSelection(0);
        }
        int message = index.size() > 0 ? 0
                : index.isQueryTooLong() ? R.string.CustomStudioSearchTooLong : R.string.CustomStudioNoResults;
        if (message != emptyMessage) {
            // Only announce a change in state, not every extra unmatched character.
            emptyMessage = message;
            empty.scrollTo(0, 0);
            emptyText.setText(message == 0 ? null : LocaleController.getString(message));
        }
    }

    void submit() {
        if (input == null || index.size() == 0) return;
        openingDestination = true;
        if (index.submit()) return;
        openingDestination = false;
        // Ambiguous (or blank) search: keep the results open without choosing for the user.
        AndroidUtilities.hideKeyboard(input);
        focusResults();
    }

    private void focusResults() {
        if (index.size() == 0) return;
        list.setSelection(0);
        if (!isInTouchMode()) list.requestFocus();
        if (!AndroidUtilities.isAccessibilityScreenReaderEnabled()) return;
        SettingsSearchIndex.Result expected = index.get(0);
        ListView focusedList = list;
        AndroidUtilities.doOnPreDraw(focusedList, () -> {
            if (list != focusedList || !focusedList.isShown() || index.size() == 0 || index.get(0) != expected) return;
            View first = focusedList.getChildAt(0);
            if (first instanceof Row row && row.boundResult == expected) {
                first.performAccessibilityAction(AccessibilityNodeInfo.ACTION_ACCESSIBILITY_FOCUS, null);
            }
        });
    }

    private static final class Results extends BaseAdapter {
        private final ArrayList<SettingsSearchIndex.Result> rows = new ArrayList<>();
        private int titleColor;
        private int pathColor;

        boolean hasSameRows(SettingsSearchIndex index) {
            if (rows.size() != index.size()) return false;
            for (int i = 0; i < rows.size(); i++) {
                if (rows.get(i) != index.get(i)) return false;
            }
            return true;
        }

        void setRows(SettingsSearchIndex index) {
            rows.clear();
            for (int i = 0; i < index.size(); i++) rows.add(index.get(i));
        }

        @Override public int getCount() { return rows.size(); }
        @Override public SettingsSearchIndex.Result getItem(int position) { return rows.get(position); }
        @Override public long getItemId(int position) { return getItem(position).id; }
        @Override public boolean hasStableIds() { return true; }

        @Override
        public View getView(int position, View recycled, ViewGroup parent) {
            Row row = recycled instanceof Row ? (Row) recycled : new Row(parent.getContext());
            row.bind(getItem(position), titleColor, pathColor);
            return row;
        }
    }

    private static final class Row extends LinearLayout {
        private final TextView title;
        private final TextView path;
        private SettingsSearchIndex.Result boundResult;

        Row(Context context) {
            super(context);
            setOrientation(VERTICAL);
            setGravity(Gravity.CENTER_VERTICAL);
            setMinimumHeight(dp(60));
            setPaddingRelative(dp(16), dp(10), dp(16), dp(10));
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) setScreenReaderFocusable(true);

            title = new TextView(context);
            title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
            title.setGravity(leadingGravity());
            title.setTextAlignment(TEXT_ALIGNMENT_GRAVITY);
            addView(title, new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));
            path = new TextView(context);
            path.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
            path.setGravity(leadingGravity());
            path.setTextAlignment(TEXT_ALIGNMENT_GRAVITY);
            path.setPadding(0, dp(2), 0, 0);
            addView(path, new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));
        }

        void bind(SettingsSearchIndex.Result result, int titleColor, int pathColor) {
            boundResult = result;
            title.setText(result.title);
            setColors(titleColor, pathColor);
            String breadcrumb = result.path.equalsIgnoreCase(result.title) ? "" : result.path;
            if (!result.displayNote.isEmpty()) {
                breadcrumb = breadcrumb.isEmpty() ? result.displayNote : breadcrumb + " · " + result.displayNote;
            }
            if (result.suggestion != null) {
                String hint = LocaleController.formatString(R.string.ModSearchSuggestion, result.suggestion);
                breadcrumb = breadcrumb.isEmpty() ? hint : hint + " · " + breadcrumb;
            }
            path.setText(breadcrumb);
            path.setVisibility(breadcrumb.isEmpty() ? GONE : VISIBLE);
        }

        void setColors(int titleColor, int pathColor) {
            title.setTextColor(titleColor);
            path.setTextColor(pathColor);
        }
    }
}
