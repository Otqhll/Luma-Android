package org.telegram.ui;

import static org.telegram.messenger.AndroidUtilities.dp;

import android.annotation.SuppressLint;
import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.PorterDuff;
import android.graphics.RectF;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.os.Build;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.TextUtils;
import android.text.style.ReplacementSpan;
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
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.ScrollView;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.core.graphics.ColorUtils;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.R;
import org.telegram.messenger.Utilities;
import org.telegram.messenger.forkgram.CustomUiConfig;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Components.CustomUiDrawHelper;
import org.telegram.ui.Components.LayoutHelper;

import java.util.ArrayList;
import java.util.Locale;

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

    private static final int MAX_HIGHLIGHT_QUERY = 64;
    private static final int MAX_MATCH_PILL_LENGTH = 28;
    private static final RectF SHARED_PILL_RECT = new RectF();
    private static final Paint.FontMetrics SHARED_FM = new Paint.FontMetrics();

    private ListView list;
    private boolean touchingResults;
    private int accent;
    private final ScrollView empty;
    private final LinearLayout emptyCard;
    private final ImageView emptyIcon;
    private final int[] emptyGradColors = new int[2];
    private final GradientDrawable emptyCardBg = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, emptyGradColors);
    private final GradientDrawable emptyIconBg = new GradientDrawable();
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
    private String lastQuery = "";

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
    private int oldPage, oldSurface, oldPrimary, oldSecondary, oldSelector;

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
        FrameLayout emptyContainer = new FrameLayout(context);
        emptyContainer.setPadding(dp(20), dp(24), dp(20), dp(24));

        emptyCard = new LinearLayout(context);
        emptyCard.setOrientation(LinearLayout.VERTICAL);
        emptyCard.setGravity(Gravity.CENTER_HORIZONTAL);
        emptyCard.setPadding(dp(24), dp(24), dp(24), dp(22));
        emptyCardBg.setCornerRadius(cardRadius() + dp(4));
        emptyCard.setBackground(emptyCardBg);

        emptyIconBg.setShape(GradientDrawable.OVAL);
        emptyIcon = new ImageView(context);
        emptyIcon.setImageResource(R.drawable.outline_header_search);
        emptyIcon.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
        emptyIcon.setBackground(emptyIconBg);
        emptyIcon.setPadding(dp(13), dp(13), dp(13), dp(13));
        emptyIcon.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        emptyCard.addView(emptyIcon, LayoutHelper.createLinear(52, 52, Gravity.CENTER_HORIZONTAL));

        emptyText = new TextView(context);
        emptyText.setGravity(Gravity.CENTER);
        emptyText.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15.5f);
        emptyText.setLineSpacing(AndroidUtilities.dpf2(3f), 1f);
        emptyText.setAccessibilityLiveRegion(ACCESSIBILITY_LIVE_REGION_POLITE);
        emptyCard.addView(emptyText, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 14, 0, 0));

        emptyContainer.addView(emptyCard, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, Gravity.CENTER));
        empty = new ScrollView(context);
        empty.setFillViewport(true);
        empty.setVerticalScrollbarPosition(trailingScrollbar());
        empty.addView(emptyContainer, new FrameLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));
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
        list.setDivider(new ColorDrawable(Color.TRANSPARENT));
        list.setDividerHeight(dp(6));
        list.setClipToPadding(false);
        list.setPadding(dp(12), dp(8), dp(12), dp(16));
        list.setVerticalScrollbarPosition(trailingScrollbar());
        list.setItemsCanFocus(false);
        list.setSelector(new ColorDrawable(Color.TRANSPARENT));
        list.setDrawSelectorOnTop(false);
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
        list.setNextFocusUpId(up);
        if (focused) list.requestFocus();
        return true;
    }

    void refreshColors(int accent) {
        int page = Theme.getColor(Theme.key_windowBackgroundGray, colorProvider);
        int surface = Theme.getColor(Theme.key_windowBackgroundWhite, colorProvider);
        int primary = Theme.getColor(Theme.key_windowBackgroundWhiteBlackText, colorProvider);
        int secondary = Theme.getColor(Theme.key_windowBackgroundWhiteGrayText, colorProvider);
        int selector = Theme.getColor(Theme.key_listSelector, colorProvider);
        if (colorsReady && accent == this.accent && page == oldPage && surface == oldSurface
                && primary == oldPrimary && secondary == oldSecondary && selector == oldSelector) return;
        colorsReady = true;
        this.accent = accent;
        oldPage = page;
        oldSurface = surface;
        oldPrimary = primary;
        oldSecondary = secondary;
        oldSelector = selector;

        LumaScreenPalette p = LumaScreenPalette.resolve(page, surface, primary, secondary, accent, selector);
        boolean dark = ColorUtils.calculateLuminance(p.surface() | 0xFF000000) < 0.45;
        setBackgroundColor(p.page());

        int emptyTop = ColorUtils.blendARGB(p.surface(), dark ? Color.WHITE : p.rawAccent(), dark ? 0.05f : 0.02f);
        int emptyBot = p.surface();
        int emptyStroke = ColorUtils.setAlphaComponent(dark ? Color.WHITE : Color.BLACK, dark ? 30 : 18);
        emptyGradColors[0] = emptyTop;
        emptyGradColors[1] = emptyBot;
        emptyCardBg.setColors(emptyGradColors);
        emptyCardBg.setStroke(Math.max(1, dp(0.75f)), emptyStroke);

        int badgeFill = ColorUtils.setAlphaComponent(p.rawAccent(), dark ? 44 : 24);
        int badgeBacking = ColorUtils.compositeColors(badgeFill, emptyTop);
        emptyIconBg.setColor(badgeFill);
        emptyIconBg.setStroke(Math.max(1, dp(0.8f)),
                ColorUtils.setAlphaComponent(CustomUiDrawHelper.readableText(p.rawAccent(), badgeBacking), dark ? 96 : 64));
        emptyIcon.setColorFilter(CustomUiDrawHelper.readableText(p.rawAccent(), badgeBacking), PorterDuff.Mode.SRC_IN);
        emptyText.setTextColor(p.surfaceSecondary());

        adapter.palette.update(p, dark);
        // Theme transitions may tint every frame. Repaint attached rows without a data rebind
        // or a new selection, so the current scroll, press and accessibility focus stay intact.
        for (int i = 0; i < list.getChildCount(); i++) {
            if (list.getChildAt(i) instanceof Row row) row.applyColors(adapter.palette);
        }
    }

    private static float cardRadius() {
        return Math.min(dp(18), Math.max(dp(10), CustomUiConfig.scaleRadiusPx(14f)));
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
        String query = text == null ? "" : text.toString().trim();
        boolean queryChanged = !query.equals(lastQuery);
        lastQuery = query;
        adapter.query = query;
        index.search(text);
        if (!adapter.hasSameRows(index)) {
            if (!replaceListWithPendingTouch()) {
                adapter.setRows(index);
                adapter.notifyDataSetChanged();
            }
            if (index.size() > 0) list.setSelection(0);
        } else if (queryChanged) {
            adapter.refreshSections(query);
            int firstVisible = list.getFirstVisiblePosition();
            for (int i = 0; i < list.getChildCount(); i++) {
                if (list.getChildAt(i) instanceof Row row) {
                    int position = firstVisible + i;
                    boolean topMatch = !query.isEmpty() && position == 0 && row.boundResult.suggestion == null;
                    int headerKind = adapter.headerKindFor(position);
                    int headerCount = adapter.headerCountFor(headerKind);
                    boolean groupBreak = headerKind == Row.HEADER_SETTINGS && position > 0;
                    row.updateQueryAndHighlight(query, topMatch, groupBreak, headerKind, headerCount, adapter.palette);
                }
            }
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

    private static final class SearchPalette {
        int cardTop, cardBottom, cardStroke, sectionStroke, focusStroke, selector;
        int divider, chevron, titleColor;
        int chipFill, chipStroke, chipText, separatorColor;
        int noteFill, noteStroke, noteText;
        int hintFill, hintStroke, hintText;
        int matchFill, matchText;
        int recentHeaderFill, recentHeaderStroke, recentHeaderText, recentDotColor;
        int sectionHeaderFill, sectionHeaderStroke, sectionHeaderText;
        int countChipFill, countChipText;

        void update(LumaScreenPalette p, boolean dark) {
            int page = p.page();
            int surface = p.surface();
            int accent = p.rawAccent();
            cardTop = ColorUtils.blendARGB(surface, dark ? Color.WHITE : accent, dark ? 0.055f : 0.015f);
            cardBottom = surface;
            cardStroke = ColorUtils.setAlphaComponent(dark ? Color.WHITE : Color.BLACK, dark ? 28 : 16);
            sectionStroke = ColorUtils.setAlphaComponent(CustomUiDrawHelper.ensureContrast(accent, surface, 3.0),
                    dark ? 112 : 84);
            focusStroke = CustomUiDrawHelper.ensureContrast(accent, surface, 3.0);
            selector = p.selector();
            divider = ColorUtils.setAlphaComponent(dark ? Color.WHITE : Color.BLACK, dark ? 30 : 20);
            chevron = ColorUtils.setAlphaComponent(p.surfaceSecondary(), dark ? 175 : 155);
            titleColor = p.surfaceText();

            chipFill = ColorUtils.blendARGB(surface, dark ? Color.WHITE : Color.BLACK, dark ? 0.095f : 0.052f);
            chipStroke = ColorUtils.setAlphaComponent(dark ? Color.WHITE : Color.BLACK, dark ? 32 : 18);
            chipText = CustomUiDrawHelper.readableText(p.surfaceSecondary(), chipFill);
            separatorColor = ColorUtils.setAlphaComponent(p.surfaceSecondary(), dark ? 140 : 120);

            noteFill = ColorUtils.blendARGB(surface, accent, dark ? 0.20f : 0.12f);
            noteStroke = ColorUtils.setAlphaComponent(CustomUiDrawHelper.ensureContrast(accent, noteFill, 3.0),
                    dark ? 96 : 68);
            noteText = CustomUiDrawHelper.readableText(accent, noteFill);

            hintFill = ColorUtils.blendARGB(surface, accent, dark ? 0.26f : 0.16f);
            hintStroke = ColorUtils.setAlphaComponent(CustomUiDrawHelper.ensureContrast(accent, hintFill, 3.0),
                    dark ? 132 : 96);
            hintText = CustomUiDrawHelper.readableText(accent, hintFill);

            matchFill = ColorUtils.setAlphaComponent(accent, dark ? 76 : 44);
            int matchBacking = ColorUtils.compositeColors(matchFill, surface);
            matchText = CustomUiDrawHelper.readableText(accent, matchBacking);

            recentHeaderFill = ColorUtils.setAlphaComponent(accent, dark ? 42 : 24);
            int recentBacking = ColorUtils.compositeColors(recentHeaderFill, page);
            recentHeaderText = CustomUiDrawHelper.readableText(accent, recentBacking);
            recentHeaderStroke = ColorUtils.setAlphaComponent(recentHeaderText, dark ? 96 : 68);
            recentDotColor = recentHeaderText;

            sectionHeaderFill = ColorUtils.blendARGB(page, dark ? Color.WHITE : Color.BLACK, dark ? 0.085f : 0.055f);
            sectionHeaderStroke = ColorUtils.setAlphaComponent(dark ? Color.WHITE : Color.BLACK, dark ? 30 : 18);
            sectionHeaderText = CustomUiDrawHelper.readableText(p.surfaceSecondary(), sectionHeaderFill);

            countChipFill = ColorUtils.blendARGB(page, dark ? Color.WHITE : Color.BLACK, dark ? 0.12f : 0.07f);
            countChipText = CustomUiDrawHelper.readableText(p.surfaceSecondary(), countChipFill);
        }
    }

    private static Locale currentLocale() {
        Locale locale = LocaleController.getInstance().getCurrentLocale();
        return locale != null ? locale : Locale.getDefault();
    }

    private static final class Results extends BaseAdapter {
        private final ArrayList<SettingsSearchIndex.Result> rows = new ArrayList<>();
        private final SearchPalette palette = new SearchPalette();
        private String query = "";
        private int recentCount;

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
            refreshSections(query);
        }

        void refreshSections(String currentQuery) {
            query = currentQuery == null ? "" : currentQuery;
            recentCount = 0;
            if (!query.isEmpty()) return;
            String recentLabel = LocaleController.getString(R.string.ModSettingsRecent);
            if (TextUtils.isEmpty(recentLabel)) return;
            for (int i = 0; i < rows.size(); i++) {
                if (recentLabel.equals(rows.get(i).displayNote)) recentCount++;
                else break;
            }
        }

        int headerKindFor(int position) {
            if (!query.isEmpty()) return position == 0 ? Row.HEADER_RESULTS : Row.HEADER_NONE;
            if (recentCount > 0) {
                if (position == 0) return Row.HEADER_RECENT;
                if (position == recentCount) return Row.HEADER_SETTINGS;
                return Row.HEADER_NONE;
            }
            return position == 0 ? Row.HEADER_SETTINGS : Row.HEADER_NONE;
        }

        int headerCountFor(int headerKind) {
            if (headerKind == Row.HEADER_RECENT) return recentCount;
            if (headerKind == Row.HEADER_SETTINGS) return Math.max(0, rows.size() - recentCount);
            if (headerKind == Row.HEADER_RESULTS) return rows.size();
            return 0;
        }

        @Override public int getCount() { return rows.size(); }
        @Override public SettingsSearchIndex.Result getItem(int position) { return rows.get(position); }
        @Override public long getItemId(int position) { return getItem(position).id; }
        @Override public boolean hasStableIds() { return true; }

        @Override
        public View getView(int position, View recycled, ViewGroup parent) {
            Row row = recycled instanceof Row ? (Row) recycled : new Row(parent.getContext());
            SettingsSearchIndex.Result item = getItem(position);
            int headerKind = headerKindFor(position);
            int headerCount = headerCountFor(headerKind);
            boolean groupBreak = headerKind == Row.HEADER_SETTINGS && position > 0;
            boolean topMatch = !query.isEmpty() && position == 0 && item.suggestion == null;
            row.bind(item, query, palette, groupBreak, topMatch, headerKind, headerCount);
            return row;
        }
    }

    private static final class Row extends FrameLayout {
        static final int HEADER_NONE = 0;
        static final int HEADER_RECENT = 1;
        static final int HEADER_SETTINGS = 2;
        static final int HEADER_RESULTS = 3;

        private final LinearLayout container;
        private final LinearLayout headerRow;
        private final TextView sectionChip;
        private final GradientDrawable sectionChipBg = new GradientDrawable();
        private final View recentDot;
        private final GradientDrawable recentDotBg = new GradientDrawable();
        private final TextView countChip;
        private final GradientDrawable countChipBg = new GradientDrawable();
        private final LinearLayout card;
        private final int[] cardGradColors = new int[2];
        private final GradientDrawable cardBody = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, cardGradColors);
        private final GradientDrawable cardMask = new GradientDrawable();
        private final RippleDrawable cardRipple;
        private final TextView title;
        private final TextView path;
        private final ImageView chevron;
        private final Paint dividerPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint focusPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF focusRect = new RectF();
        private final float radius = cardRadius();
        private SettingsSearchIndex.Result boundResult;
        private boolean groupBreak;
        private boolean topMatch;
        private int headerKind;
        private int lastSelectorColor;
        private boolean hasSelectorColor;
        private SearchPalette boundPalette;

        Row(Context context) {
            super(context);
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) setScreenReaderFocusable(true);
            setWillNotDraw(false);
            boolean rtl = LocaleController.isRTL;
            dividerPaint.setStrokeWidth(Math.max(1f, AndroidUtilities.dpf2(0.75f)));
            focusPaint.setStyle(Paint.Style.STROKE);
            focusPaint.setStrokeWidth(dp(2));

            container = new LinearLayout(context);
            container.setOrientation(LinearLayout.VERTICAL);
            container.setLayoutDirection(rtl ? LAYOUT_DIRECTION_RTL : LAYOUT_DIRECTION_LTR);

            headerRow = new LinearLayout(context) {
                @Override
                protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
                    int mode = MeasureSpec.getMode(widthMeasureSpec);
                    int maxW = mode == MeasureSpec.UNSPECIFIED ? Integer.MAX_VALUE
                            : Math.max(0, MeasureSpec.getSize(widthMeasureSpec) - getPaddingLeft() - getPaddingRight());
                    measureChildWithMargins(countChip, widthMeasureSpec, 0, heightMeasureSpec, 0);
                    int countSpace = countChip.getVisibility() == VISIBLE
                            ? countChip.getMeasuredWidth() + dp(6) : 0;
                    int chipChrome = dp(16) + (recentDot.getVisibility() == VISIBLE ? dp(10) : 0);
                    int chipMax = Math.max(0, maxW - countSpace - chipChrome);
                    sectionChip.setMaxWidth(chipMax);
                    super.onMeasure(widthMeasureSpec, heightMeasureSpec);
                }
            };
            headerRow.setOrientation(LinearLayout.HORIZONTAL);
            headerRow.setGravity(Gravity.CENTER_VERTICAL);
            headerRow.setLayoutDirection(rtl ? LAYOUT_DIRECTION_RTL : LAYOUT_DIRECTION_LTR);
            headerRow.setPadding(dp(2), 0, dp(2), 0);
            headerRow.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
            headerRow.setVisibility(GONE);

            LinearLayout chipGroup = new LinearLayout(context);
            chipGroup.setOrientation(LinearLayout.HORIZONTAL);
            chipGroup.setGravity(Gravity.CENTER_VERTICAL);
            chipGroup.setLayoutDirection(rtl ? LAYOUT_DIRECTION_RTL : LAYOUT_DIRECTION_LTR);
            sectionChipBg.setCornerRadius(dp(99));
            chipGroup.setBackground(sectionChipBg);
            chipGroup.setPadding(dp(8), dp(3), dp(8), dp(3));

            recentDotBg.setShape(GradientDrawable.OVAL);
            recentDot = new View(context);
            recentDot.setBackground(recentDotBg);
            LinearLayout.LayoutParams dotLp = new LinearLayout.LayoutParams(dp(5), dp(5));
            if (rtl) dotLp.leftMargin = dp(5);
            else dotLp.rightMargin = dp(5);
            chipGroup.addView(recentDot, dotLp);

            sectionChip = new TextView(context);
            sectionChip.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f);
            sectionChip.setTypeface(AndroidUtilities.bold());
            sectionChip.setLetterSpacing(0.08f);
            sectionChip.setSingleLine(true);
            sectionChip.setEllipsize(TextUtils.TruncateAt.END);
            chipGroup.addView(sectionChip, new LinearLayout.LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT));
            headerRow.addView(chipGroup, new LinearLayout.LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT));

            countChipBg.setCornerRadius(dp(99));
            countChip = new TextView(context);
            countChip.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f);
            countChip.setTypeface(AndroidUtilities.bold());
            countChip.setSingleLine(true);
            countChip.setPadding(dp(7), dp(2), dp(7), dp(2));
            countChip.setBackground(countChipBg);
            LinearLayout.LayoutParams countLp = new LinearLayout.LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT);
            if (rtl) countLp.rightMargin = dp(6);
            else countLp.leftMargin = dp(6);
            headerRow.addView(countChip, countLp);

            LinearLayout.LayoutParams headerLp = new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
            headerLp.bottomMargin = dp(6);
            container.addView(headerRow, headerLp);

            cardBody.setCornerRadius(radius);
            cardMask.setCornerRadius(radius);
            cardMask.setColor(Color.WHITE);
            cardRipple = new RippleDrawable(ColorStateList.valueOf(0x16000000), cardBody, cardMask);

            card = new LinearLayout(context);
            card.setOrientation(LinearLayout.HORIZONTAL);
            card.setGravity(Gravity.CENTER_VERTICAL);
            card.setLayoutDirection(rtl ? LAYOUT_DIRECTION_RTL : LAYOUT_DIRECTION_LTR);
            card.setDuplicateParentStateEnabled(true);
            card.setBackground(cardRipple);
            card.setMinimumHeight(dp(60));
            card.setPadding(rtl ? dp(12) : dp(15), dp(11),
                    rtl ? dp(15) : dp(12), dp(11));

            LinearLayout content = new LinearLayout(context);
            content.setOrientation(LinearLayout.VERTICAL);
            content.setGravity(Gravity.CENTER_VERTICAL);

            title = new TextView(context);
            title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15.5f);
            title.setGravity(leadingGravity());
            title.setTextAlignment(TEXT_ALIGNMENT_GRAVITY);
            title.setPadding(0, dp(2), 0, dp(2));
            content.addView(title, new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));

            path = new TextView(context);
            path.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f);
            path.setGravity(leadingGravity());
            path.setTextAlignment(TEXT_ALIGNMENT_GRAVITY);
            path.setLineSpacing(AndroidUtilities.dpf2(6f), 1f);
            path.setPadding(0, dp(5), 0, dp(4));
            content.addView(path, new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));

            LinearLayout.LayoutParams contentLp = new LinearLayout.LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f);
            contentLp.setMarginEnd(dp(8));
            card.addView(content, contentLp);

            chevron = new ImageView(context);
            chevron.setImageResource(R.drawable.msg_arrowright);
            chevron.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
            if (rtl) chevron.setScaleX(-1f);
            chevron.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
            card.addView(chevron, new LinearLayout.LayoutParams(dp(18), dp(18)));

            container.addView(card, new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));
            addView(container, new FrameLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));
        }

        void bind(SettingsSearchIndex.Result result, String query, SearchPalette palette,
                  boolean groupBreak, boolean topMatch, int headerKind, int headerCount) {
            boundResult = result;
            this.groupBreak = groupBreak;
            this.topMatch = topMatch;
            updateHeader(headerKind, headerCount, groupBreak);
            title.setText(buildHighlightedTitle(result.title, query == null ? "" : query, palette));
            buildMetaChips(result, palette);
            applyColors(palette);
        }

        void updateQueryAndHighlight(String query, boolean topMatch, boolean groupBreak,
                                     int headerKind, int headerCount, SearchPalette palette) {
            boolean emphasisChanged = this.topMatch != topMatch
                    || this.headerKind != headerKind
                    || this.groupBreak != groupBreak;
            this.topMatch = topMatch;
            this.groupBreak = groupBreak;
            updateHeader(headerKind, headerCount, groupBreak);
            title.setText(buildHighlightedTitle(boundResult.title, query == null ? "" : query, palette));
            if (emphasisChanged) applyColors(palette);
        }

        private void updateHeader(int kind, int count, boolean hasDivider) {
            headerKind = kind;
            if (kind == HEADER_NONE) {
                headerRow.setVisibility(GONE);
                setPadding(0, 0, 0, 0);
                return;
            }
            int labelRes = kind == HEADER_RECENT ? R.string.ModSettingsRecent
                    : kind == HEADER_RESULTS ? R.string.CustomStudioSearchResults : R.string.Settings;
            sectionChip.setText(LocaleController.getString(labelRes).toUpperCase(currentLocale()));
            recentDot.setVisibility(kind == HEADER_RECENT ? VISIBLE : GONE);
            countChip.setText(String.valueOf(count));
            countChip.setVisibility(count > 0 ? VISIBLE : GONE);
            headerRow.setVisibility(VISIBLE);
            setPadding(0, hasDivider ? dp(12) : dp(2), 0, 0);
        }

        private void buildMetaChips(SettingsSearchIndex.Result result, SearchPalette palette) {
            SpannableStringBuilder chips = new SpannableStringBuilder();
            String arrow = LocaleController.isRTL ? " \u2039 " : " \u203A ";
            if (result.suggestion != null) {
                String hint = LocaleController.formatString(R.string.ModSearchSuggestion, result.suggestion);
                appendChip(chips, hint, palette, PillSpan.KIND_HINT);
            }
            String rawPath = result.path.equalsIgnoreCase(result.title) ? "" : result.path;
            if (!rawPath.isEmpty()) {
                String[] parts = rawPath.split("\\s*\\u00b7\\s*");
                for (int i = 0; i < parts.length; i++) {
                    String segment = parts[i].trim();
                    if (segment.isEmpty()) continue;
                    if (chips.length() > 0) {
                        chips.append(result.suggestion != null && i == 0 ? "  " : arrow);
                    }
                    appendChip(chips, segment, palette, PillSpan.KIND_CATEGORY);
                }
            }
            if (!result.displayNote.isEmpty()) {
                if (chips.length() > 0) chips.append("  ");
                appendChip(chips, result.displayNote, palette, PillSpan.KIND_NOTE);
            }
            path.setText(chips);
            path.setVisibility(chips.length() == 0 ? GONE : VISIBLE);
        }

        private static void appendChip(SpannableStringBuilder out, String text, SearchPalette palette, int kind) {
            int start = out.length();
            out.append(text);
            out.setSpan(new PillSpan(palette, kind), start, out.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        }

        void applyColors(SearchPalette palette) {
            boundPalette = palette;
            title.setTextColor(palette.titleColor);
            path.setTextColor(palette.separatorColor);
            chevron.setColorFilter(palette.chevron, PorterDuff.Mode.SRC_IN);
            dividerPaint.setColor(palette.divider);
            focusPaint.setColor(palette.focusStroke);
            cardGradColors[0] = palette.cardTop;
            cardGradColors[1] = palette.cardBottom;
            cardBody.setColors(cardGradColors);
            cardBody.setStroke(Math.max(1, dp(topMatch ? 0.9f : 0.75f)),
                    topMatch ? palette.sectionStroke : palette.cardStroke);
            if (!hasSelectorColor || lastSelectorColor != palette.selector) {
                hasSelectorColor = true;
                lastSelectorColor = palette.selector;
                cardRipple.setColor(ColorStateList.valueOf(palette.selector));
            }
            if (headerKind != HEADER_NONE) {
                boolean isRecent = headerKind == HEADER_RECENT;
                int strokePx = Math.max(1, dp(0.75f));
                sectionChipBg.setColor(isRecent ? palette.recentHeaderFill : palette.sectionHeaderFill);
                sectionChipBg.setStroke(strokePx, isRecent ? palette.recentHeaderStroke : palette.sectionHeaderStroke);
                sectionChip.setTextColor(isRecent ? palette.recentHeaderText : palette.sectionHeaderText);
                recentDotBg.setColor(palette.recentDotColor);
                countChipBg.setColor(palette.countChipFill);
                countChip.setTextColor(palette.countChipText);
            }
            title.invalidate();
            path.invalidate();
            card.invalidate();
            invalidate();
        }

        @Override
        public void setPressed(boolean pressed) {
            super.setPressed(pressed);
            CustomUiDrawHelper.applyPressBounce(card, pressed);
        }

        @Override
        public void setSelected(boolean selected) {
            super.setSelected(selected);
            invalidate();
        }

        @Override
        protected void onDraw(Canvas canvas) {
            if (groupBreak && boundPalette != null && getWidth() > dp(24)) {
                float y = dp(4);
                canvas.drawLine(dp(14), y, getWidth() - dp(14), y, dividerPaint);
            }
            super.onDraw(canvas);
        }

        @Override
        protected void dispatchDraw(Canvas canvas) {
            super.dispatchDraw(canvas);
            // Draw keyboard focus outline only outside touch mode so ListView.setSelection(0) never leaves a stuck ring.
            if (boundPalette != null && !isInTouchMode() && hasWindowFocus()
                    && (isFocused() || (isSelected() && getParent() instanceof ListView lv && lv.isFocused()))
                    && card.getWidth() > dp(6) && card.getHeight() > dp(6)) {
                float inset = focusPaint.getStrokeWidth() * 0.5f;
                float left = container.getLeft() + card.getLeft() + inset;
                float top = container.getTop() + card.getTop() + inset;
                float right = container.getLeft() + card.getRight() - inset;
                float bottom = container.getTop() + card.getBottom() - inset;
                focusRect.set(left, top, right, bottom);
                float r = Math.max(0f, radius - inset);
                canvas.drawRoundRect(focusRect, r, r, focusPaint);
            }
        }
    }

    private static CharSequence buildHighlightedTitle(String text, String query, SearchPalette palette) {
        if (text == null || text.isEmpty() || query == null || query.isEmpty() || query.length() > MAX_HIGHLIGHT_QUERY) {
            return text == null ? "" : text;
        }
        String[] words = query.split("[\\s\\u00b7\\-]+");
        boolean[] covered = null;
        for (String word : words) {
            if (word.isEmpty()) continue;
            int from = 0;
            while (from < text.length()) {
                int[] match = findFoldedMatch(text, word, from);
                if (match == null) break;
                int start = match[0];
                int end = match[1];
                if (end > start && end - start <= MAX_MATCH_PILL_LENGTH) {
                    if (covered == null) covered = new boolean[text.length()];
                    for (int k = start; k < end; k++) covered[k] = true;
                }
                int nextChar = from + Character.charCount(text.codePointAt(from));
                from = Math.max(nextChar, end);
            }
        }
        if (covered == null) return text;
        SpannableStringBuilder out = new SpannableStringBuilder(text);
        int i = 0;
        while (i < covered.length) {
            if (!covered[i]) {
                i++;
                continue;
            }
            int j = i;
            while (j < covered.length && covered[j]) j++;
            out.setSpan(new MatchPillSpan(palette), i, j, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            i = j;
        }
        return out;
    }

    private static int foldChar(int cp) {
        int lower = Character.toLowerCase(cp);
        return lower == '\u0451' ? '\u0435' : lower;
    }

    private static int[] findFoldedMatch(String text, String needle, int fromIndex) {
        int textLen = text.length();
        int needleLen = needle.length();
        for (int start = fromIndex; start < textLen; ) {
            int ti = start;
            int ni = 0;
            boolean ok = true;
            while (ni < needleLen) {
                if (ti >= textLen) {
                    ok = false;
                    break;
                }
                int tc = text.codePointAt(ti);
                int nc = needle.codePointAt(ni);
                if (foldChar(tc) != foldChar(nc)) {
                    ok = false;
                    break;
                }
                ti += Character.charCount(tc);
                ni += Character.charCount(nc);
            }
            if (ok && ti > start) return new int[]{start, ti};
            start += Character.charCount(text.codePointAt(start));
        }
        return null;
    }

    private static final class MatchPillSpan extends ReplacementSpan {
        private final SearchPalette palette;
        private final float padH = AndroidUtilities.dpf2(3f);
        private final float padV = AndroidUtilities.dpf2(1.5f);
        private final float radius = AndroidUtilities.dpf2(6f);

        MatchPillSpan(SearchPalette palette) {
            this.palette = palette;
        }

        @Override
        public int getSize(@NonNull Paint paint, CharSequence text, int start, int end, Paint.FontMetricsInt fm) {
            boolean oldBold = paint.isFakeBoldText();
            paint.setFakeBoldText(true);
            int width = Math.round(paint.measureText(text, start, end) + padH * 2f);
            paint.setFakeBoldText(oldBold);
            return width;
        }

        @Override
        public void draw(@NonNull Canvas canvas, CharSequence text, int start, int end,
                         float x, int top, int y, int bottom, @NonNull Paint paint) {
            int oldColor = paint.getColor();
            Paint.Style oldStyle = paint.getStyle();
            boolean oldBold = paint.isFakeBoldText();

            paint.setFakeBoldText(true);
            float width = paint.measureText(text, start, end) + padH * 2f;
            paint.getFontMetrics(SHARED_FM);
            SHARED_PILL_RECT.set(x, y + SHARED_FM.ascent - padV, x + width, y + SHARED_FM.descent + padV);
            float r = Math.min(radius, SHARED_PILL_RECT.height() * 0.5f);

            paint.setStyle(Paint.Style.FILL);
            paint.setColor(palette.matchFill);
            canvas.drawRoundRect(SHARED_PILL_RECT, r, r, paint);

            paint.setColor(palette.matchText);
            canvas.drawText(text, start, end, x + padH, y, paint);

            paint.setFakeBoldText(oldBold);
            paint.setStyle(oldStyle);
            paint.setColor(oldColor);
        }
    }

    private static final class PillSpan extends ReplacementSpan {
        static final int KIND_CATEGORY = 0;
        static final int KIND_NOTE = 1;
        static final int KIND_HINT = 2;

        private final SearchPalette palette;
        private final int kind;
        private final float padH = AndroidUtilities.dpf2(7f);
        private final float padV = AndroidUtilities.dpf2(2f);
        private final float strokeWidth = Math.max(1f, AndroidUtilities.dpf2(0.7f));

        PillSpan(SearchPalette palette, int kind) {
            this.palette = palette;
            this.kind = kind;
        }

        @Override
        public int getSize(@NonNull Paint paint, CharSequence text, int start, int end, Paint.FontMetricsInt fm) {
            boolean oldBold = paint.isFakeBoldText();
            if (kind != KIND_CATEGORY) paint.setFakeBoldText(true);
            int width = Math.round(paint.measureText(text, start, end) + padH * 2f);
            paint.setFakeBoldText(oldBold);
            return width;
        }

        @Override
        public void draw(@NonNull Canvas canvas, CharSequence text, int start, int end,
                         float x, int top, int y, int bottom, @NonNull Paint paint) {
            int oldColor = paint.getColor();
            Paint.Style oldStyle = paint.getStyle();
            float oldStroke = paint.getStrokeWidth();
            boolean oldBold = paint.isFakeBoldText();

            int fill;
            int stroke;
            int ink;
            if (kind == KIND_HINT) {
                fill = palette.hintFill;
                stroke = palette.hintStroke;
                ink = palette.hintText;
                paint.setFakeBoldText(true);
            } else if (kind == KIND_NOTE) {
                fill = palette.noteFill;
                stroke = palette.noteStroke;
                ink = palette.noteText;
                paint.setFakeBoldText(true);
            } else {
                fill = palette.chipFill;
                stroke = palette.chipStroke;
                ink = palette.chipText;
            }

            float width = paint.measureText(text, start, end) + padH * 2f;
            paint.getFontMetrics(SHARED_FM);
            SHARED_PILL_RECT.set(x, y + SHARED_FM.ascent - padV, x + width, y + SHARED_FM.descent + padV);
            float r = SHARED_PILL_RECT.height() * 0.5f;

            paint.setStyle(Paint.Style.FILL);
            paint.setColor(fill);
            canvas.drawRoundRect(SHARED_PILL_RECT, r, r, paint);

            float inset = strokeWidth * 0.5f;
            SHARED_PILL_RECT.inset(inset, inset);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(strokeWidth);
            paint.setColor(stroke);
            canvas.drawRoundRect(SHARED_PILL_RECT, Math.max(0f, r - inset), Math.max(0f, r - inset), paint);

            paint.setStyle(Paint.Style.FILL);
            paint.setColor(ink);
            canvas.drawText(text, start, end, x + padH, y, paint);

            paint.setFakeBoldText(oldBold);
            paint.setStrokeWidth(oldStroke);
            paint.setStyle(oldStyle);
            paint.setColor(oldColor);
        }
    }
}
