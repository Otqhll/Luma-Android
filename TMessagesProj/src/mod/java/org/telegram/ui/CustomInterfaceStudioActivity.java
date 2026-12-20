package org.telegram.ui;

import static org.telegram.messenger.AndroidUtilities.dp;
import static org.telegram.messenger.AndroidUtilities.dpf2;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ObjectAnimator;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.DialogInterface;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Outline;
import android.graphics.Path;
import android.graphics.Paint;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffColorFilter;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.InsetDrawable;
import android.os.Build;
import android.text.Editable;
import android.text.InputFilter;
import android.text.Layout;
import android.text.TextPaint;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.util.SparseArray;
import android.util.SparseIntArray;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.VelocityTracker;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewGroup;
import android.view.ViewOutlineProvider;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.core.graphics.ColorUtils;

import org.telegram.lumamotion.MotionPreview;
import org.telegram.lumastyle.AuraPreviewView;
import org.telegram.lumastyle.StyleCatalog;
import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.NotificationCenter;
import org.telegram.messenger.R;
import org.telegram.messenger.SharedConfig;
import org.telegram.messenger.Utilities;
import org.telegram.messenger.forkgram.ChatGlassStyle;
import org.telegram.messenger.forkgram.CustomUiConfig;
import org.telegram.messenger.forkgram.MainScreenBackground;
import org.telegram.ui.ActionBar.ActionBar;
import org.telegram.ui.ActionBar.ActionBarMenu;
import org.telegram.ui.ActionBar.ActionBarMenuItem;
import org.telegram.ui.ActionBar.ActionBarMenuSubItem;
import org.telegram.ui.ActionBar.AlertDialog;
import org.telegram.ui.ActionBar.BaseFragment;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Components.ChatStyleBottomSheet;
import org.telegram.ui.Components.ChatUnreadBadge;
import org.telegram.ui.Components.CustomUiDrawHelper;
import org.telegram.ui.Components.DialogCapturePolicy;
import org.telegram.ui.Components.GlassBlurHelper;
import org.telegram.ui.Components.GlassStylePicker;
import org.telegram.ui.Components.InterfaceModeSelector;
import org.telegram.ui.Components.LayoutHelper;
import org.telegram.ui.Components.LiveProceduralBackdropView;
import org.telegram.ui.Components.LiveWallpaperRenderer;
import org.telegram.ui.Components.LumaWinterLights;
import org.telegram.ui.Components.Switch;
import org.telegram.ui.Components.glass.DockTabGeometry;

/** Local appearance editor. The preview uses sample content only. */
public class CustomInterfaceStudioActivity extends BaseFragment implements NotificationCenter.NotificationCenterDelegate {

    private static final int MENU_THEME_TOGGLE = 10;
    private static final int MENU_EXPORT = 1;
    private static final int MENU_IMPORT = 2;
    private static final int MENU_RESET = 3;
    private static final int MENU_UNDO = 4;
    private static final int MENU_REDO = 5;
    private static final int MENU_SEARCH = 6;

    static final int CAT_STYLES = 0;
    static final int CAT_WALLPAPER = 1;
    static final int CAT_BUTTONS = 2;
    static final int CAT_PANELS = 3;
    static final int CAT_ROWS = 4;
    static final int CAT_CHAT = 5;

    static CustomInterfaceStudioActivity forCategory(int category) {
        CustomInterfaceStudioActivity studio = new CustomInterfaceStudioActivity();
        studio.activeCategory = category;
        studio.previewMode = category == CAT_CHAT ? 1 : 0;
        return studio;
    }

    private static final int[] PRESET_NAMES = {
            R.string.CustomStudioPresetLiquid, R.string.CustomStudioPresetNeoCards,
            R.string.CustomStudioPresetMinimal, R.string.CustomStudioPresetContour,
            R.string.CustomStudioPresetSoft, R.string.CustomStudioPresetApple,
            R.string.CustomStudioPresetStealth, R.string.CustomStudioPresetDaylight, R.string.LumaAuraTitle
    };

    public static String presetName(int preset) {
        int index = StyleCatalog.indexOf(preset);
        return LocaleController.getString(index >= 0 ? PRESET_NAMES[index] : R.string.CustomStudioManual);
    }

    private int activeCategory = CAT_STYLES;
    private int previewMode = 0; // 0 = Chats, 1 = Chat, 2 = Menu/Settings
    private boolean previewCompareBasic = false;
    private boolean sliderInteracting = false;
    private GlassBlurHelper.GlassSteppedSlider activePreviewSlider;
    private final StudioEditHistory history = new StudioEditHistory();
    private ActionBarMenuItem moreItem;
    private ActionBarMenuSubItem themeButton;
    private final int[] categoryOffsets = new int[StudioEntry.CATEGORY_TITLES.length];
    private StudioEntry pendingDestination;
    private StudioSearchList searchResults;
    private final StudioSearchList.FindShortcut findShortcut = new StudioSearchList.FindShortcut(
            () -> !isPaused() && !isFinishing() && isLastFragment(),
            () -> {
                if (searchResults == null) actionBar.openSearchField(false);
                else searchResults.focusQuery();
            });
    private int searchSession;
    private TextView basicSearchHint, enableCustomization;
    private ImageView undoButton, redoButton;
    private Runnable clearPresetSelection;
    private boolean pendingSliderChange;
    private boolean returningFromWallpaper;
    private WallpaperGallery wallpaperGallery;
    private int pendingBlur = -1;
    private int pendingTransparency = -1;

    private StudioLivePreviewView previewView;
    private InterfaceModeSelector modeBar;
    private TextView[] previewTabs;
    private TextView compareButton;
    private HorizontalScrollView categoryScroll;
    private TextView[] categoryTabs;
    private int headerAccent;
    private boolean headerCustom;
    private LumaScreenPalette.Bindings chrome;

    /** Update paint in place; rebuilding here would discard keyboard focus or an active slider. */
    private boolean refreshStudioChrome(boolean forcedHeader) {
        if (chrome == null) return false;
        final LumaScreenPalette palette = LumaScreenPalette.from(getResourceProvider());
        final boolean changed = !palette.equals(chrome.colors());
        if (changed) chrome.use(palette);
        if (!changed && !forcedHeader) return false;
        refreshHeader();
        return true;
    }

    private static void paintStudioChip(TextView chip, LumaScreenPalette palette) {
        final boolean active = chip.isSelected();
        final boolean dark = ColorUtils.calculateLuminance(palette.surface()) < .5;
        final int fill = active ? ColorUtils.blendARGB(palette.surface(), palette.rawAccent(), dark ? .20f : .13f) : palette.page();
        final GradientDrawable bg = chip.getBackground() instanceof GradientDrawable
            ? (GradientDrawable) chip.getBackground() : new GradientDrawable();
        bg.setCornerRadius(dp(12));
        bg.setColor(fill);
        bg.setStroke(active ? dp(1) : 0, active ? CustomUiDrawHelper.ensureContrast(palette.rawAccent(), fill, 3) : Color.TRANSPARENT);
        chip.setTextColor(active ? CustomUiDrawHelper.readableText(palette.rawAccent(), fill) : palette.text());
        if (chip.getBackground() != bg) chip.setBackground(bg);
    }
    private LinearLayout controlsContainer;
    private ScrollView controlsScroll;

    @Override
    public boolean canBeginSlide() {
        return !sliderInteracting && (previewView == null || !previewView.tracking)
                && (actionBar == null || !actionBar.isSearchFieldVisible());
    }

    @Override
    public boolean onFragmentCreate() {
        NotificationCenter.getGlobalInstance().addObserver(this, NotificationCenter.customUiStyleChangedFork);
        NotificationCenter.getGlobalInstance().addObserver(this, NotificationCenter.mainScreenBgChangedFork);
        NotificationCenter.getGlobalInstance().addObserver(this, NotificationCenter.chatGlassStyleChangedFork);
        return super.onFragmentCreate();
    }

    @Override
    public void onFragmentDestroy() {
        NotificationCenter.getGlobalInstance().removeObserver(this, NotificationCenter.customUiStyleChangedFork);
        NotificationCenter.getGlobalInstance().removeObserver(this, NotificationCenter.mainScreenBgChangedFork);
        NotificationCenter.getGlobalInstance().removeObserver(this, NotificationCenter.chatGlassStyleChangedFork);
        if (previewView != null) {
            previewView.setAnimating(false);
        }
        super.onFragmentDestroy();
    }

    @Override
    public void onResume() {
        super.onResume();
        refreshStudioChrome(false);
        if (controlsContainer != null) {
            Context context = controlsContainer.getContext();
            if (!syncCurrentProfile(context) && returningFromWallpaper) rebuildControls(context);
            returningFromWallpaper = false;
        }
        MainScreenBackground.syncSystemWallpaperWindow(getParentActivity(), false, 0);
        if (previewView != null) {
            previewView.refreshBackground();
            previewView.setAnimating(true);
        }
    }

    @Override
    public void onPause() {
        super.onPause();
        if (activePreviewSlider != null) activePreviewSlider.cancelPendingInputEvents();
        else finishSliderGesture();
        if (previewView != null && previewCompareBasic) setComparing(false);
        if (previewView != null) {
            previewView.setAnimating(false);
        }
    }

    @Override
    public void didReceivedNotification(int id, int account, Object... args) {
        if (id == NotificationCenter.customUiStyleChangedFork
                || id == NotificationCenter.mainScreenBgChangedFork
                || id == NotificationCenter.chatGlassStyleChangedFork) {
            if (previewView != null) {
                if (id == NotificationCenter.mainScreenBgChangedFork
                        || id == NotificationCenter.chatGlassStyleChangedFork && previewMode == 1) {
                    previewView.refreshBackground();
                } else {
                    previewView.refreshContent();
                }
            }
            if (previewCompareBasic) setComparing(false);
            if (id == NotificationCenter.customUiStyleChangedFork) {
                if (!isPaused() && controlsContainer != null) {
                    if (sliderInteracting) pendingSliderChange = true;
                    else recordStyleChange();
                }
                int requestedAccent = CustomUiConfig.getEffectiveAccent(getThemedColor(Theme.key_featuredStickers_addButton));
                if (headerAccent != ColorUtils.setAlphaComponent(requestedAccent, 255) || headerCustom != CustomUiConfig.isCustomMode()) {
                    refreshStudioChrome(true);
                }
                if (clearPresetSelection != null && CustomUiConfig.getActivePreset() == CustomUiConfig.PRESET_MANUAL) {
                    clearPresetSelection.run();
                    clearPresetSelection = null;
                }
            }
        }
    }

    @Override
    public void onThemeColorsChanged() {
        super.onThemeColorsChanged();
        if (!refreshStudioChrome(false) && searchResults != null) searchResults.refreshColors(headerAccent);
    }

    @Override
    public View createView(Context context) {
        chrome = new LumaScreenPalette.Bindings(LumaScreenPalette.from(getResourceProvider()));
        searchResults = null;
        searchSession++;
        actionBar.setBackButtonImage(R.drawable.ic_ab_back);
        actionBar.setAllowOverlayTitle(true);
        actionBar.setTitle(LocaleController.getString(R.string.CustomStudioTitle));

        ActionBarMenu menu = actionBar.createMenu();
        ActionBarMenuItem search = menu.addItem(MENU_SEARCH, R.drawable.outline_header_search).setIsSearchField(true);
        search.setFocusable(true);
        search.setOnKeyListener(findShortcut);
        String searchHint = LocaleController.getString(R.string.CustomStudioSearch);
        search.setSearchFieldHint(LocaleController.getString(R.string.Search));
        EditText input = search.getSearchField();
        search.setContentDescription(searchHint);
        StudioSearchList.configureInput(input);
        moreItem = menu.addItem(0, R.drawable.ic_ab_other);
        moreItem.setContentDescription(LocaleController.getString(R.string.AccDescrMoreOptions));
        moreItem.addSubItem(MENU_UNDO, R.drawable.iv_undo, LocaleController.getString(R.string.CustomStudioUndoStyle));
        moreItem.addSubItem(MENU_REDO, R.drawable.iv_redo, LocaleController.getString(R.string.CustomStudioRedoStyle));
        themeButton = moreItem.addSubItem(MENU_THEME_TOGGLE, R.drawable.menu_night_mode_24,
                LocaleController.getString(R.string.CustomStudioNightTheme));
        updateThemeButton();
        moreItem.addSubItem(MENU_EXPORT, R.drawable.msg_copy, LocaleController.getString(R.string.CustomStudioExport));
        moreItem.addSubItem(MENU_IMPORT, R.drawable.msg_customize, LocaleController.getString(R.string.CustomStudioImport));
        moreItem.addSubItem(MENU_RESET, R.drawable.msg_reset, LocaleController.getString(R.string.CustomStudioReset));

        actionBar.setActionBarMenuOnItemClick(new ActionBar.ActionBarMenuOnItemClick() {
            @Override
            public void onItemClick(int id) {
                if (id == -1) {
                    finishFragment();
                } else if (id == MENU_THEME_TOGGLE) {
                    toggleStudioDayNight();
                } else if (id == MENU_UNDO || id == MENU_REDO) {
                    moveInHistory(context, id == MENU_REDO);
                } else if (id == MENU_EXPORT) {
                    exportProfileToClipboard(context);
                } else if (id == MENU_IMPORT) {
                    showImportProfileDialog(context);
                } else if (id == MENU_RESET) {
                    confirmResetDefaults(context);
                }
            }
        });

        LinearLayout previewPane = new LinearLayout(context);
        previewPane.setOrientation(LinearLayout.VERTICAL);
        previewPane.setGravity(Gravity.CENTER_HORIZONTAL);
        previewView = new StudioLivePreviewView(context);
        previewView.setOutlineProvider(new ViewOutlineProvider() {
            @Override
            public void getOutline(View view, Outline outline) {
                outline.setRoundRect(0, 0, view.getWidth(), view.getHeight(), dp(18));
            }
        });
        previewView.setClipToOutline(true);
        previewPane.addView(previewView, new LinearLayout.LayoutParams(LayoutHelper.MATCH_PARENT, 0, 1f));

        // Keep the entire scene available for wallpaper gestures and dock taps.
        LinearLayout scenes = new LinearLayout(context);
        scenes.setGravity(Gravity.CENTER_VERTICAL);
        int[] sceneTitles = {R.string.CustomStudioPreviewChats, R.string.CustomStudioPreviewChat, R.string.CustomStudioPreviewMenu};
        previewTabs = new TextView[sceneTitles.length];
        for (int i = 0; i < sceneTitles.length; i++) {
            final int scene = i;
            TextView tab = segment(context, LocaleController.getString(sceneTitles[i]), 13);
            tab.setOnClickListener(v -> {
                if (previewMode != scene) {
                    previewMode = scene;
                    CustomUiDrawHelper.performHaptic(v, false);
                    updatePreviewTabs();
                    previewView.refreshBackground();
                }
            });
            previewTabs[i] = tab;
            scenes.addView(tab, new LinearLayout.LayoutParams(0, dp(44), 1f));
        }

        compareButton = segment(context, "", 12.5f);
        compareButton.setOnClickListener(v -> setComparing(!previewCompareBasic));
        compareButton.setOnTouchListener(new View.OnTouchListener() {
            private boolean previous;
            @Override
            public boolean onTouch(View v, MotionEvent event) {
                if (!v.isEnabled()) return false;
                switch (event.getActionMasked()) {
                    case MotionEvent.ACTION_DOWN:
                        previous = previewCompareBasic;
                        v.setPressed(true);
                        CustomUiDrawHelper.performHaptic(v, false);
                        setComparing(!previous);
                        break;
                    case MotionEvent.ACTION_CANCEL:
                    case MotionEvent.ACTION_UP:
                        v.setPressed(false);
                        boolean tapped = event.getActionMasked() == MotionEvent.ACTION_UP
                                && event.getEventTime() - event.getDownTime() < ViewConfiguration.getLongPressTimeout()
                                && event.getX() >= 0 && event.getX() < v.getWidth()
                                && event.getY() >= 0 && event.getY() < v.getHeight();
                        setComparing(previous);
                        if (tapped) v.performClick();
                        break;
                }
                return true;
            }
        });
        scenes.addView(compareButton, new LinearLayout.LayoutParams(0, dp(44), 1.48f));
        previewPane.addView(scenes, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, 48, 0, 2, 0, 2));

        LinearLayout editor = new LinearLayout(context);
        editor.setOrientation(LinearLayout.VERTICAL);
        modeBar = new InterfaceModeSelector(context, mode -> selectMode(context, mode));
        editor.addView(modeBar, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 12, 0, 12, 0));

        categoryScroll = createCategoryBar(context);
        editor.addView(categoryScroll, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));

        controlsScroll = new ScrollView(context);
        controlsScroll.setVerticalScrollBarEnabled(false);
        controlsContainer = new LinearLayout(context);
        controlsContainer.setOrientation(LinearLayout.VERTICAL);
        controlsContainer.setPadding(dp(12), dp(8), dp(12), dp(24));
        controlsScroll.addView(controlsContainer, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));
        editor.addView(controlsScroll, new LinearLayout.LayoutParams(LayoutHelper.MATCH_PARENT, 0, 1f));

        FrameLayout root = new FrameLayout(context) {
            @Override
            public boolean dispatchKeyEvent(KeyEvent event) {
                if (fragmentView == this && findShortcut.handle(this, event)) return true;
                return super.dispatchKeyEvent(event);
            }
        };
        root.setLayoutDirection(LocaleController.isRTL ? View.LAYOUT_DIRECTION_RTL : View.LAYOUT_DIRECTION_LTR);
        setHasOwnBackground(true);
        SettingsBackdrop.add(this, root, false);
        StudioLayout studio = new StudioLayout(context, previewPane, editor);
        root.addView(studio);
        fragmentView = root;
        search.setActionBarMenuItemSearchListener(new ActionBarMenuItem.ActionBarMenuItemSearchListener() {

            @Override
            public void onSearchExpand() {
                int session = ++searchSession;
                searchResults = new StudioSearchList(context, chrome.colors().rawAccent(), getResourceProvider(), entry -> {
                    if (session != searchSession || searchResults == null) return;
                    actionBar.closeSearchField();
                    selectCategory(entry.category, entry);
                });
                searchResults.bindInput(input, findShortcut);
                moreItem.setVisibility(View.GONE);
                studio.setVisibility(View.INVISIBLE);
                root.addView(searchResults);
            }

            @Override
            public void onTextChanged(EditText editText) {
                if (searchResults != null) searchResults.search(editText.getText());
            }

            @Override
            public void onSearchPressed(EditText editText) {
                if (searchResults != null) searchResults.submit();
            }

            @Override
            public void onSearchCollapse() {
                StudioSearchList closedResults = searchResults;
                searchResults = null;
                if (closedResults != null) {
                    int closedSession = searchSession;
                    closedResults.finishSearch(search, () -> searchSession == closedSession);
                    root.removeView(closedResults);
                }
                moreItem.setVisibility(View.VISIBLE);
                studio.setVisibility(View.VISIBLE);
                previewView.refreshContent();
            }
        });
        history.record(captureHistoryProfile());
        updateHistoryActions();
        refreshHeader();
        rebuildControls(context);
        return root;
    }

    /** Measure the available window, including split screen, without rebuilding a live slider. */
    private static class StudioLayout extends ViewGroup {
        private final View preview;
        private final View editor;
        private boolean sideBySide;

        StudioLayout(Context context, View preview, View editor) {
            super(context);
            this.preview = preview;
            this.editor = editor;
            addView(preview);
            addView(editor);
        }

        @Override
        protected void onMeasure(int widthSpec, int heightSpec) {
            int w = MeasureSpec.getSize(widthSpec);
            int h = MeasureSpec.getSize(heightSpec);
            sideBySide = h >= dp(142) && (w >= dp(690) || (w >= dp(540) && w > h));
            int split = sideBySide ? Math.min(dp(474), Math.round(w * 0.46f)) : 0;
            int previewW = Math.max(0, (sideBySide ? split + dp(6) : w) - dp(24));
            int previewH = sideBySide
                    ? Math.min(h - dp(20), previewW + dp(52))
                    : Math.min(dp(270), Math.min(h - dp(236), Math.round(h * 0.4f)));
            if (previewH < dp(122)) previewH = 0;
            preview.setVisibility(previewH == 0 ? INVISIBLE : VISIBLE);
            preview.measure(exact(previewW), exact(previewH));
            editor.measure(exact(w - split), exact(h - dp(10) - (sideBySide ? 0 : previewH)));
            setMeasuredDimension(w, h);
        }

        private static int exact(int size) {
            return MeasureSpec.makeMeasureSpec(Math.max(0, size), MeasureSpec.EXACTLY);
        }

        @Override
        protected void onLayout(boolean changed, int l, int t, int r, int b) {
            int pw = preview.getMeasuredWidth(), ph = preview.getMeasuredHeight();
            int ew = editor.getMeasuredWidth(), eh = editor.getMeasuredHeight();
            boolean rtl = sideBySide && LocaleController.isRTL;
            int x = rtl ? getWidth() - dp(12) - pw : dp(12);
            int y = dp(10);
            preview.layout(x, y, x + pw, y + ph);
            int ex = rtl ? 0 : getWidth() - ew;
            int ey = sideBySide ? y : y + ph;
            editor.layout(ex, ey, ex + ew, ey + eh);
        }
    }

    private HorizontalScrollView createCategoryBar(Context context) {
        HorizontalScrollView scroll = new HorizontalScrollView(context);
        scroll.setHorizontalScrollBarEnabled(false);
        scroll.setClipToPadding(false);
        scroll.setPadding(dp(12), 0, dp(12), 0);
        LinearLayout catRow = new LinearLayout(context);
        // Keep the platform row LTR; this screen mirrors the physical insertion order itself.
        catRow.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        boolean rtl = LocaleController.isRTL;
        int[] titles = StudioEntry.CATEGORY_TITLES;
        categoryTabs = new TextView[titles.length];
        for (int i = 0; i < titles.length; i++) {
            final int category = i;
            TextView tab = new TextView(context) {
                @Override
                protected void onDraw(Canvas canvas) {
                    super.onDraw(canvas);
                    boolean keyboardFocus = isFocused() && !isInTouchMode();
                    if (!isSelected() && !keyboardFocus) return;
                    Paint paint = getPaint();
                    int previousColor = paint.getColor();
                    paint.setColor(getCurrentTextColor());
                    if (isSelected()) {
                        canvas.drawRoundRect(dp(10), getHeight() - dp(4), getWidth() - dp(10), getHeight() - dp(1),
                                dp(1.5f), dp(1.5f), paint);
                    }
                    if (keyboardFocus) {
                        Paint.Style previousStyle = paint.getStyle();
                        float previousWidth = paint.getStrokeWidth();
                        paint.setStyle(Paint.Style.STROKE);
                        paint.setStrokeWidth(dp(1.5f));
                        canvas.drawRoundRect(dp(3), dp(3), getWidth() - dp(3), getHeight() - dp(3), dp(10), dp(10), paint);
                        paint.setStyle(previousStyle);
                        paint.setStrokeWidth(previousWidth);
                    }
                    paint.setColor(previousColor);
                }
            };
            tab.setText(LocaleController.getString(titles[i]));
            tab.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
            // Single-line scrolling shifts the draw origin and hides the focus ring and underline.
            tab.setMaxLines(1);
            tab.setTypeface(AndroidUtilities.bold());
            tab.setGravity(Gravity.CENTER);
            tab.setPadding(dp(11), dp(6), dp(11), dp(9));
            tab.setMinWidth(dp(52));
            tab.setMinHeight(dp(48));
            tab.setFocusable(true);
            tab.setId(View.generateViewId());
            if (i > 0) {
                TextView previous = categoryTabs[i - 1];
                previous.setNextFocusForwardId(tab.getId());
                tab.setAccessibilityTraversalAfter(previous.getId());
            }
            tab.setOnClickListener(v -> selectCategory(category, null));
            categoryTabs[i] = tab;
            catRow.addView(tab, rtl ? 0 : catRow.getChildCount(),
                    LayoutHelper.createLinear(LayoutHelper.WRAP_CONTENT, LayoutHelper.WRAP_CONTENT));
        }
        scroll.addView(catRow);
        // Keep the active tab (or a keyboard user's focused tab) in view after split-screen resize.
        scroll.addOnLayoutChangeListener((view, l, t, r, b, ol, ot, or, ob) -> {
            if (scroll != categoryScroll || r <= l || r - l == or - ol) return;
            View focused = scroll.findFocus();
            revealSelection(scroll, focused instanceof TextView ? focused : categoryTabs[activeCategory], false);
        });
        return scroll;
    }

    private static int surfaceColor() {
        return Theme.getColor(Theme.key_windowBackgroundWhite);
    }

    private static int accentColor() {
        return ColorUtils.setAlphaComponent(CustomUiConfig.getEffectiveAccent(
                Theme.getColor(Theme.key_featuredStickers_addButton)), 255);
    }

    private static int secondaryText(int surface) {
        return CustomUiDrawHelper.readableText(Theme.getColor(Theme.key_windowBackgroundWhiteGrayText), surface);
    }

    private static TextView segment(Context context, String title, float size) {
        TextView label = new TextView(context);
        label.setText(title);
        label.setGravity(Gravity.CENTER);
        label.setTypeface(AndroidUtilities.bold());
        label.setTextSize(TypedValue.COMPLEX_UNIT_DIP, size);
        label.setMaxLines(1);
        label.setEllipsize(TextUtils.TruncateAt.END);
        return label;
    }

    private boolean showsControls() {
        return activeCategory == CAT_WALLPAPER || CustomUiConfig.isCustomMode();
    }

    private void selectMode(Context context, int mode) {
        if (showsControls()) categoryOffsets[activeCategory] = controlsScroll.getScrollY();
        previewCompareBasic = false;
        CustomUiConfig.setInterfaceMode(mode);
        refreshHeader();
        rebuildControls(context);
        restorePosition();
    }

    private void selectCategory(int category, StudioEntry destination) {
        if (activeCategory == category && destination == null) {
            if (SharedConfig.animationsEnabled()) controlsScroll.smoothScrollTo(0, 0);
            else controlsScroll.scrollTo(0, 0);
            return;
        }
        pendingDestination = destination;
        TextView tab = categoryTabs[category];
        CustomUiDrawHelper.performHaptic(tab, false);
        if (activeCategory != category) {
            if (showsControls()) categoryOffsets[activeCategory] = controlsScroll.getScrollY();
            activeCategory = category;
            previewMode = category == CAT_CHAT ? 1 : 0;
            refreshHeader();
            revealSelection(categoryScroll, tab, true);
            rebuildControls(tab.getContext());
        } else if (!showsControls()) {
            rebuildControls(tab.getContext());
        }
        setComparing(false);
        previewView.refreshBackground();
        restorePosition();
    }

    private void restorePosition() {
        int session = searchSession;
        if (!showsControls()) {
            // Keep a search destination until the user explicitly enables customization.
            controlsScroll.scrollTo(0, 0);
            View hint = basicSearchHint;
            View button = enableCustomization;
            if (pendingDestination != null && hint != null && button != null) {
                AndroidUtilities.doOnPreDraw(controlsContainer, () -> {
                    if (session != searchSession || searchResults != null
                            || hint != basicSearchHint || !hint.isShown()) return;
                    boolean screenReader = AndroidUtilities.isAccessibilityScreenReaderEnabled();
                    View destination = screenReader ? hint : button;
                    revealBasicNotice(destination);
                    // IME dismissal can resize the viewport immediately after this pre-draw.
                    destination.post(() -> {
                        if (session == searchSession && searchResults == null
                                && hint == basicSearchHint && destination.isShown()) {
                            revealBasicNotice(destination);
                        }
                    });
                    if (screenReader) {
                        hint.performAccessibilityAction(AccessibilityNodeInfo.ACTION_ACCESSIBILITY_FOCUS, null);
                    } else if (!button.isInTouchMode()) {
                        button.requestFocus();
                    }
                    highlightResult(destination);
                });
            }
            return;
        }
        StudioEntry entry = pendingDestination;
        pendingDestination = null;
        int category = activeCategory;
        AndroidUtilities.doOnPreDraw(controlsContainer, () -> {
            if (session != searchSession || searchResults != null || activeCategory != category || !showsControls()) return;
            View focus = entry == null ? null : controlsContainer.findViewWithTag(entry);
            if (focus == null) {
                controlsScroll.scrollTo(0, categoryOffsets[category]);
                return;
            }
            // Reveal the slider's label too, but give accessibility focus to the adjustable control.
            View target = focus instanceof GlassBlurHelper.GlassSteppedSlider ? (View) focus.getParent() : focus;
            Rect bounds = new Rect();
            target.getDrawingRect(bounds);
            controlsContainer.offsetDescendantRectToMyCoords(target, bounds);
            // The search tag belongs to the group title, but a keyboard must reach its current choice.
            View label = (entry == StudioEntry.PRESETS || entry == StudioEntry.ACCENT)
                    && focus instanceof LinearLayout card && card.getChildCount() > 0 ? card.getChildAt(0) : focus;
            View choice = label.getLabelFor() == View.NO_ID ? null : controlsContainer.findViewById(label.getLabelFor());
            int top = bounds.top;
            if (choice != null && choice.getParent() instanceof View group
                    && group.getParent() instanceof HorizontalScrollView strip) {
                revealSelection(strip, choice, false);
                choice.getDrawingRect(bounds);
                controlsContainer.offsetDescendantRectToMyCoords(choice, bounds);
                // Keep both visible, prioritising the control if split-screen leaves too little room.
                top = Math.max(top, Math.min(bounds.top, bounds.bottom - controlsScroll.getHeight() + dp(24)));
                focus = choice;
            }
            controlsScroll.scrollTo(0, Math.max(0, top - dp(12)));
            if (AndroidUtilities.isAccessibilityScreenReaderEnabled()) {
                View spoken = focus != choice && entry.section == null && focus instanceof LinearLayout card
                        ? card.getChildAt(0) : focus;
                if (spoken != null) {
                    spoken.performAccessibilityAction(AccessibilityNodeInfo.ACTION_ACCESSIBILITY_FOCUS, null);
                }
            } else if (!focus.isInTouchMode()) {
                focus.requestFocus();
            }
            highlightResult(target);
        });
    }

    private void revealBasicNotice(View destination) {
        Rect visible = new Rect();
        if (!controlsScroll.getLocalVisibleRect(visible) || visible.isEmpty()) return;
        Rect bounds = new Rect();
        destination.getDrawingRect(bounds);
        controlsContainer.offsetDescendantRectToMyCoords(destination, bounds);
        if (bounds.top < visible.top || bounds.height() > visible.height()) {
            controlsScroll.scrollBy(0, bounds.top - visible.top);
        } else if (bounds.bottom > visible.bottom) {
            controlsScroll.scrollBy(0, bounds.bottom - visible.bottom);
        }
    }

    static void highlightResult(View target) {
        GradientDrawable mark = new GradientDrawable();
        mark.setCornerRadius(dp(12));
        mark.setColor(accentColor());
        mark.setBounds(0, 0, target.getWidth(), target.getHeight());
        mark.setAlpha(42);
        target.getOverlay().add(mark);
        if (!SharedConfig.animationsEnabled()) {
            // Keep a visible destination cue in reduced-motion mode, without animating it.
            target.postDelayed(() -> target.getOverlay().remove(mark), 870);
            return;
        }
        ObjectAnimator fade = ObjectAnimator.ofInt(mark, "alpha", 42, 0);
        fade.setStartDelay(220);
        fade.setDuration(650);
        fade.addListener(new AnimatorListenerAdapter() {
            @Override
            public void onAnimationEnd(Animator animation) {
                target.getOverlay().remove(mark);
            }
        });
        fade.start();
    }

    private void setComparing(boolean compare) {
        previewCompareBasic = compare && CustomUiConfig.isCustomMode();
        updatePreviewTabs();
        previewView.refreshContent();
    }

    private void updatePreviewTabs() {
        if (previewTabs == null || compareButton == null) return;
        LumaScreenPalette palette = chrome.colors();
        int surface = palette.surface();
        int normal = palette.secondary();
        int selected = palette.surfaceAccent();
        for (int i = 0; i < previewTabs.length; i++) {
            TextView tab = previewTabs[i];
            boolean active = previewMode == i;
            tab.setSelected(active);
            tab.setBackground(Theme.createSimpleSelectorRoundRectDrawable(dp(13),
                    active ? surface : Color.TRANSPARENT, palette.selector(), Color.WHITE));
            tab.setTextColor(active ? selected : normal);
        }
        compareButton.setVisibility(CustomUiConfig.isCustomMode() ? View.VISIBLE : View.GONE);
        compareButton.setSelected(previewCompareBasic);
        compareButton.setText(LocaleController.getString(previewCompareBasic
                ? R.string.CustomStudioCompareEnd : R.string.CustomStudioCompare));
        compareButton.setContentDescription(LocaleController.getString(previewCompareBasic
                ? R.string.CustomStudioCompareEnd : R.string.CustomStudioHoldCompare));
        compareButton.setTextColor(palette.accent());
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            compareButton.setTooltipText(compareButton.getContentDescription());
        }
    }

    private void refreshHeader() {
        headerAccent = chrome.colors().rawAccent();
        if (searchResults != null) searchResults.refreshColors(headerAccent);
        headerCustom = CustomUiConfig.isCustomMode();
        if (modeBar != null) modeBar.refresh(headerAccent, chrome.colors().surface());
        updateCategoryTabsVisual();
        updatePreviewTabs();
    }

    private void updateCategoryTabsVisual() {
        if (categoryTabs == null) return;
        int active = chrome.colors().accent();
        int idle = chrome.colors().secondary();
        for (int i = 0; i < categoryTabs.length; i++) {
            boolean selected = i == activeCategory;
            categoryTabs[i].setSelected(selected);
            categoryTabs[i].setTextColor(selected ? active : idle);
        }
    }

    private static void revealOnLayout(HorizontalScrollView scroll, View selected) {
        scroll.addOnLayoutChangeListener(new View.OnLayoutChangeListener() {
            @Override
            public void onLayoutChange(View view, int l, int t, int r, int b, int ol, int ot, int or, int ob) {
                if (r <= l || selected.getWidth() == 0) return;
                scroll.removeOnLayoutChangeListener(this);
                revealSelection(scroll, selected, false);
            }
        });
    }

    private static void revealSelection(HorizontalScrollView scroll, View selected, boolean animated) {
        int visible = scroll.getWidth() - scroll.getPaddingLeft() - scroll.getPaddingRight();
        int target = selected.getLeft() - (visible - selected.getWidth()) / 2;
        if (animated && SharedConfig.animationsEnabled()) {
            scroll.smoothScrollTo(target, 0);
        } else {
            scroll.scrollTo(target, 0);
        }
    }

    private void rebuildControls(Context context) {
        if (controlsContainer == null) {
            return;
        }
        undoButton = redoButton = null;
        basicSearchHint = enableCustomization = null;
        clearPresetSelection = null;
        wallpaperGallery = null;
        controlsContainer.removeAllViews();

        if (!showsControls()) {
            String title = pendingDestination != null ? pendingDestination.title()
                    : LocaleController.getString(R.string.CustomStudioBasicNoticeTitle);
            LinearLayout noticeCard = createSectionCard(context, title);
            TextView body = new TextView(context);
            body.setText(LocaleController.getString(pendingDestination != null
                    ? R.string.CustomStudioSearchCustomHint : R.string.CustomStudioBasicNoticeBody));
            chrome.bind(body, (v, palette) -> v.setTextColor(palette.surfaceSecondary()));
            body.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f);
            noticeCard.addView(body, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 2, 0, 12));

            TextView enableBtn = createPrimaryActionButton(context, LocaleController.getString(R.string.CustomStudioEnableCustomShort));
            enableBtn.setContentDescription(LocaleController.getString(R.string.CustomStudioEnableCustomBtn));
            enableBtn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14.5f);
            enableBtn.setFocusable(true);
            enableBtn.setOnClickListener(v -> selectMode(context, CustomUiConfig.MODE_CUSTOM));
            basicSearchHint = body;
            enableCustomization = enableBtn;
            noticeCard.addView(enableBtn, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));
            controlsContainer.addView(noticeCard, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 0, 0, 10));
            return;
        }

        switch (activeCategory) {
            case CAT_STYLES:
                buildStylesCategory(context);
                break;
            case CAT_WALLPAPER:
                buildWallpaperCategory(context);
                break;
            case CAT_BUTTONS:
                buildButtonsCategory(context);
                break;
            case CAT_PANELS:
                buildPanelsCategory(context);
                break;
            case CAT_ROWS:
                buildRowsCategory(context);
                break;
            case CAT_CHAT:
                buildChatCategory(context);
                break;
        }
    }

    private void updateThemeButton() {
        boolean night = Theme.isCurrentThemeDark();
        themeButton.setTextAndIcon(LocaleController.getString(night
                ? R.string.CustomStudioDayTheme : R.string.CustomStudioNightTheme),
                night ? R.drawable.menu_day_mode_24 : R.drawable.menu_night_mode_24);
    }

    // Keep home switches in the local undo snapshot without changing the transferable profile.
    private static String captureHistoryProfile() {
        return (MainScreenBackground.isAutoHideBarsEnabled() ? "1" : "0")
                + (MainScreenBackground.isFolderCarouselEnabled() ? "1" : "0")
                + CustomUiConfig.exportProfileJson();
    }

    private static boolean restoreHistoryProfile(String snapshot) {
        final String profile = snapshot.substring(2);
        if (!profile.equals(CustomUiConfig.exportProfileJson()) && !CustomUiConfig.importProfileJson(profile)) {
            return false;
        }
        final boolean autoHide = snapshot.charAt(0) == '1';
        final boolean carousel = snapshot.charAt(1) == '1';
        if (autoHide != MainScreenBackground.isAutoHideBarsEnabled()) {
            MainScreenBackground.setAutoHideBarsEnabled(autoHide);
        }
        if (carousel != MainScreenBackground.isFolderCarouselEnabled()) {
            MainScreenBackground.setFolderCarouselEnabled(carousel);
        }
        return true;
    }

    private void recordStyleChange() {
        if (history.record(captureHistoryProfile())) updateHistoryActions();
    }

    private void updateHistoryActions() {
        if (moreItem != null) {
            moreItem.setSubItemShown(MENU_UNDO, history.canUndo());
            moreItem.setSubItemShown(MENU_REDO, history.canRedo());
        }
        if (undoButton != null && redoButton != null) {
            undoButton.setEnabled(history.canUndo());
            undoButton.setAlpha(history.canUndo() ? 1f : 0.38f);
            redoButton.setEnabled(history.canRedo());
            redoButton.setAlpha(history.canRedo() ? 1f : 0.38f);
        }
    }

    // A profile may have changed during a pause or before queued notifications arrived.
    private boolean syncCurrentProfile(Context context) {
        if (!history.record(captureHistoryProfile())) return false;
        refreshHeader();
        rebuildControls(context);
        updateHistoryActions();
        return true;
    }

    private void moveInHistory(Context context, boolean redo) {
        if (sliderInteracting || !isStudioActive(context) || controlsContainer == null) return;
        if (syncCurrentProfile(context) || !history.move(redo, CustomInterfaceStudioActivity::restoreHistoryProfile)) return;
        pendingDestination = null;
        previewCompareBasic = false;
        refreshHeader();
        rebuildControls(context);
        updateHistoryActions();
        previewView.refreshContent();
    }

    private ImageView historyButton(Context context, boolean redo) {
        ImageView button = new ImageView(context);
        button.setImageResource(redo ? R.drawable.iv_redo : R.drawable.iv_undo);
        button.setScaleType(ImageView.ScaleType.CENTER);
        if (LocaleController.isRTL) button.setScaleX(-1);
        chrome.bind(button, (v, palette) -> {
            v.setColorFilter(palette.accent(), PorterDuff.Mode.SRC_IN);
            v.setBackground(Theme.createSimpleSelectorRoundRectDrawable(dp(14), palette.page(), palette.selector(), Color.WHITE));
            stylePresetFocus(v, CustomUiDrawHelper.contrastText(palette.page()));
        });
        button.setContentDescription(LocaleController.getString(redo
                ? R.string.CustomStudioRedoStyle : R.string.CustomStudioUndoStyle));
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) button.setTooltipText(button.getContentDescription());
        button.setOnClickListener(v -> {
            CustomUiDrawHelper.performHaptic(v, false);
            moveInHistory(context, redo);
        });
        ModActionKeys.bind(button);
        return button;
    }

    private static void stylePresetFocus(View view, int color) {
        view.setFocusable(true);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) view.setDefaultFocusHighlightEnabled(false);
        GradientDrawable ring = new GradientDrawable();
        ring.setCornerRadius(dp(14));
        ring.setStroke(dp(2), color);
        android.graphics.drawable.StateListDrawable focus = new android.graphics.drawable.StateListDrawable();
        focus.addState(new int[]{android.R.attr.state_enabled, android.R.attr.state_focused,
                android.R.attr.state_window_focused}, ring);
        view.setForeground(focus);
    }

    private View createPresetActions(Context context, TextView random) {
        random.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14.5f);
        stylePresetFocus(random, random.getCurrentTextColor());
        ModActionKeys.bind(random);
        undoButton = historyButton(context, false);
        redoButton = historyButton(context, true);
        boolean rtl = LocaleController.isRTL;
        LinearLayout historyActions = new LinearLayout(context);
        historyActions.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        historyActions.addView(rtl ? redoButton : undoButton, LayoutHelper.createLinear(48, 48));
        historyActions.addView(rtl ? undoButton : redoButton, LayoutHelper.createLinear(48, 48, 6, 0, 0, 0));

        FrameLayout actions = new FrameLayout(context) {
            @Override
            protected void onMeasure(int widthSpec, int heightSpec) {
                int titleWidth = (int) Math.ceil(Layout.getDesiredWidth(random.getText(), random.getPaint()))
                        + random.getPaddingLeft() + random.getPaddingRight();
                // Give history its own row rather than splitting the action in the middle of a word.
                boolean stack = MeasureSpec.getSize(widthSpec) < Math.max(dp(120), titleWidth) + dp(108);
                FrameLayout.LayoutParams label = (FrameLayout.LayoutParams) random.getLayoutParams();
                label.leftMargin = !stack && rtl ? dp(108) : 0;
                label.rightMargin = !stack && !rtl ? dp(108) : 0;
                label.bottomMargin = stack ? dp(54) : 0;
                FrameLayout.LayoutParams tools = (FrameLayout.LayoutParams) historyActions.getLayoutParams();
                tools.gravity = stack ? Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL
                        : LayoutHelper.getAbsoluteGravityEnd() | Gravity.CENTER_VERTICAL;
                super.onMeasure(widthSpec, heightSpec);
            }
        };
        actions.addView(random, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));
        actions.addView(historyActions, LayoutHelper.createFrame(LayoutHelper.WRAP_CONTENT, 48));
        return actions;
    }

    // ---- CATEGORY 0: GLOBAL STYLES & PRESETS ----
    private void buildStylesCategory(Context context) {
        LinearLayout presetsCard = createSectionCard(context, StudioEntry.PRESETS);
        String[] presetNames = new String[PRESET_NAMES.length];
        for (int i = 0; i < presetNames.length; i++) presetNames[i] = LocaleController.getString(PRESET_NAMES[i]);
        int currentIndex = StyleCatalog.indexOf(CustomUiConfig.getActivePreset());
        presetsCard.addView(createVisualPresetGallery(context, presetNames, currentIndex, idx -> {
            CustomUiConfig.applyPreset(StyleCatalog.idAt(idx));
            refreshHeader();
            rebuildControls(context);
        }));

        View currentPreset = presetsCard.findViewWithTag(currentIndex);
        if (currentPreset == null) currentPreset = presetsCard.findViewWithTag(0);
        if (currentPreset != null) presetsCard.getChildAt(0).setLabelFor(currentPreset.getId());

        TextView rndBtn = createPrimaryActionButton(context, StudioEntry.RANDOMIZE_BTN);
        rndBtn.setOnClickListener(v -> {
            CustomUiDrawHelper.performHaptic(v, true);
            CustomUiConfig.applyRandomHarmonicStyle();
            refreshHeader();
            rebuildControls(context);
        });
        presetsCard.addView(createPresetActions(context, rndBtn),
                LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 10, 0, 0));
        updateHistoryActions();
        controlsContainer.addView(presetsCard, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 0, 0, 10));

        LinearLayout slotsCard = createSectionCard(context, StudioEntry.PROFILES);
        for (int i = 0; i < CustomUiConfig.USER_SLOT_COUNT; i++) {
            slotsCard.addView(createSlotRow(context, i), LayoutHelper.createLinear(
                    LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, i == 0 ? 0 : 6, 0, 0));
        }
        controlsContainer.addView(slotsCard, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 0, 0, 10));

        // Accent color swatches
        LinearLayout accentCard = createSectionCard(context, StudioEntry.ACCENT);
        View automatic = createToggleRow(context, StudioEntry.SYSTEM_ACCENT,
                LocaleController.getString(Build.VERSION.SDK_INT >= 31
                        ? R.string.LumaSystemAccentHint : R.string.LumaSystemAccentLegacy),
                CustomUiConfig.isSystemAccent(), enabled -> {
                    CustomUiConfig.setSystemAccent(enabled);
                    refreshHeader();
                    rebuildControls(context);
                });
        automatic.setId(View.generateViewId());
        accentCard.addView(automatic);
        if (CustomUiConfig.isSystemAccent()) accentCard.getChildAt(0).setLabelFor(automatic.getId());
        accentCard.addView(createAccentSwatchRow(context, accentCard.getChildAt(0)));
        accentCard.addView(createToggleRow(context, StudioEntry.TONAL_CARDS,
                LocaleController.getString(R.string.LumaTonalCardsHint),
                CustomUiConfig.isTonalCards(), CustomUiConfig::setTonalCards));
        controlsContainer.addView(accentCard, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 0, 0, 10));

        // Global geometry & micro-interactions
        LinearLayout microCard = createSectionCard(context, StudioEntry.EFFECTS);
        microCard.addView(createSliderRow(context, StudioEntry.CORNER_SCALE,
                60, 140, 5, CustomUiConfig.getCornerScalePct(), "%",
                CustomUiConfig::setCornerScalePct));

        MotionPreview motionPreview = new MotionPreview(context, accentColor(), surfaceColor());
        microCard.addView(createToggleRow(context, StudioEntry.LUMA_MOTION,
                LocaleController.getString(R.string.LumaMotionHint),
                CustomUiConfig.isLumaMotionEnabled(), enabled -> {
                    CustomUiConfig.setLumaMotionEnabled(enabled);
                    if (enabled) motionPreview.play();
                }));
        addChipSelector(microCard, StudioEntry.MOTION_STYLE, new String[]{
                LocaleController.getString(R.string.LumaMotionSmooth),
                LocaleController.getString(R.string.LumaMotionQuick),
                LocaleController.getString(R.string.LumaMotionSpring)
        }, CustomUiConfig.getMotionStyle(), style -> {
            CustomUiConfig.setMotionStyle(style);
            motionPreview.play();
        });
        microCard.addView(motionPreview);
        microCard.addView(createSliderRow(context, StudioEntry.ANIM_SPEED,
                50, 150, 10, CustomUiConfig.getUiAnimSpeedPct(), "%", speed -> {
                    CustomUiConfig.setUiAnimSpeedPct(speed);
                    motionPreview.afterSpeedChange();
                }));

        String[] bounceLabels = {
                LocaleController.getString(R.string.ControlCenterOff),
                LocaleController.getString(R.string.CustomStudioBounceSubtle),
                LocaleController.getString(R.string.CustomStudioBounceSnappy),
                LocaleController.getString(R.string.CustomStudioBounceElastic)
        };
        addChipSelector(microCard, StudioEntry.PRESS_BOUNCE, bounceLabels, CustomUiConfig.getPressBounceLevel(),
                CustomUiConfig::setPressBounceLevel);

        microCard.addView(createToggleRow(context, StudioEntry.GLASS_SHEEN,
                LocaleController.getString(R.string.CustomStudioGlassSheenSub),
                CustomUiConfig.isGlassSpecularSheen(),
                CustomUiConfig::setGlassSpecularSheen));

        microCard.addView(createToggleRow(context, StudioEntry.PRISM_RIM,
                LocaleController.getString(R.string.CustomStudioPrismRimSub),
                CustomUiConfig.isGlassPrismRim(),
                CustomUiConfig::setGlassPrismRim));

        String[] hapticLabels = {
                LocaleController.getString(R.string.ControlCenterOff),
                LocaleController.getString(R.string.CustomStudioHapticSoft),
                LocaleController.getString(R.string.CustomStudioHapticCrisp)
        };
        addChipSelector(microCard, StudioEntry.HAPTICS, hapticLabels, CustomUiConfig.getHapticLevel(),
                CustomUiConfig::setHapticLevel);

        controlsContainer.addView(microCard, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 0, 0, 10));
    }

    private static String slotTitle(int index, CustomUiConfig.SavedStyle saved) {
        return saved == null || saved.name.isEmpty()
                ? LocaleController.formatString(R.string.CustomStudioSlotLabel, index + 1) : saved.name;
    }

    private View createSlotRow(Context context, int index) {
        CustomUiConfig.SavedStyle saved = CustomUiConfig.getSavedStyle(index);
        String title = slotTitle(index, saved);
        int color = saved == null || saved.accent == 0
                ? Theme.getColor(Theme.key_featuredStickers_addButton) : ColorUtils.setAlphaComponent(saved.accent, 255);
        int fill = saved == null ? Theme.getColor(Theme.key_windowBackgroundGray)
                : ColorUtils.blendARGB(surfaceColor(), color, Theme.isCurrentThemeDark() ? 0.18f : 0.09f);
        boolean rtl = LocaleController.isRTL;

        TextView marker = new TextView(context);
        marker.setGravity(Gravity.CENTER);
        marker.setIncludeFontPadding(false);
        marker.setTypeface(AndroidUtilities.bold());
        marker.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        if (saved == null) {
            marker.setText("+");
            marker.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 21);
            marker.setTextColor(CustomUiDrawHelper.readableText(color, fill));
        } else {
            GradientDrawable swatch = new GradientDrawable();
            swatch.setCornerRadius(dp(10));
            swatch.setColor(color);
            swatch.setStroke(dp(1), CustomUiDrawHelper.ensureContrast(color, fill, 3));
            marker.setBackground(swatch);
            marker.setText(String.valueOf(index + 1));
            marker.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
            marker.setTextColor(CustomUiDrawHelper.contrastText(color));
        }
        LinearLayout labels = new LinearLayout(context);
        labels.setOrientation(LinearLayout.VERTICAL);
        labels.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
        TextView name = new TextView(context);
        name.setText(title);
        name.setGravity(LayoutHelper.getAbsoluteGravityStart());
        name.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        name.setTypeface(AndroidUtilities.bold());
        name.setTextColor(CustomUiDrawHelper.readableText(Theme.getColor(Theme.key_windowBackgroundWhiteBlackText), fill));
        labels.addView(name);
        TextView detail = new TextView(context);
        detail.setText(saved == null ? LocaleController.getString(R.string.CustomStudioSlotSave)
                : presetName(saved.preset) + " · " + (saved.accent == 0
                        ? LocaleController.getString(R.string.CustomStudioThemeAccent) : CustomUiConfig.formatAccentHex(color)));
        detail.setGravity(LayoutHelper.getAbsoluteGravityStart());
        detail.setTextColor(secondaryText(fill));
        detail.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
        labels.addView(detail);
        ImageView arrow = new ImageView(context);
        arrow.setImageResource(saved == null ? R.drawable.msg_arrowright : R.drawable.ic_ab_other);
        arrow.setColorFilter(secondaryText(fill), PorterDuff.Mode.SRC_IN);
        arrow.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        if (rtl) arrow.setScaleX(-1);

        int markerSize = Math.max(dp(32), name.getLineHeight() + dp(4));
        FrameLayout row = new FrameLayout(context) {
            @Override
            protected void onMeasure(int widthSpec, int heightSpec) {
                int room = MeasureSpec.getSize(widthSpec) - getPaddingLeft() - getPaddingRight();
                int readable = Math.max(dp(120), Math.round(name.getTextSize() * 8));
                boolean stack = room - markerSize - dp(40) < readable;
                FrameLayout.LayoutParams badge = (FrameLayout.LayoutParams) marker.getLayoutParams();
                FrameLayout.LayoutParams icon = (FrameLayout.LayoutParams) arrow.getLayoutParams();
                FrameLayout.LayoutParams text = (FrameLayout.LayoutParams) labels.getLayoutParams();
                badge.gravity = LayoutHelper.getAbsoluteGravityStart() | (stack ? Gravity.TOP : Gravity.CENTER_VERTICAL);
                icon.gravity = LayoutHelper.getAbsoluteGravityEnd() | (stack ? Gravity.TOP : Gravity.CENTER_VERTICAL);
                icon.topMargin = stack ? (markerSize - dp(20)) / 2 : 0;
                text.topMargin = stack ? markerSize + dp(4) : 0;
                text.leftMargin = stack ? 0 : rtl ? dp(30) : markerSize + dp(10);
                text.rightMargin = stack ? 0 : rtl ? markerSize + dp(10) : dp(30);
                super.onMeasure(widthSpec, heightSpec);
            }

            @Override
            public CharSequence getAccessibilityClassName() {
                return "android.widget.Button";
            }
        };
        row.setMinimumHeight(dp(52));
        row.setPadding(dp(12), dp(8), dp(12), dp(8));
        row.setBackground(Theme.createSimpleSelectorRoundRectDrawable(dp(13), fill, Theme.getColor(Theme.key_listSelector), Color.WHITE));
        row.addView(marker, new FrameLayout.LayoutParams(markerSize, markerSize));
        row.addView(labels, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));
        row.addView(arrow, LayoutHelper.createFrame(20, 20));
        String slot = LocaleController.formatString(R.string.CustomStudioSlotLabel, index + 1);
        row.setContentDescription((slot.equals(title) ? "" : slot + ", ") + title + ", " + detail.getText());
        stylePresetFocus(row, CustomUiDrawHelper.contrastText(fill));
        row.setOnClickListener(v -> {
            CustomUiDrawHelper.performHaptic(v, false);
            if (saved == null) {
                editSlotName(context, index, null);
            } else {
                showUserSlotDialog(context, index, saved);
            }
        });
        ModActionKeys.bind(row);
        return row;
    }

    private boolean matchesStudioSlot(Context context, int index, CustomUiConfig.SavedStyle saved) {
        if (CustomUiConfig.isCurrentSavedStyle(index, saved)) return true;
        Toast.makeText(context, LocaleController.getString(R.string.CustomStudioSlotChanged), Toast.LENGTH_SHORT).show();
        rebuildControls(context);
        return false;
    }

    private void editSlotName(Context context, int index, CustomUiConfig.SavedStyle saved) {
        EditText input = new EditText(context);
        input.setSingleLine(true);
        input.setFilters(new InputFilter[]{new InputFilter.LengthFilter(32)});
        input.setTextColor(Theme.getColor(Theme.key_dialogTextBlack));
        input.setHintTextColor(Theme.getColor(Theme.key_dialogTextHint));
        input.setHint(LocaleController.getString(R.string.CustomStudioSlotName));
        if (saved != null) {
            input.setText(saved.name);
            input.selectAll();
        }
        FrameLayout box = new FrameLayout(context);
        box.setPadding(dp(20), dp(8), dp(20), dp(4));
        box.addView(input, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));
        showStudioDialog(new AlertDialog.Builder(context, Theme.getWindowsProvider(getResourceProvider()))
                .setTitle(LocaleController.getString(saved == null ? R.string.CustomStudioSlotSave : R.string.Rename))
                .setView(box)
                .setNegativeButton(LocaleController.getString(R.string.Cancel), null)
                .setPositiveButton(LocaleController.getString(R.string.Save), (d, w) -> {
                    if (!isStudioDialogActive(d) || !matchesStudioSlot(context, index, saved)) return;
                    String name = input.getText().toString();
                    if (saved == null) {
                        saveStyle(context, index, name);
                    } else {
                        CustomUiConfig.renameUserSlot(index, name);
                        rebuildControls(context);
                    }
                }).create());
    }

    private void saveStyle(Context context, int index, String name) {
        boolean saved = CustomUiConfig.saveUserSlot(index, name);
        Toast.makeText(context, LocaleController.getString(saved ? R.string.CustomStudioSlotSavedToast
                : R.string.CustomStudioSlotError), Toast.LENGTH_SHORT).show();
        if (saved) rebuildControls(context);
    }

    private void showUserSlotDialog(Context context, int index, CustomUiConfig.SavedStyle saved) {
        String title = slotTitle(index, saved);
        CharSequence[] items = {
                LocaleController.getString(R.string.CustomStudioSlotLoad),
                LocaleController.getString(R.string.Rename),
                LocaleController.getString(R.string.CustomStudioSlotReplace),
                LocaleController.getString(R.string.CustomStudioSlotClear)
        };
        showStudioDialog(new AlertDialog.Builder(context, Theme.getWindowsProvider(getResourceProvider()))
                .setTitle(title)
                .setItems(items, (dialog, which) -> {
                    if (!isStudioDialogActive(dialog) || !matchesStudioSlot(context, index, saved)) return;
                    if (which == 0) {
                        boolean loaded = CustomUiConfig.loadUserSlot(index);
                        Toast.makeText(context, LocaleController.getString(loaded ? R.string.CustomStudioSlotLoadedToast
                                : R.string.CustomStudioSlotError), Toast.LENGTH_SHORT).show();
                        if (loaded) {
                            refreshHeader();
                            rebuildControls(context);
                        }
                    } else if (which == 1) {
                        editSlotName(context, index, saved);
                    } else {
                        boolean clear = which == 3;
                        showStudioDialog(new AlertDialog.Builder(context, Theme.getWindowsProvider(getResourceProvider()))
                                .setTitle(items[which])
                                .setMessage(LocaleController.formatString(clear ? R.string.CustomStudioSlotDeletePrompt
                                        : R.string.CustomStudioSlotReplacePrompt, title))
                                .setNegativeButton(LocaleController.getString(R.string.Cancel), null)
                                .setPositiveButton(LocaleController.getString(clear ? R.string.Delete : R.string.Replace), (d, w) -> {
                                    if (!isStudioDialogActive(d) || !matchesStudioSlot(context, index, saved)) return;
                                    if (clear) {
                                        CustomUiConfig.clearUserSlot(index);
                                        rebuildControls(context);
                                    } else {
                                        saveStyle(context, index, saved.name);
                                    }
                                }).create());
                    }
                }).create());
    }

    private void showClientTitleDialog(Context context) {
        EditText input = new EditText(context);
        input.setHint(LocaleController.getString(R.string.CustomStudioClientTitleHint));
        String shownTitle = MainScreenBackground.getCustomClientTitleRaw();
        input.setText(shownTitle);
        input.setTextColor(Theme.getColor(Theme.key_dialogTextBlack));
        input.setHintTextColor(Theme.getColor(Theme.key_dialogTextHint));
        input.setSingleLine(true);
        FrameLayout box = new FrameLayout(context);
        box.setPadding(dp(20), dp(8), dp(20), dp(4));
        box.addView(input, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));

        showStudioDialog(new AlertDialog.Builder(context, Theme.getWindowsProvider(getResourceProvider()))
                .setTitle(LocaleController.getString(R.string.CustomStudioClientTitle))
                .setView(box)
                .setNegativeButton(LocaleController.getString(R.string.Cancel), null)
                .setPositiveButton(LocaleController.getString(R.string.OK), (d, w) -> {
                    if (!isStudioDialogActive(d)) return;
                    if (!TextUtils.equals(shownTitle, MainScreenBackground.getCustomClientTitleRaw())) {
                        Toast.makeText(context, LocaleController.getString(R.string.CustomStudioClientTitleChanged), Toast.LENGTH_SHORT).show();
                        rebuildControls(context);
                        return;
                    }
                    MainScreenBackground.setClientTitle(input.getText() != null ? input.getText().toString() : "");
                    rebuildControls(context);
                    if (previewView != null) previewView.refreshBackground();
                })
                .create());
    }

    // ---- CATEGORY 1: LIVE WALLPAPERS & SWIPE PHYSICS ----
    private void buildWallpaperCategory(Context context) {
        LinearLayout wpSourceCard = createSectionCard(context, StudioEntry.WALLPAPERS);
        TextView openEditorBtn = createPrimaryActionButton(context, StudioEntry.OPEN_WP_EDITOR);
        openEditorBtn.setOnClickListener(v -> {
            returningFromWallpaper = true;
            presentFragment(new MainScreenStyleActivity(false));
        });
        wpSourceCard.addView(openEditorBtn, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 2, 0, 8));

        wpSourceCard.addView(createSubLabel(context, StudioEntry.QUICK_LIVE_PICK));
        wallpaperGallery = new WallpaperGallery(context, MainScreenBackground.getSource(), accentColor(),
                MainScreenBackground::setPreset);
        chrome.bind(wallpaperGallery, (v, palette) -> v.updateAccent(palette.rawAccent()));
        wpSourceCard.addView(wallpaperGallery);

        int percentPerStep = 100 / MainScreenBackground.MAX_STEP;
        wpSourceCard.addView(createSliderRow(context, StudioEntry.MAIN_BG_BLUR,
                0, 100, percentPerStep, MainScreenBackground.getBlurStep() * percentPerStep, "%",
                value -> previewWallpaperStep(true, value / percentPerStep)));
        wpSourceCard.addView(createSliderRow(context, StudioEntry.MAIN_BG_TRANSPARENCY,
                0, 100, percentPerStep, MainScreenBackground.getTransparencyStep() * percentPerStep, "%",
                value -> previewWallpaperStep(false, value / percentPerStep)));

        wpSourceCard.addView(createSubLabel(context, StudioEntry.MAIN_BG_STYLE_HEADER));
        GlassStylePicker textures = new GlassStylePicker(context, MainScreenBackground.getStyle(), accentColor(),
                surfaceColor(), MainScreenBackground::setStyle);
        chrome.bind(textures, (v, palette) -> v.updateColors(palette.rawAccent(), palette.surface(), palette.surfaceText(), palette.surfaceSecondary(), palette.page()));
        textures.renderSamples(null);
        wpSourceCard.addView(textures);
        controlsContainer.addView(wpSourceCard, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 0, 0, 10));

        LinearLayout swipeCard = createSectionCard(context, StudioEntry.MOTION);
        swipeCard.addView(createToggleRow(context, StudioEntry.WP_SWIPE_ENABLE,
                LocaleController.getString(R.string.CustomStudioWpSwipeEnableSub),
                CustomUiConfig.isWallpaperSwipeEnabled(),
                CustomUiConfig::setWallpaperSwipeEnabled));

        swipeCard.addView(createSliderRow(context, StudioEntry.WP_SWIPE_POWER,
                0, 200, 10, CustomUiConfig.getWallpaperSwipeIntensityPct(), "%",
                CustomUiConfig::setWallpaperSwipeIntensityPct));

        swipeCard.addView(createSliderRow(context, StudioEntry.WP_ANIM_SPEED,
                25, 200, 15, CustomUiConfig.getWallpaperAnimSpeedPct(), "%",
                CustomUiConfig::setWallpaperAnimSpeedPct));

        swipeCard.addView(createSliderRow(context, StudioEntry.WP_THEME_TINT,
                0, 80, 5, CustomUiConfig.getWallpaperThemeTintPct(), "%",
                CustomUiConfig::setWallpaperThemeTintPct));

        String[] touchFxLabels = {
                LocaleController.getString(R.string.ControlCenterOff),
                LocaleController.getString(R.string.CustomStudioWpFxRipples),
                LocaleController.getString(R.string.CustomStudioWpFxMagnetic),
                LocaleController.getString(R.string.CustomStudioWpFxStardust),
                LocaleController.getString(R.string.CustomStudioWpFxPrism)
        };
        addChipSelector(swipeCard, StudioEntry.WP_TOUCH_FX, touchFxLabels,
                CustomUiConfig.getWallpaperTouchEffectStyle(),
                CustomUiConfig::setWallpaperTouchEffectStyle);

        swipeCard.addView(createToggleRow(context, StudioEntry.WP_SPRING_INERTIA,
                LocaleController.getString(R.string.CustomStudioWpSpringInertiaSub),
                CustomUiConfig.isWallpaperSpringInertiaEnabled(),
                CustomUiConfig::setWallpaperSpringInertia));

        swipeCard.addView(createToggleRow(context, StudioEntry.WP_GYRO_TILT,
                LocaleController.getString(R.string.CustomStudioWpGyroTiltSub),
                CustomUiConfig.isWallpaperGyroRaw(),
                CustomUiConfig::setWallpaperGyroTilt));

        swipeCard.addView(createToggleRow(context, StudioEntry.WP_SYSTEM_FORWARD,
                LocaleController.getString(R.string.CustomStudioWpSystemForwardSub),
                CustomUiConfig.isWallpaperSystemForwardRaw(),
                CustomUiConfig::setWallpaperSystemForward));

        swipeCard.addView(createToggleRow(context, StudioEntry.WP_CHAT_PARALLAX,
                LocaleController.getString(R.string.CustomStudioWpChatParallaxSub),
                CustomUiConfig.isWallpaperChatParallaxRaw(),
                CustomUiConfig::setWallpaperChatParallax));

        swipeCard.addView(createToggleRow(context, StudioEntry.WP_SYNC_CHATS,
                LocaleController.getString(R.string.CustomStudioWpSyncChatsSub),
                CustomUiConfig.isWallpaperSyncToChats(),
                CustomUiConfig::setWallpaperSyncToChats));

        swipeCard.addView(createToggleRow(context, StudioEntry.WP_PARALLAX_INVERT,
                LocaleController.getString(R.string.CustomStudioWpParallaxInvertSub),
                CustomUiConfig.isWallpaperParallaxInvert(),
                CustomUiConfig::setWallpaperParallaxInvert));

        controlsContainer.addView(swipeCard, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 0, 0, 10));
    }

    // ---- CATEGORY 2: EVERY BUTTON & FAB ----
    private void buildButtonsCategory(Context context) {
        String[] fabShapes = {
                LocaleController.getString(R.string.CustomStudioShapeCircle),
                LocaleController.getString(R.string.CustomStudioShapeSquircle),
                LocaleController.getString(R.string.CustomStudioShapeRounded),
                LocaleController.getString(R.string.CustomStudioShapePill),
                LocaleController.getString(R.string.CustomStudioShapeCut)
        };
        String[] btnStyles = {
                LocaleController.getString(R.string.CustomStudioBtnSolid),
                LocaleController.getString(R.string.CustomStudioBtnGlass),
                LocaleController.getString(R.string.CustomStudioBtnGradient),
                LocaleController.getString(R.string.CustomStudioBtnOutlined),
                LocaleController.getString(R.string.CustomStudioBtnGlowing)
        };

        LinearLayout fabCard = createSectionCard(context, StudioEntry.FAB);
        addChipSelector(fabCard, StudioEntry.SHAPE, fabShapes, CustomUiConfig.getFabShape(), CustomUiConfig::setFabShape);

        addChipSelector(fabCard, StudioEntry.FAB_STYLE, btnStyles, CustomUiConfig.getFabStyle(), CustomUiConfig::setFabStyle);

        fabCard.addView(createSliderRow(context, StudioEntry.FAB_SIZE,
                44, 64, 2, CustomUiConfig.getFabSizeDp(), " dp", CustomUiConfig::setFabSizeDp));
        fabCard.addView(createSliderRow(context, StudioEntry.FAB_RADIUS,
                6, 28, 2, CustomUiConfig.getFabCornerRadiusDp(), " dp", CustomUiConfig::setFabCornerRadiusDp));
        fabCard.addView(createSliderRow(context, StudioEntry.FAB_ICON_SCALE,
                75, 125, 5, CustomUiConfig.getFabIconScalePct(), "%", CustomUiConfig::setFabIconScalePct));
        fabCard.addView(createSliderRow(context, StudioEntry.FAB_OPACITY,
                35, 100, 5, CustomUiConfig.getFabGlassAlphaPct(), "%", CustomUiConfig::setFabGlassAlphaPct));
        fabCard.addView(createSliderRow(context, StudioEntry.BORDER_WIDTH,
                0, 25, 1, CustomUiConfig.getFabBorderWidthTenths(), " dp", CustomUiConfig::setFabBorderWidthTenths));
        String[] secFabLabels = {
                LocaleController.getString(R.string.CustomStudioSecFabStories),
                LocaleController.getString(R.string.CustomStudioSecFabControl),
                LocaleController.getString(R.string.CustomStudioSecFabStudio),
                LocaleController.getString(R.string.CustomStudioSecFabSaved),
                LocaleController.getString(R.string.CustomStudioSecFabHidden)
        };
        addChipSelector(fabCard, StudioEntry.SEC_FAB, secFabLabels,
                CustomUiConfig.getSecondaryFabAction(), CustomUiConfig::setSecondaryFabAction);
        controlsContainer.addView(fabCard, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 0, 0, 10));

        // Header & Back Icon Buttons
        String[] iconBtnStyles = {
                LocaleController.getString(R.string.CustomStudioIconBare),
                LocaleController.getString(R.string.CustomStudioIconCircleGlass),
                LocaleController.getString(R.string.CustomStudioIconSquircleGlass),
                LocaleController.getString(R.string.CustomStudioIconOutlined),
                LocaleController.getString(R.string.CustomStudioIconSoftTint)
        };
        LinearLayout hdrBtnCard = createSectionCard(context, StudioEntry.HEADER_BUTTONS);
        hdrBtnCard.addView(createChipSelector(context, iconBtnStyles, CustomUiConfig.getHeaderButtonStyle(), CustomUiConfig::setHeaderButtonStyle));
        hdrBtnCard.addView(createSliderRow(context, StudioEntry.HEADER_BUTTONS_RADIUS,
                6, 22, 2, CustomUiConfig.getHeaderButtonRadiusDp(), " dp", CustomUiConfig::setHeaderButtonRadiusDp));
        controlsContainer.addView(hdrBtnCard, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 0, 0, 10));

        // Chat Send & Composer Side Buttons
        String[] sendShapes = {
                LocaleController.getString(R.string.CustomStudioShapeCircle),
                LocaleController.getString(R.string.CustomStudioShapeSquircle),
                LocaleController.getString(R.string.CustomStudioShapeRounded),
                LocaleController.getString(R.string.CustomStudioShapePill)
        };
        LinearLayout sendCard = createSectionCard(context, StudioEntry.CHAT_BUTTONS);
        addChipSelector(sendCard, StudioEntry.SEND_BTN_SHAPE, sendShapes, CustomUiConfig.getSendButtonShape(), CustomUiConfig::setSendButtonShape);
        addChipSelector(sendCard, StudioEntry.SEND_BTN_STYLE, btnStyles, CustomUiConfig.getSendButtonStyle(), CustomUiConfig::setSendButtonStyle);
        addChipSelector(sendCard, StudioEntry.COMPOSER_SIDE_BTNS, iconBtnStyles, CustomUiConfig.getComposerSideButtonStyle(), CustomUiConfig::setComposerSideButtonStyle);
        controlsContainer.addView(sendCard, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 0, 0, 10));

        // Switches & Inline Bot/Channel Buttons
        String[] swStyles = {
                LocaleController.getString(R.string.CustomStudioRowClassic),
                LocaleController.getString(R.string.CustomStudioSwitchModern),
                LocaleController.getString(R.string.CustomStudioSwitchSlim),
                LocaleController.getString(R.string.CustomStudioBtnGlowing)
        };
        String[] inlineStyles = {
                LocaleController.getString(R.string.CustomStudioHeaderNative),
                LocaleController.getString(R.string.CustomStudioInlineGlass),
                LocaleController.getString(R.string.CustomStudioBtnOutlined),
                LocaleController.getString(R.string.CustomStudioShapePill)
        };
        LinearLayout extraBtnCard = createSectionCard(context, StudioEntry.BUTTON_STYLES);
        addChipSelector(extraBtnCard, StudioEntry.SWITCH_STYLE, swStyles, CustomUiConfig.getSwitchStyle(), idx -> {
            CustomUiConfig.setSwitchStyle(idx);
            rebuildControls(context);
        });
        addChipSelector(extraBtnCard, StudioEntry.INLINE_BTN, inlineStyles, CustomUiConfig.getInlineButtonStyle(), CustomUiConfig::setInlineButtonStyle);
        controlsContainer.addView(extraBtnCard, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 0, 0, 10));

        // Profile Buttons, Alert Dialogs, Popup Menus & Bottom Sheets
        String[] profileBtnStyles = {
                LocaleController.getString(R.string.CustomStudioHeaderNative),
                LocaleController.getString(R.string.CustomStudioInlineGlass),
                LocaleController.getString(R.string.CustomStudioBtnOutlined),
                LocaleController.getString(R.string.CustomStudioShapePill)
        };
        String[] alertBtnStyles = {
                LocaleController.getString(R.string.CustomStudioHeaderNative),
                LocaleController.getString(R.string.CustomStudioAlertFilled),
                LocaleController.getString(R.string.CustomStudioIconSoftTint),
                LocaleController.getString(R.string.CustomStudioBtnOutlined)
        };
        LinearLayout surfacesCard = createSectionCard(context, StudioEntry.SURFACES);
        addChipSelector(surfacesCard, StudioEntry.PROFILE_BTN_STYLE, profileBtnStyles, CustomUiConfig.getProfileBtnStyle(), CustomUiConfig::setProfileBtnStyle);
        surfacesCard.addView(createSliderRow(context, StudioEntry.PROFILE_BTN_RADIUS,
                8, 28, 2, CustomUiConfig.getProfileBtnRadiusDp(), " dp", CustomUiConfig::setProfileBtnRadiusDp));
        addChipSelector(surfacesCard, StudioEntry.ALERT_BTN_STYLE, alertBtnStyles, CustomUiConfig.getAlertBtnStyle(), CustomUiConfig::setAlertBtnStyle);
        surfacesCard.addView(createToggleRow(context, StudioEntry.POPUP_GLASS_RIM, null,
                CustomUiConfig.isPopupGlassRim(), CustomUiConfig::setPopupGlassRim));
        surfacesCard.addView(createToggleRow(context, StudioEntry.SHEET_DRAG_HANDLE, null,
                CustomUiConfig.isSheetDragHandle(), CustomUiConfig::setSheetDragHandle));

        String[] settingsIconStyles = {
                LocaleController.getString(R.string.CustomStudioHeaderNative),
                LocaleController.getString(R.string.CustomStudioShapeSquircle),
                LocaleController.getString(R.string.CustomStudioShapeCircle),
                LocaleController.getString(R.string.CustomStudioIconSoftTint)
        };
        addChipSelector(surfacesCard, StudioEntry.SETTINGS_ICONS, settingsIconStyles, CustomUiConfig.getSettingsIconStyle(), CustomUiConfig::setSettingsIconStyle);
        controlsContainer.addView(surfacesCard, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 0, 0, 10));
    }

    // ---- CATEGORY 3: HEADER & BOTTOM DOCK ----
    private void buildPanelsCategory(Context context) {
        String[] hdrStyles = {
                LocaleController.getString(R.string.CustomStudioHeaderNative),
                LocaleController.getString(R.string.CustomStudioHeaderCanopy),
                LocaleController.getString(R.string.CustomStudioHeaderIsland),
                LocaleController.getString(R.string.CustomStudioHeaderFrosted)
        };
        LinearLayout hdrCard = createSectionCard(context, StudioEntry.HEADER);
        hdrCard.addView(createChipSelector(context, hdrStyles, CustomUiConfig.getHeaderStyle(), CustomUiConfig::setHeaderStyle));
        hdrCard.addView(createToggleRow(context, StudioEntry.HEADER_CENTER_TITLE, null,
                CustomUiConfig.isHeaderTitleCenter(), CustomUiConfig::setHeaderTitleCenter));
        hdrCard.addView(createToggleRow(context, StudioEntry.HEADER_HAIRLINE, null,
                CustomUiConfig.isHeaderHairline(), CustomUiConfig::setHeaderHairline));

        // Custom Client Title Row
        LinearLayout titleRow = new LinearLayout(context);
        titleRow.setOrientation(LinearLayout.VERTICAL);
        titleRow.setMinimumHeight(dp(52));
        titleRow.setPadding(0, dp(10), 0, dp(6));
        titleRow.setBackground(Theme.createSelectorDrawable(Theme.getColor(Theme.key_listSelector), Theme.RIPPLE_MASK_ALL));
        TextView titleLbl = new TextView(context);
        titleRow.setTag(StudioEntry.CLIENT_TITLE);
        titleLbl.setText(StudioEntry.CLIENT_TITLE.title());
        chrome.bind(titleLbl, (v, palette) -> v.setTextColor(palette.surfaceText()));
        titleLbl.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14.5f);
        titleRow.addView(titleLbl);
        TextView titleVal = new TextView(context);
        titleVal.setText(MainScreenBackground.getClientTitle());
        chrome.bind(titleVal, (v, palette) -> v.setTextColor(palette.surfaceAccent()));
        titleVal.setMaxLines(1);
        titleVal.setEllipsize(TextUtils.TruncateAt.END);
        titleVal.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 14f);
        titleVal.setTypeface(AndroidUtilities.bold());
        titleRow.addView(titleVal);
        titleRow.setOnClickListener(v -> showClientTitleDialog(context));
        hdrCard.addView(titleRow, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));

        String[] searchStyles = {
                LocaleController.getString(R.string.CustomStudioHeaderNative),
                LocaleController.getString(R.string.CustomStudioSearchGlass),
                LocaleController.getString(R.string.CustomStudioBtnOutlined),
                LocaleController.getString(R.string.CustomStudioCompSoftCard)
        };
        addChipSelector(hdrCard, StudioEntry.SEARCH_BAR_STYLE, searchStyles, CustomUiConfig.getSearchBarStyle(), CustomUiConfig::setSearchBarStyle);

        String[] pinnedBarStyles = {
                LocaleController.getString(R.string.CustomStudioHeaderNative),
                LocaleController.getString(R.string.CustomStudioInlineGlass),
                LocaleController.getString(R.string.CustomStudioBtnOutlined),
                LocaleController.getString(R.string.CustomStudioShapePill)
        };
        addChipSelector(hdrCard, StudioEntry.PINNED_BAR_STYLE, pinnedBarStyles, CustomUiConfig.getPinnedBarStyle(), CustomUiConfig::setPinnedBarStyle);

        String[] bulletinStyles = {
                LocaleController.getString(R.string.CustomStudioHeaderNative),
                LocaleController.getString(R.string.CustomStudioInlineGlass),
                LocaleController.getString(R.string.CustomStudioBtnOutlined),
                LocaleController.getString(R.string.CustomStudioIconSoftTint)
        };
        addChipSelector(hdrCard, StudioEntry.BULLETIN_STYLE, bulletinStyles, CustomUiConfig.getBulletinStyle(), CustomUiConfig::setBulletinStyle);
        controlsContainer.addView(hdrCard, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 0, 0, 10));

        String[] dockStyles = {
                LocaleController.getString(R.string.CustomStudioDockGlassPill),
                LocaleController.getString(R.string.CustomStudioDockCrystal),
                LocaleController.getString(R.string.CustomStudioDockEdgeToEdge),
                LocaleController.getString(R.string.CustomStudioDockMinimal),
                LocaleController.getString(R.string.CustomStudioDockContour)
        };
        String[] indStyles = {
                LocaleController.getString(R.string.CustomStudioIndSoftPill),
                LocaleController.getString(R.string.CustomStudioIndAccentGlow),
                LocaleController.getString(R.string.CustomStudioIndUnderline),
                LocaleController.getString(R.string.CustomStudioIndGlowDot),
                LocaleController.getString(R.string.CustomStudioIndOutlined),
                LocaleController.getString(R.string.ControlCenterOff)
        };
        String[] labelModes = {
                LocaleController.getString(R.string.CustomStudioLabelsAlways),
                LocaleController.getString(R.string.CustomStudioLabelsActive),
                LocaleController.getString(R.string.CustomStudioLabelsIconsOnly)
        };

        LinearLayout dockCard = createSectionCard(context, StudioEntry.DOCK);
        addChipSelector(dockCard, StudioEntry.DOCK_STYLE, dockStyles, CustomUiConfig.getDockStyle(), CustomUiConfig::setDockStyle);

        addChipSelector(dockCard, StudioEntry.DOCK_INDICATOR, indStyles, CustomUiConfig.getDockIndicatorStyle(), CustomUiConfig::setDockIndicatorStyle);

        addChipSelector(dockCard, StudioEntry.DOCK_LABELS, labelModes, CustomUiConfig.getDockLabelMode(), CustomUiConfig::setDockLabelMode);

        dockCard.addView(createSliderRow(context, StudioEntry.DOCK_RADIUS,
                0, 34, 2, CustomUiConfig.getDockCornerRadiusDp(), " dp", CustomUiConfig::setDockCornerRadiusDp));
        dockCard.addView(createSliderRow(context, StudioEntry.DOCK_OPACITY,
                30, 100, 5, CustomUiConfig.getDockOpacityPct(), "%", CustomUiConfig::setDockOpacityPct));
        dockCard.addView(createSliderRow(context, StudioEntry.DOCK_HEIGHT,
                46, 64, 2, CustomUiConfig.getDockHeightDp(), " dp", CustomUiConfig::setDockHeightDp));
        dockCard.addView(createSliderRow(context, StudioEntry.DOCK_MARGIN,
                0, 20, 2, CustomUiConfig.getDockBottomMarginDp(), " dp", CustomUiConfig::setDockBottomMarginDp));
        dockCard.addView(createSliderRow(context, StudioEntry.DOCK_BORDER,
                0, 5, 1, CustomUiConfig.getDockBorderStrength(), "/5", CustomUiConfig::setDockBorderStrength));
        dockCard.addView(createSliderRow(context, StudioEntry.DOCK_ICON_SCALE,
                80, 125, 5, CustomUiConfig.getDockIconScalePct(), "%", CustomUiConfig::setDockIconScalePct));
        dockCard.addView(createToggleRow(context, StudioEntry.DOCK_TAB_BOUNCE, null,
                CustomUiConfig.isDockTabScaleBounce(), CustomUiConfig::setDockTabScaleBounce));
        dockCard.addView(createToggleRow(context, StudioEntry.MAIN_BG_AUTO_HIDE_BARS, null,
                MainScreenBackground.isAutoHideBarsEnabled(), enabled -> {
                    MainScreenBackground.setAutoHideBarsEnabled(enabled);
                    recordStyleChange();
                }));

        controlsContainer.addView(dockCard, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 0, 0, 10));
    }

    // ---- CATEGORY 4: CHAT LIST ROWS, AVATARS, BADGES & 3D FOLDERS ----
    private void buildRowsCategory(Context context) {
        String[] rowStyles = {
                LocaleController.getString(R.string.CustomStudioRowClassic),
                LocaleController.getString(R.string.CustomStudioRowFloatingGlass),
                LocaleController.getString(R.string.CustomStudioRowOutlined),
                LocaleController.getString(R.string.CustomStudioRowSoftCards),
                LocaleController.getString(R.string.CustomStudioRowAiry)
        };
        String[] divModes = {
                LocaleController.getString(R.string.MainBgDefault),
                LocaleController.getString(R.string.CustomStudioDivInset),
                LocaleController.getString(R.string.CustomStudioDivHidden)
        };
        LinearLayout rowsCard = createSectionCard(context, StudioEntry.ROWS);
        rowsCard.addView(createChipSelector(context, rowStyles, CustomUiConfig.getChatRowStyle(), CustomUiConfig::setChatRowStyle));
        rowsCard.addView(createSliderRow(context, StudioEntry.ROWS_RADIUS,
                6, 26, 2, CustomUiConfig.getChatRowRadiusDp(), " dp", CustomUiConfig::setChatRowRadiusDp));
        rowsCard.addView(createSliderRow(context, StudioEntry.ROW_MARGIN_H,
                0, 16, 1, CustomUiConfig.getChatRowMarginHDp(), " dp", CustomUiConfig::setChatRowMarginHDp));
        rowsCard.addView(createSliderRow(context, StudioEntry.ROW_GAP_V,
                0, 8, 1, CustomUiConfig.getChatRowGapVDp(), " dp", CustomUiConfig::setChatRowGapVDp));
        rowsCard.addView(createSliderRow(context, StudioEntry.ROWS_OPACITY,
                20, 100, 5, CustomUiConfig.getChatRowOpacityPct(), "%", CustomUiConfig::setChatRowOpacityPct));
        addChipSelector(rowsCard, StudioEntry.ROW_DIVIDERS, divModes, CustomUiConfig.getChatRowDividerMode(), CustomUiConfig::setChatRowDividerMode);

        String[] densityLabels = {
                LocaleController.getString(R.string.CustomStudioDensityCompact),
                LocaleController.getString(R.string.CustomStudioDensityStandard),
                LocaleController.getString(R.string.CustomStudioDensitySpacious)
        };
        addChipSelector(rowsCard, StudioEntry.ROW_DENSITY, densityLabels, CustomUiConfig.getChatRowDensity(), CustomUiConfig::setChatRowDensity);

        rowsCard.addView(createToggleRow(context, StudioEntry.ROW_SHADOW, null,
                CustomUiConfig.isChatRowShadow(), CustomUiConfig::setChatRowShadow));
        rowsCard.addView(createToggleRow(context, StudioEntry.PINNED_HIGHLIGHT, null,
                CustomUiConfig.isPinnedRowAccent(), CustomUiConfig::setPinnedRowAccent));
        controlsContainer.addView(rowsCard, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 0, 0, 10));

        // Avatars & Unread Badges
        String[] avatarShapes = {
                LocaleController.getString(R.string.MainBgDefault),
                LocaleController.getString(R.string.CustomStudioShapeCircle),
                LocaleController.getString(R.string.CustomStudioShapeSquircle),
                LocaleController.getString(R.string.CustomStudioShapeRounded),
                LocaleController.getString(R.string.CustomStudioShapeSoftSquare)
        };
        String[] badgeStyles = {
                LocaleController.getString(R.string.CustomStudioBadgePill),
                LocaleController.getString(R.string.CustomStudioShapeSquircle),
                LocaleController.getString(R.string.CustomStudioBtnOutlined),
                LocaleController.getString(R.string.CustomStudioBadgeGlassGlow),
                LocaleController.getString(R.string.CustomStudioIconSoftTint)
        };
        LinearLayout avCard = createSectionCard(context, StudioEntry.AVATARS);
        addChipSelector(avCard, StudioEntry.AVATAR_SHAPE, avatarShapes, CustomUiConfig.getChatAvatarShape(), CustomUiConfig::setChatAvatarShape);
        avCard.addView(createToggleRow(context, StudioEntry.AVATAR_RING, null,
                CustomUiConfig.isChatAvatarRing(), CustomUiConfig::setChatAvatarRing));

        String[] onlineDotStyles = {
                LocaleController.getString(R.string.CustomStudioHeaderNative),
                LocaleController.getString(R.string.CustomStudioOnlineGlow),
                LocaleController.getString(R.string.CustomStudioOnlineAccent)
        };
        addChipSelector(avCard, StudioEntry.ONLINE_DOT_STYLE, onlineDotStyles, CustomUiConfig.getOnlineDotStyle(), CustomUiConfig::setOnlineDotStyle);
        addChipSelector(avCard, StudioEntry.UNREAD_BADGE_STYLE, badgeStyles, CustomUiConfig.getUnreadBadgeStyle(), CustomUiConfig::setUnreadBadgeStyle);
        avCard.addView(createSliderRow(context, StudioEntry.BADGE_RADIUS,
                4, 14, 1, CustomUiConfig.getUnreadBadgeRadiusDp(), " dp", CustomUiConfig::setUnreadBadgeRadiusDp));
        controlsContainer.addView(avCard, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 0, 0, 10));

        // 3D Folder Carousel
        LinearLayout fldCard = createSectionCard(context, StudioEntry.FOLDERS);
        fldCard.addView(createToggleRow(context, StudioEntry.MAIN_BG_FOLDER_CAROUSEL, null,
                MainScreenBackground.isFolderCarouselEnabled(), enabled -> {
                    MainScreenBackground.setFolderCarouselEnabled(enabled);
                    recordStyleChange();
                }));
        fldCard.addView(createSliderRow(context, StudioEntry.FOLDERS_RADIUS,
                8, 24, 2, CustomUiConfig.getFolderCardRadiusDp(), " dp", CustomUiConfig::setFolderCardRadiusDp));
        fldCard.addView(createSliderRow(context, StudioEntry.FOLDER_TILT,
                0, 150, 10, CustomUiConfig.getFolderTiltPct(), "%", CustomUiConfig::setFolderTiltPct));
        fldCard.addView(createSliderRow(context, StudioEntry.FOLDERS_OPACITY,
                30, 100, 5, CustomUiConfig.getFolderOpacityPct(), "%", CustomUiConfig::setFolderOpacityPct));
        controlsContainer.addView(fldCard, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 0, 0, 10));
    }

    // ---- CATEGORY 5: CHAT BUBBLES & COMPOSER ----
    private void buildChatCategory(Context context) {
        LinearLayout bubbleCard = createSectionCard(context, StudioEntry.BUBBLES);
        bubbleCard.addView(createSliderRow(context, StudioEntry.BUBBLE_RADIUS,
                CustomUiConfig.MIN_BUBBLE_RADIUS_DP, CustomUiConfig.MAX_BUBBLE_RADIUS_DP, 1, CustomUiConfig.getBubbleRadiusDp(), " dp", CustomUiConfig::setBubbleRadiusDp));
        bubbleCard.addView(createSliderRow(context, StudioEntry.BUBBLE_IN_ALPHA,
                40, 100, 5, CustomUiConfig.getBubbleIncomingAlphaPct(), "%", CustomUiConfig::setBubbleIncomingAlphaPct));
        bubbleCard.addView(createSliderRow(context, StudioEntry.BUBBLE_OUT_ALPHA,
                40, 100, 5, CustomUiConfig.getBubbleOutgoingAlphaPct(), "%", CustomUiConfig::setBubbleOutgoingAlphaPct));
        bubbleCard.addView(createToggleRow(context, StudioEntry.BUBBLE_RIM, null,
                CustomUiConfig.isBubbleGlassRim(), CustomUiConfig::setBubbleGlassRim));
        bubbleCard.addView(createSliderRow(context, StudioEntry.BUBBLE_RIM_STRENGTH,
                1, 5, 1, CustomUiConfig.getBubbleRimStrength(), "/5", CustomUiConfig::setBubbleRimStrength));
        bubbleCard.addView(createToggleRow(context, StudioEntry.BUBBLE_SHADOW_GLOW, null,
                CustomUiConfig.isBubbleShadowGlow(), CustomUiConfig::setBubbleShadowGlow));

        TextView chatGlassBtn = createPrimaryActionButton(context, StudioEntry.CHAT_STYLE_MENU_ITEM);
        chatGlassBtn.setOnClickListener(v -> {
            if (getParentActivity() != null) {
                showDialog(new ChatStyleBottomSheet(getParentActivity(), previewView::refreshBackground));
            }
        });
        bubbleCard.addView(chatGlassBtn, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 10, 0, 0));
        controlsContainer.addView(bubbleCard, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 0, 0, 10));

        String[] compStyles = {
                LocaleController.getString(R.string.CustomStudioCompStandard),
                LocaleController.getString(R.string.CustomStudioCompCrystal),
                LocaleController.getString(R.string.CustomStudioCompOutlined),
                LocaleController.getString(R.string.CustomStudioCompSoftCard)
        };
        LinearLayout compCard = createSectionCard(context, StudioEntry.COMPOSER);
        compCard.addView(createChipSelector(context, compStyles, CustomUiConfig.getComposerStyle(), CustomUiConfig::setComposerStyle));
        compCard.addView(createSliderRow(context, StudioEntry.COMPOSER_RADIUS,
                10, 28, 2, CustomUiConfig.getComposerRadiusDp(), " dp", CustomUiConfig::setComposerRadiusDp));
        compCard.addView(createSliderRow(context, StudioEntry.COMPOSER_OPACITY,
                35, 100, 5, CustomUiConfig.getComposerOpacityPct(), "%", CustomUiConfig::setComposerOpacityPct));
        controlsContainer.addView(compCard, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 0, 0, 10));

        // Reactions & Service/Date Pills
        String[] reactionStyles = {
                LocaleController.getString(R.string.CustomStudioHeaderNative),
                LocaleController.getString(R.string.CustomStudioInlineGlass),
                LocaleController.getString(R.string.CustomStudioBtnOutlined),
                LocaleController.getString(R.string.CustomStudioShapeSquircle)
        };
        String[] serviceStyles = {
                LocaleController.getString(R.string.CustomStudioHeaderNative),
                LocaleController.getString(R.string.CustomStudioInlineGlass),
                LocaleController.getString(R.string.CustomStudioBtnOutlined),
                LocaleController.getString(R.string.CustomStudioShapePill)
        };
        LinearLayout pillsCard = createSectionCard(context, StudioEntry.PILLS);
        addChipSelector(pillsCard, StudioEntry.REACTION_PILL_STYLE, reactionStyles, CustomUiConfig.getReactionPillStyle(), CustomUiConfig::setReactionPillStyle);
        addChipSelector(pillsCard, StudioEntry.SERVICE_PILL_STYLE, serviceStyles, CustomUiConfig.getServicePillStyle(), CustomUiConfig::setServicePillStyle);

        String[] waveformStyles = {
                LocaleController.getString(R.string.CustomStudioHeaderNative),
                LocaleController.getString(R.string.CustomStudioWaveBold),
                LocaleController.getString(R.string.CustomStudioWaveSlim),
                LocaleController.getString(R.string.CustomStudioWaveAccent)
        };
        addChipSelector(pillsCard, StudioEntry.WAVEFORM_STYLE, waveformStyles, CustomUiConfig.getWaveformStyle(), CustomUiConfig::setWaveformStyle);

        String[] replyBarStyles = {
                LocaleController.getString(R.string.CustomStudioHeaderNative),
                LocaleController.getString(R.string.CustomStudioReplyBold),
                LocaleController.getString(R.string.CustomStudioReplyGlow),
                LocaleController.getString(R.string.CustomStudioReplyGlass)
        };
        addChipSelector(pillsCard, StudioEntry.REPLY_BAR_STYLE, replyBarStyles, CustomUiConfig.getReplyBarStyle(), CustomUiConfig::setReplyBarStyle);
        controlsContainer.addView(pillsCard, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 0, 0, 10));
    }

    // ---- REUSABLE STUDIO UI WIDGETS ----

    private LinearLayout createSectionCard(Context context, StudioEntry entry) {
        LinearLayout card = createSectionCard(context, entry.title());
        card.setTag(entry);
        return card;
    }

    private LinearLayout createSectionCard(Context context, String title) {
        LinearLayout card = new LinearLayout(context);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dp(14), dp(14), dp(14), dp(14));
        GradientDrawable bg = new GradientDrawable();
        bg.setCornerRadius(dp(20));
        card.setBackground(bg);
        chrome.bind(card, (v, palette) -> {
            GradientDrawable shape = (GradientDrawable) v.getBackground();
            shape.setColor(palette.surface());
            boolean dark = ColorUtils.calculateLuminance(palette.surface() | 0xff000000) <= 0.18;
            shape.setStroke(Math.max(1, dp(0.6f)),
                    ColorUtils.setAlphaComponent(dark ? Color.WHITE : Color.BLACK, dark ? 22 : 14));
        });

        TextView header = new TextView(context);
        header.setText(title);
        chrome.bind(header, (v, palette) -> v.setTextColor(palette.surfaceText()));
        header.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
        header.setGravity(LayoutHelper.getAbsoluteGravityStart());
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) header.setAccessibilityHeading(true);
        header.setTypeface(AndroidUtilities.bold());
        card.addView(header, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 0, 0, 8));
        return card;
    }

    private TextView createSubLabel(Context context, StudioEntry entry) {
        TextView tv = new TextView(context);
        tv.setTag(entry);
        tv.setText(entry.title());
        chrome.bind(tv, (v, palette) -> v.setTextColor(palette.surfaceSecondary()));
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f);
        tv.setGravity(LayoutHelper.getAbsoluteGravityStart());
        tv.setPadding(0, dp(8), 0, dp(4));
        return tv;
    }

    private TextView createPrimaryActionButton(Context context, StudioEntry entry) {
        TextView btn = createPrimaryActionButton(context, entry.title());
        btn.setTag(entry);
        return btn;
    }

    private TextView createPrimaryActionButton(Context context, String text) {
        TextView btn = new TextView(context);
        btn.setText(text);
        chrome.bind(btn, (v, palette) -> {
            v.setTextColor(palette.onAccent());
            v.setBackground(Theme.createSimpleSelectorRoundRectDrawable(dp(14),
                    palette.accentFill(), ColorUtils.setAlphaComponent(palette.onAccent(), 36), Color.WHITE));
        });
        btn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14.5f);
        btn.setTypeface(AndroidUtilities.bold());
        btn.setGravity(Gravity.CENTER);
        btn.setMinHeight(dp(48));
        btn.setPadding(dp(10), dp(8), dp(10), dp(8));
        return btn;
    }

    private interface IntConsumer {
        void accept(int value);
    }

    private interface BoolConsumer {
        void accept(boolean value);
    }

    private void addChipSelector(LinearLayout card, StudioEntry entry, String[] labels, int selectedIdx, IntConsumer onSelected) {
        TextView caption = createSubLabel(card.getContext(), entry);
        card.addView(caption);
        card.addView(createChipSelector(card.getContext(), caption, labels, selectedIdx, onSelected));
    }

    private View createChipSelector(Context context, String[] labels, int selectedIdx, IntConsumer onSelected) {
        return createChipSelector(context, null, labels, selectedIdx, onSelected);
    }

    private View createChipSelector(Context context, TextView caption, String[] labels, int selectedIdx, IntConsumer onSelected) {
        TextView[] chips = new TextView[labels.length];
        final int[] cur = {selectedIdx};
        boolean rtl = LocaleController.isRTL;
        HorizontalScrollView scroll = new HorizontalScrollView(context) {
            @Override
            protected void onMeasure(int widthSpec, int heightSpec) {
                // A long translated option must be readable without panning inside the option.
                int width = MeasureSpec.getMode(widthSpec) == MeasureSpec.UNSPECIFIED ? Integer.MAX_VALUE
                        : Math.max(dp(48), MeasureSpec.getSize(widthSpec) - getPaddingLeft() - getPaddingRight());
                for (TextView chip : chips) {
                    if (chip.getMaxWidth() != width) chip.setMaxWidth(width);
                }
                super.onMeasure(widthSpec, heightSpec);
            }
        };
        scroll.setFocusable(false);
        scroll.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        scroll.setHorizontalScrollBarEnabled(true);
        scroll.setScrollbarFadingEnabled(true);
        scroll.setScrollBarSize(dp(2));
        LinearLayout row = new LinearLayout(context);
        row.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setBaselineAligned(false);
        row.setGravity(Gravity.CENTER_VERTICAL);

        Runnable refresh = () -> {
            if (caption != null) {
                caption.setLabelFor(cur[0] >= 0 && cur[0] < chips.length ? chips[cur[0]].getId() : View.NO_ID);
            }
            for (int i = 0; i < chips.length; i++) {
                boolean active = i == cur[0];
                if (chips[i].isSelected() == active) continue;
                chips[i].setSelected(active);
                chrome.update(chips[i]);
            }
        };

        for (int i = 0; i < labels.length; i++) {
            final int idx = i;
            TextView chip = new TextView(context) {
                private final Paint ring = new Paint(Paint.ANTI_ALIAS_FLAG);

                @Override
                protected void onDraw(Canvas canvas) {
                    super.onDraw(canvas);
                    if (!isFocused() || !isEnabled() || !hasWindowFocus() || isInTouchMode()) return;
                    ring.setStyle(Paint.Style.STROKE);
                    ring.setStrokeWidth(dp(2));
                    ring.setColor(getCurrentTextColor());
                    canvas.drawRoundRect(dp(3), dp(3), getWidth() - dp(3), getHeight() - dp(3), dp(10), dp(10), ring);
                }

                @Override
                public void onInitializeAccessibilityNodeInfo(AccessibilityNodeInfo info) {
                    super.onInitializeAccessibilityNodeInfo(info);
                    info.setClassName("android.widget.RadioButton");
                    info.setCheckable(true);
                    info.setChecked(isSelected());
                }
            };
            chip.setText(labels[i]);
            chip.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f);
            chip.setTypeface(AndroidUtilities.bold());
            chip.setPadding(dp(13), dp(8), dp(13), dp(8));
            chip.setMinHeight(dp(48));
            chip.setMinWidth(dp(48));
            chip.setGravity(Gravity.CENTER);
            chip.setId(View.generateViewId());
            chip.setFocusable(true);
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) chip.setDefaultFocusHighlightEnabled(false);
            if (i > 0) {
                TextView previous = chips[i - 1];
                previous.setNextFocusForwardId(chip.getId());
                chip.setAccessibilityTraversalAfter(previous.getId());
            }
            chip.setOnFocusChangeListener((v, focused) -> {
                if (focused && !v.isInTouchMode()) revealSelection(scroll, v, false);
            });
            chip.setOnClickListener(v -> {
                if (!v.isAttachedToWindow() || !v.isShown() || !v.hasWindowFocus() || !v.isEnabled()) return;
                revealSelection(scroll, v, true);
                if (cur[0] == idx) return;
                cur[0] = idx;
                CustomUiDrawHelper.performHaptic(v, false);
                refresh.run();
                boolean keyboard = v.isFocused() && !v.isInTouchMode();
                onSelected.accept(idx);
                if (!v.isAttachedToWindow() && caption != null && caption.getTag() instanceof StudioEntry entry) {
                    restoreRebuiltChoice(entry, keyboard);
                }
                if (previewView != null) {
                    previewView.refreshContent();
                }
            });
            chips[i] = chrome.bind(chip, CustomInterfaceStudioActivity::paintStudioChip);
            LinearLayout.LayoutParams lp = LayoutHelper.createLinear(LayoutHelper.WRAP_CONTENT, LayoutHelper.WRAP_CONTENT, 0, 2, 0, 4);
            if (i > 0) {
                if (rtl) lp.rightMargin = dp(6);
                else lp.leftMargin = dp(6);
            }
            row.addView(chip, rtl ? 0 : row.getChildCount(), lp);
        }
        refresh.run();
        scroll.addView(row);
        scroll.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> {
            if (r <= l || r - l == or - ol) return;
            View focused = row.findFocus();
            if (focused != null) revealSelection(scroll, focused, false);
            else if (cur[0] >= 0 && cur[0] < chips.length) revealSelection(scroll, chips[cur[0]], false);
        });
        return scroll;
    }

    // Switch style rebuilds the current settings card. Follow its new checked item, not the detached view.
    private void restoreRebuiltChoice(StudioEntry entry, boolean keyboard) {
        if (controlsContainer == null || entry.category != activeCategory || searchResults != null) return;
        View label = controlsContainer.findViewWithTag(entry);
        if (label == null || label.getLabelFor() == View.NO_ID) return;
        restoreCheckedControl(controlsContainer.findViewById(label.getLabelFor()), keyboard);
    }

    private void restoreCheckedControl(View choice, boolean keyboard) {
        if (choice == null || !choice.isShown() || !choice.isSelected()) return;
        if (AndroidUtilities.isAccessibilityScreenReaderEnabled()) {
            int session = searchSession;
            AndroidUtilities.doOnPreDraw(choice, () -> {
                if (session == searchSession && searchResults == null && choice.isShown() && choice.hasWindowFocus()
                        && choice.isSelected() && AndroidUtilities.isAccessibilityScreenReaderEnabled()) {
                    choice.performAccessibilityAction(AccessibilityNodeInfo.ACTION_ACCESSIBILITY_FOCUS, null);
                }
            });
        } else if (keyboard && !choice.isInTouchMode() && choice.hasWindowFocus()) {
            choice.requestFocus();
        }
    }

    private View createAccentSwatchRow(Context context, View title) {
        HorizontalScrollView scroll = new HorizontalScrollView(context);
        scroll.setFocusable(false);
        scroll.setFillViewport(true);
        scroll.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        scroll.setHorizontalScrollBarEnabled(true);
        scroll.setScrollbarFadingEnabled(true);
        scroll.setScrollBarSize(dp(2));
        LinearLayout row = new LinearLayout(context);
        row.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(LayoutHelper.getAbsoluteGravityStart() | Gravity.CENTER_VERTICAL);
        row.setPadding(0, dp(4), 0, dp(4));

        View[] options = new View[CustomUiConfig.ACCENT_SWATCHES.length + 1];
        boolean automatic = CustomUiConfig.isSystemAccent();
        int curOverride = CustomUiConfig.getAccentOverride();
        boolean matchedPresetSwatch = false;
        for (int i = 0; i < CustomUiConfig.ACCENT_SWATCHES.length; i++) {
            final int colorVal = CustomUiConfig.ACCENT_SWATCHES[i];
            if (colorVal == curOverride) {
                matchedPresetSwatch = true;
            }
            FrameLayout holder = addAccentButton(scroll, row, options, i, false);
            holder.setTag(colorVal);
            View dot = new View(context);
            dot.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            holder.addView(dot, LayoutHelper.createFrame(32, 32, Gravity.CENTER));
            holder.setContentDescription(LocaleController.getString(colorVal == 0
                    ? R.string.CustomStudioThemeAccent : R.string.CustomStudioAccentHeader)
                    + (colorVal == 0 ? "" : " " + CustomUiConfig.formatAccentHex(colorVal)));
            holder.setSelected(!automatic && colorVal == curOverride);
            if (holder.isSelected()) title.setLabelFor(holder.getId());
            holder.setOnClickListener(v -> {
                if (!v.isAttachedToWindow() || !v.isShown() || !v.hasWindowFocus() || !v.isEnabled() || v.isSelected()) return;
                boolean keyboard = v.isFocused() && !v.isInTouchMode();
                CustomUiDrawHelper.performHaptic(v, false);
                CustomUiConfig.setAccentOverride(colorVal);
                refreshHeader();
                rebuildControls(context);
                View card = controlsContainer == null ? null : controlsContainer.findViewWithTag(StudioEntry.ACCENT);
                if (card != null && searchResults == null) restoreCheckedControl(card.findViewWithTag(colorVal), keyboard);
            });
            ModActionKeys.bind(holder);
            styleSwatch(holder, dot, colorVal, holder.isSelected());
        }

        // Custom HEX Color Swatch Button (#RRGGBB)
        boolean customHexActive = !automatic && curOverride != 0 && !matchedPresetSwatch;
        FrameLayout hexHolder = addAccentButton(scroll, row, options, options.length - 1, true);
        TextView hexBtn = new TextView(context);
        hexBtn.setText("#");
        hexBtn.setGravity(Gravity.CENTER);
        hexBtn.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        hexBtn.setIncludeFontPadding(false);
        hexBtn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f);
        hexBtn.setTypeface(AndroidUtilities.bold());
        hexBtn.setTextColor(customHexActive ? CustomUiDrawHelper.contrastText(curOverride)
                : Theme.getColor(Theme.key_windowBackgroundWhiteBlackText));
        hexHolder.setContentDescription(LocaleController.getString(R.string.CustomStudioHexAccentTitle)
                + (customHexActive ? " " + CustomUiConfig.formatAccentHex(curOverride) : ""));
        hexHolder.setSelected(customHexActive);
        if (customHexActive) title.setLabelFor(hexHolder.getId());
        GradientDrawable hexFill = new GradientDrawable();
        hexFill.setShape(GradientDrawable.OVAL);
        hexFill.setColor(customHexActive ? curOverride : Theme.getColor(Theme.key_windowBackgroundGray));
        hexBtn.setBackground(hexFill);
        hexHolder.addView(hexBtn, LayoutHelper.createFrame(32, 32, Gravity.CENTER));
        GradientDrawable hexRing = new GradientDrawable();
        hexRing.setShape(GradientDrawable.OVAL);
        hexRing.setColor(Color.TRANSPARENT);
        hexRing.setStroke(dp(customHexActive ? 2.5f : 1f),
                customHexActive ? CustomUiDrawHelper.ensureContrast(curOverride, surfaceColor(), 3)
                        : ColorUtils.setAlphaComponent(Theme.getColor(Theme.key_divider), 120));
        hexHolder.setBackground(new InsetDrawable(hexRing, dp(3)));
        hexHolder.setOnClickListener(v -> {
            if (!v.isAttachedToWindow() || !v.isShown() || !v.hasWindowFocus() || !v.isEnabled()) return;
            CustomUiDrawHelper.performHaptic(v, false);
            showCustomHexColorDialog(context);
        });
        ModActionKeys.bind(hexHolder);
        scroll.addView(row);
        scroll.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> {
            if (r <= l || r - l == or - ol) return;
            View focused = row.findFocus();
            for (View option : options) {
                if (focused == null ? option.isSelected() : option == focused) {
                    revealSelection(scroll, option, false);
                    break;
                }
            }
        });

        TextView status = new TextView(context);
        status.setText(curOverride == 0 ? LocaleController.getString(R.string.CustomStudioThemeAccent)
                : CustomUiConfig.formatAccentHex(curOverride));
        chrome.bind(status, (v, palette) -> v.setTextColor(palette.surfaceSecondary()));
        status.setGravity(LayoutHelper.getAbsoluteGravityStart());
        status.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        // The active swatch already announces this value.
        status.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        LinearLayout palette = new LinearLayout(context);
        palette.setOrientation(LinearLayout.VERTICAL);
        palette.addView(scroll, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));
        palette.addView(status, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 4, 0, 0));
        return palette;
    }

    private static FrameLayout addAccentButton(HorizontalScrollView scroll, LinearLayout row, View[] options, int index, boolean editor) {
        FrameLayout item = new FrameLayout(row.getContext()) {
            private final Paint ring = new Paint(Paint.ANTI_ALIAS_FLAG);

            @Override
            protected void dispatchDraw(Canvas canvas) {
                super.dispatchDraw(canvas);
                if (!isFocused() || !isEnabled() || !hasWindowFocus() || isInTouchMode()) return;
                ring.setStyle(Paint.Style.STROKE);
                ring.setStrokeWidth(dp(2));
                ring.setColor(Theme.getColor(Theme.key_windowBackgroundWhiteBlackText));
                canvas.drawRoundRect(dp(1), dp(1), getWidth() - dp(1), getHeight() - dp(1), dp(12), dp(12), ring);
            }

            @Override
            public void onInitializeAccessibilityNodeInfo(AccessibilityNodeInfo info) {
                super.onInitializeAccessibilityNodeInfo(info);
                info.setClassName(editor ? "android.widget.Button" : "android.widget.RadioButton");
                if (!editor) {
                    info.setCheckable(true);
                    info.setChecked(isSelected());
                }
            }
        };
        item.setFocusable(true);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) item.setDefaultFocusHighlightEnabled(false);
        item.setId(View.generateViewId());
        options[index] = item;
        if (index > 0) {
            View previous = options[index - 1];
            previous.setNextFocusForwardId(item.getId());
            item.setAccessibilityTraversalAfter(previous.getId());
        }
        item.setOnFocusChangeListener((v, focused) -> {
            if (focused && !v.isInTouchMode()) revealSelection(scroll, v, false);
        });
        row.addView(item, LocaleController.isRTL ? 0 : row.getChildCount(),
                LayoutHelper.createLinear(48, 48, 1, 0, 1, 0));
        return item;
    }

    private void showCustomHexColorDialog(Context context) {
        int surface = Theme.getColor(Theme.key_dialogBackground);
        View colorPreview = new View(context);
        colorPreview.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        int initColor = CustomUiConfig.getAccentOverride() != 0
                ? CustomUiConfig.getAccentOverride()
                : Theme.getColor(Theme.key_featuredStickers_addButton);
        GradientDrawable previewBg = new GradientDrawable();
        previewBg.setCornerRadius(dp(19));
        previewBg.setColor(initColor);
        previewBg.setStroke(dp(1.5f), CustomUiDrawHelper.ensureContrast(Theme.getColor(Theme.key_divider), surface, 3));
        colorPreview.setBackground(previewBg);

        EditText input = new EditText(context);
        input.setHint("#3B82F6");
        input.setText(CustomUiConfig.formatAccentHex(initColor));
        input.setTextColor(CustomUiDrawHelper.readableText(Theme.getColor(Theme.key_dialogTextBlack), surface));
        input.setHintTextColor(CustomUiDrawHelper.readableText(Theme.getColor(Theme.key_dialogTextHint), surface));
        input.setTypeface(android.graphics.Typeface.MONOSPACE);
        input.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
        input.setMinHeight(dp(48));
        input.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        input.setTextDirection(View.TEXT_DIRECTION_LTR);
        input.setGravity(Gravity.LEFT | Gravity.CENTER_VERTICAL);
        input.setSingleLine(true);
        input.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
                int parsed = CustomUiConfig.parseHexColor(s != null ? s.toString() : null);
                if (parsed != 0) {
                    previewBg.setColor(parsed);
                }
            }
            @Override
            public void afterTextChanged(Editable s) {}
        });

        FrameLayout box = new FrameLayout(context) {
            @Override
            protected void onMeasure(int widthSpec, int heightSpec) {
                // Both six and eight digits are accepted. Keep the whole value visible at large font sizes.
                int codeWidth = (int) Math.ceil(input.getPaint().measureText("#FFFFFFFF"))
                        + input.getPaddingLeft() + input.getPaddingRight() + dp(2);
                int width = MeasureSpec.getSize(widthSpec);
                int inset = Math.min(dp(12), Math.max(0, (width - codeWidth) / 2));
                boolean compact = width < codeWidth + dp(74);
                FrameLayout.LayoutParams preview = (FrameLayout.LayoutParams) colorPreview.getLayoutParams();
                preview.width = compact ? LayoutHelper.MATCH_PARENT : dp(38);
                preview.height = compact ? dp(10) : dp(38);
                preview.leftMargin = preview.rightMargin = Math.max(dp(4), inset);
                preview.gravity = compact ? Gravity.TOP : LayoutHelper.getAbsoluteGravityStart() | Gravity.CENTER_VERTICAL;
                FrameLayout.LayoutParams field = (FrameLayout.LayoutParams) input.getLayoutParams();
                field.leftMargin = inset + (!compact && !LocaleController.isRTL ? dp(50) : 0);
                field.rightMargin = inset + (!compact && LocaleController.isRTL ? dp(50) : 0);
                field.topMargin = compact ? dp(14) : 0;
                super.onMeasure(widthSpec, heightSpec);
            }
        };
        box.setPadding(0, dp(4), 0, dp(4));
        box.addView(colorPreview, LayoutHelper.createFrame(38, 38));
        box.addView(input, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));

        input.selectAll();
        AlertDialog dialog = new AlertDialog.Builder(context, Theme.getWindowsProvider(getResourceProvider()))
                .setTitle(LocaleController.getString(R.string.CustomStudioHexAccentTitle))
                .setView(box)
                .setNegativeButton(LocaleController.getString(R.string.Cancel), (d, w) -> d.dismiss())
                .setPositiveButton(LocaleController.getString(R.string.OK), (d, w) -> {
                    if (!isStudioDialogActive(d)) return;
                    int parsed = CustomUiConfig.parseHexColor(input.getText() != null ? input.getText().toString() : null);
                    if (parsed != 0) {
                        d.dismiss();
                        CustomUiConfig.setAccentOverride(parsed);
                        refreshHeader();
                        rebuildControls(context);
                    } else {
                        input.setError(LocaleController.getString(R.string.CustomStudioHexInvalid));
                    }
                })
                .create();
        dialog.setDismissDialogByButtons(false);
        showStudioDialog(dialog);
    }

    private View createVisualPresetGallery(Context context, String[] names, int activePreset, IntConsumer onSelected) {
        View[] art = new View[names.length];
        for (int i = 0; i < art.length; i++) {
            int id = StyleCatalog.idAt(i);
            art[i] = id == CustomUiConfig.PRESET_AURA ? new AuraPreviewView(context) : new PresetMiniCardView(context, id);
        }
        return choices(context, names, art, activePreset, onSelected);
    }

    private View choices(Context context, String[] names, View[] artwork, int selected, IntConsumer onSelected) {
        LinearLayout row = new LinearLayout(context);
        row.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        row.setGravity(LayoutHelper.getAbsoluteGravityStart());
        row.setPadding(0, 0, 0, dp(4));
        int preferred = Math.max(dp(110), Math.round(TypedValue.applyDimension(
                TypedValue.COMPLEX_UNIT_SP, 12.5f, context.getResources().getDisplayMetrics()) * 7f));
        HorizontalScrollView scroll = new HorizontalScrollView(context) {
            @Override
            protected void onMeasure(int widthSpec, int heightSpec) {
                int width = MeasureSpec.getMode(widthSpec) == MeasureSpec.UNSPECIFIED ? preferred
                        : Math.min(preferred, MeasureSpec.getSize(widthSpec));
                for (int i = 0; i < row.getChildCount(); i++) {
                    View tile = row.getChildAt(i);
                    if (tile.getLayoutParams().width != width) {
                        tile.getLayoutParams().width = width;
                        // Older HorizontalScrollViews can reuse the same unspecified child spec on a resize.
                        row.forceLayout();
                    }
                }
                super.onMeasure(widthSpec, heightSpec);
            }
        };
        scroll.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        scroll.setFocusable(false);
        // Keep platform focus scrolling from overriding the newly measured tile's position.
        scroll.setSmoothScrollingEnabled(false);
        scroll.setFillViewport(true);
        scroll.setHorizontalScrollBarEnabled(true);
        scroll.setScrollbarFadingEnabled(true);
        scroll.setScrollBarSize(dp(2));
        scroll.addView(row);
        View[] options = new View[names.length];

        int surface = surfaceColor();
        int fill = CustomUiDrawHelper.actionColor(accentColor(), surface);
        int ink = CustomUiDrawHelper.readableText(accentColor(), surface);
        int normal = CustomUiDrawHelper.readableText(Theme.getColor(Theme.key_windowBackgroundWhiteBlackText), surface);
        for (int i = 0; i < names.length; i++) {
            final int index = i;
            boolean current = i == selected;
            LinearLayout option = new LinearLayout(context) {
                @Override
                public void setPressed(boolean pressed) {
                    super.setPressed(pressed);
                    CustomUiDrawHelper.applyPressBounce(this, pressed);
                }

                @Override
                public void onInitializeAccessibilityNodeInfo(AccessibilityNodeInfo info) {
                    super.onInitializeAccessibilityNodeInfo(info);
                    info.setClassName("android.widget.RadioButton");
                    info.setCheckable(true);
                    info.setChecked(isSelected());
                }
            };
            option.setOrientation(LinearLayout.VERTICAL);
            option.setContentDescription(names[i]);
            option.setSelected(current);
            option.setPadding(dp(3), dp(3), dp(3), dp(3));
            option.setTag(index);
            option.setId(View.generateViewId());
            stylePresetFocus(option, normal);
            options[i] = option;
            if (i > 0) {
                options[i - 1].setNextFocusForwardId(option.getId());
                option.setAccessibilityTraversalAfter(options[i - 1].getId());
            }
            option.setOnFocusChangeListener((v, focused) -> {
                if (focused && !v.isInTouchMode()) revealSelection(scroll, v, false);
            });
            option.setOnClickListener(v -> {
                boolean keyboard = v.isFocused() && !v.isInTouchMode();
                CustomUiDrawHelper.performHaptic(v, false);
                onSelected.accept(index);
                View card = controlsContainer == null ? null : controlsContainer.findViewWithTag(StudioEntry.PRESETS);
                if (card != null && searchResults == null) restoreCheckedControl(card.findViewWithTag(index), keyboard);
            });
            ModActionKeys.bind(option);

            FrameLayout frame = new FrameLayout(context) {
                private final Path clip = new Path();
                @Override
                protected void onSizeChanged(int w, int h, int oldw, int oldh) {
                    super.onSizeChanged(w, h, oldw, oldh);
                    clip.rewind();
                    clip.addRoundRect(dp(4), dp(4), w - dp(4), h - dp(4), dp(12), dp(12), Path.Direction.CW);
                }
                @Override
                protected void dispatchDraw(Canvas canvas) {
                    canvas.save();
                    canvas.clipPath(clip);
                    super.dispatchDraw(canvas);
                    canvas.restore();
                }
            };
            frame.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
            frame.setPadding(dp(4), dp(4), dp(4), dp(4));
            frame.addView(artwork[i], LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.MATCH_PARENT));
            option.addView(frame, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, 90));

            TextView caption = new TextView(context);
            caption.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            caption.setText(names[i]);
            caption.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
            caption.setTextColor(current ? ink : normal);
            caption.setTypeface(AndroidUtilities.bold());
            caption.setGravity(Gravity.CENTER_HORIZONTAL);
            option.addView(caption, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 3, 0, 2));
            int gap = i == 0 ? 0 : dp(4);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(preferred, LayoutHelper.WRAP_CONTENT);
            if (LocaleController.isRTL) lp.rightMargin = gap;
            else lp.leftMargin = gap;
            row.addView(option, LocaleController.isRTL ? 0 : row.getChildCount(), lp);
            if (current) {
                ImageView check = new ImageView(context);
                GradientDrawable border = new GradientDrawable();
                border.setColor(Color.TRANSPARENT);
                border.setCornerRadius(dp(16));
                border.setStroke(dp(2), CustomUiDrawHelper.ensureContrast(fill, surface, 3));
                frame.setBackground(border);
                check.setImageResource(R.drawable.msg_check_s);
                check.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
                check.setColorFilter(CustomUiDrawHelper.contrastText(fill), PorterDuff.Mode.SRC_IN);
                check.setBackground(Theme.createRoundRectDrawable(dp(10), fill));
                frame.addView(check, LayoutHelper.createFrame(19, 19, LayoutHelper.getAbsoluteGravityEnd() | Gravity.TOP, 4, 4, 4, 0));
                clearPresetSelection = () -> {
                    option.setSelected(false);
                    caption.setTextColor(normal);
                    frame.setBackground(null);
                    check.setVisibility(View.GONE);
                };
            }
        }
        scroll.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> {
            if (r <= l || r - l == or - ol || options.length == 0) return;
            View target = row.findFocus();
            if (target == null) {
                target = selected >= 0 && selected < options.length && options[selected].isSelected()
                        ? options[selected] : options[0];
            }
            revealSelection(scroll, target, false);
        });
        return scroll;
    }

    private static class PresetMiniCardView extends View {
        private final int presetId;
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint stroke = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF rect = new RectF();
        private final int accent;
        private final int startColor;
        private final int endColor;
        private final int rowColor;
        private final int ink;
        private final boolean outline;
        private final boolean minimal;
        private final boolean soft;
        private final boolean edge;
        private LinearGradient background;

        PresetMiniCardView(Context context, int presetId) {
            super(context);
            this.presetId = presetId;
            accent = accentColor();
            minimal = presetId == CustomUiConfig.PRESET_HYPER_MINIMAL;
            soft = presetId == CustomUiConfig.PRESET_SOFT_CAPSULE;
            edge = presetId == CustomUiConfig.PRESET_AMOLED_STEALTH;
            outline = edge || presetId == CustomUiConfig.PRESET_CONTOUR_GLASS;
            stroke.setStyle(Paint.Style.STROKE);
            stroke.setStrokeWidth(dpf2(0.8f));
            switch (presetId) {
                case CustomUiConfig.PRESET_NEO_CARDS:
                    startColor = 0xFF203550;
                    endColor = 0xFF142138;
                    rowColor = 0xFF354D68;
                    ink = Color.WHITE;
                    break;
                case CustomUiConfig.PRESET_HYPER_MINIMAL:
                    startColor = 0xFFF2F5FB;
                    endColor = 0xFFE0E7F1;
                    rowColor = Color.TRANSPARENT;
                    ink = 0xFF233651;
                    break;
                case CustomUiConfig.PRESET_SOFT_CAPSULE:
                    startColor = 0xFF824FC6;
                    endColor = 0xFF422F7A;
                    rowColor = 0x47FFFFFF;
                    ink = Color.WHITE;
                    break;
                case CustomUiConfig.PRESET_APPLE_FROST:
                    startColor = 0xFFBDE0E9;
                    endColor = 0xFF8F9DCD;
                    rowColor = 0x99FFFFFF;
                    ink = 0xFF26365C;
                    break;
                case CustomUiConfig.PRESET_AMOLED_STEALTH:
                case CustomUiConfig.PRESET_CONTOUR_GLASS:
                    startColor = edge ? Color.BLACK : 0xFF113E48;
                    endColor = edge ? 0xFF070913 : 0xFF0F1C32;
                    rowColor = 0x22090914;
                    ink = Color.WHITE;
                    break;
                case CustomUiConfig.PRESET_DAYLIGHT_SILK:
                    startColor = 0xFFFFDBC3;
                    endColor = 0xFFD8CCFF;
                    rowColor = 0xE0FFFFFF;
                    ink = 0xFF493959;
                    break;
                default:
                    startColor = ColorUtils.blendARGB(0xFF6C98EF, accent, 0.3f);
                    endColor = 0xFF7861D9;
                    rowColor = 0x55FFFFFF;
                    ink = Color.WHITE;
            }
        }

        @Override
        protected void onSizeChanged(int w, int h, int oldw, int oldh) {
            background = new LinearGradient(0, 0, w, h, startColor, endColor, Shader.TileMode.CLAMP);
        }

        @Override
        protected void onDraw(@NonNull Canvas canvas) {
            int w = getWidth(), h = getHeight();
            if (w == 0 || h == 0) return;
            p.setColor(Color.WHITE);
            p.setShader(background);
            canvas.drawRect(0, 0, w, h, p);
            p.setShader(null);
            if (presetId == CustomUiConfig.PRESET_LIQUID_GLASS || soft) {
                p.setColor(0x24FFFFFF);
                canvas.drawCircle(w * 0.82f, h * 0.32f, w * 0.47f, p);
            }
            p.setColor(ColorUtils.setAlphaComponent(ink, 192));
            canvas.drawRoundRect(dp(9), dp(9), dp(40), dp(12), dp(2), dp(2), p);
            int tint = CustomUiDrawHelper.ensureContrast(accent, endColor, 2);
            float corner = soft ? dp(9) : dp(outline ? 4 : 6);
            float avatarCorner = outline || presetId == CustomUiConfig.PRESET_NEO_CARDS ? dp(3) : dp(5.5f);
            for (int i = 0; i < 2; i++) {
                float y = dpf2(18 + i * 21);
                rect.set(dp(7), y, w - dp(7), y + dp(18));
                p.setColor(rowColor);
                canvas.drawRoundRect(rect, corner, corner, p);
                if (outline) {
                    stroke.setColor(ColorUtils.setAlphaComponent(tint, edge ? 110 : 200));
                    canvas.drawRoundRect(rect, corner, corner, stroke);
                }
                p.setColor(i == 0 ? tint : ColorUtils.blendARGB(tint, ink, 0.42f));
                canvas.drawRoundRect(rect.left + dp(4), y + dp(3.5f), rect.left + dp(15), y + dp(14.5f),
                        avatarCorner, avatarCorner, p);
                p.setColor(ColorUtils.setAlphaComponent(ink, 215));
                canvas.drawRoundRect(rect.left + dp(20), y + dp(5), rect.right - dp(i == 0 ? 23 : 32),
                        y + dp(8), dp(1.5f), dp(1.5f), p);
                p.setColor(ColorUtils.setAlphaComponent(ink, 122));
                canvas.drawRoundRect(rect.left + dp(20), y + dp(11), rect.right - dp(18),
                        y + dp(13), dp(1), dp(1), p);
            }
            float side = dp(edge ? 6 : minimal ? 23 : 16);
            rect.set(side, h - dp(16), w - side, h - dp(6));
            p.setColor(minimal ? Color.WHITE : 0x52FFFFFF);
            canvas.drawRoundRect(rect, dp(edge ? 3 : 6), dp(edge ? 3 : 6), p);
            for (int i = 0; i < 4; i++) {
                p.setColor(i == 0 ? tint : ColorUtils.setAlphaComponent(ink, 160));
                canvas.drawCircle(rect.left + rect.width() * (i + 0.5f) / 4f, rect.centerY(), dpf2(1.8f), p);
            }
        }
    }

    private void styleSwatch(FrameLayout holder, View dot, int colorVal, boolean selected) {
        int displayColor = colorVal == 0 ? Theme.getColor(Theme.key_featuredStickers_addButton) : colorVal;
        GradientDrawable ring = new GradientDrawable();
        ring.setShape(GradientDrawable.OVAL);
        ring.setColor(Color.TRANSPARENT);
        if (selected) {
            ring.setStroke(dp(2.5f), CustomUiDrawHelper.ensureContrast(displayColor, surfaceColor(), 3));
            ImageView tick = new ImageView(holder.getContext());
            tick.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            tick.setImageResource(R.drawable.msg_check_s);
            tick.setColorFilter(CustomUiDrawHelper.contrastText(displayColor), PorterDuff.Mode.SRC_IN);
            holder.addView(tick, LayoutHelper.createFrame(20, 20, Gravity.CENTER));
        } else {
            ring.setStroke(dp(1), ColorUtils.setAlphaComponent(Theme.getColor(Theme.key_divider), 90));
        }
        holder.setBackground(new InsetDrawable(ring, dp(3)));

        GradientDrawable fill = new GradientDrawable();
        fill.setShape(GradientDrawable.OVAL);
        fill.setColor(displayColor);
        if (colorVal == 0) {
            fill.setStroke(dp(2), Color.WHITE);
        }
        dot.setBackground(fill);
    }

    private static String sliderValueText(StudioEntry entry, int value, String unit) {
        if (entry == StudioEntry.BORDER_WIDTH) {
            return LocaleController.formatString(R.string.CustomStudioBorderWidthValue, value / 10.0);
        }
        return value + unit;
    }

    private View createSliderRow(Context context, StudioEntry entry, int min, int max, int step, int current, String unit, IntConsumer onChanged) {
        String label = entry.title();
        LinearLayout wrap = new LinearLayout(context);
        wrap.setOrientation(LinearLayout.VERTICAL);
        wrap.setPadding(0, dp(8), 0, dp(2));

        TextView lbl = new TextView(context);
        lbl.setText(label);
        chrome.bind(lbl, (v, palette) -> v.setTextColor(palette.surfaceText()));
        lbl.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f);
        lbl.setGravity(LayoutHelper.getAbsoluteGravityStart() | Gravity.CENTER_VERTICAL);

        TextView valText = new TextView(context);
        valText.setText(sliderValueText(entry, current, unit));
        chrome.bind(valText, (v, palette) -> v.setTextColor(palette.surfaceAccent()));
        valText.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f);
        valText.setTypeface(AndroidUtilities.bold());
        valText.setMaxLines(1);

        // Reserve both ends of the range so the track never moves underneath a finger.
        int valueWidth = (int) Math.ceil(Math.max(Layout.getDesiredWidth(sliderValueText(entry, min, unit), valText.getPaint()),
                Layout.getDesiredWidth(sliderValueText(entry, max, unit), valText.getPaint()))) + dp(10);
        int inlineWidth = (int) Math.ceil(Layout.getDesiredWidth(label, lbl.getPaint())) + valueWidth;
        LinearLayout hdr = new LinearLayout(context) {
            @Override
            protected void onMeasure(int widthSpec, int heightSpec) {
                boolean stack = MeasureSpec.getMode(widthSpec) != MeasureSpec.UNSPECIFIED
                        && MeasureSpec.getSize(widthSpec) < inlineWidth;
                setOrientation(stack ? VERTICAL : HORIZONTAL);
                LayoutParams params = (LayoutParams) lbl.getLayoutParams();
                params.width = stack ? LayoutHelper.MATCH_PARENT : 0;
                params.weight = stack ? 0f : 1f;
                valText.getLayoutParams().width = stack ? LayoutHelper.MATCH_PARENT : valueWidth;
                valText.setGravity((stack ? LayoutHelper.getAbsoluteGravityStart() : LayoutHelper.getAbsoluteGravityEnd())
                        | Gravity.CENTER_VERTICAL);
                super.onMeasure(widthSpec, heightSpec);
            }

            @Override
            protected void onLayout(boolean changed, int left, int top, int right, int bottom) {
                super.onLayout(changed, left, top, right, bottom);
                // Telegram may mirror independently of Android's system layout direction.
                if (getOrientation() == HORIZONTAL && LocaleController.isRTL != (getLayoutDirection() == LAYOUT_DIRECTION_RTL)) {
                    lbl.offsetLeftAndRight(getWidth() - lbl.getLeft() - lbl.getRight());
                    valText.offsetLeftAndRight(getWidth() - valText.getLeft() - valText.getRight());
                }
            }
        };
        hdr.setBaselineAligned(false);
        hdr.setGravity(Gravity.CENTER_VERTICAL);
        hdr.addView(lbl, new LinearLayout.LayoutParams(0, LayoutHelper.WRAP_CONTENT, 1f));
        hdr.addView(valText, new LinearLayout.LayoutParams(valueWidth, LayoutHelper.WRAP_CONTENT));
        hdr.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
        wrap.addView(hdr, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 0, 0, 4));

        GlassBlurHelper.GlassSteppedSlider slider = new GlassBlurHelper.GlassSteppedSlider(context, min, max, step, current, val -> {
            valText.setText(sliderValueText(entry, val, unit));
            onChanged.accept(val);
        }) {
            @Override
            protected void onTouchInterrupted() {
                if (activePreviewSlider != this) return;
                // MOVE is only a preview for these two controls. Never commit it on cancellation.
                boolean changed = pendingBlur >= 0 || pendingTransparency >= 0;
                pendingBlur = pendingTransparency = -1;
                int saved = entry == StudioEntry.MAIN_BG_BLUR
                        ? MainScreenBackground.getBlurStep() : MainScreenBackground.getTransparencyStep();
                setStep(saved, false);
                valText.setText(sliderValueText(entry, saved * step, unit));
                if (changed && previewView != null) previewView.refreshBackground();
            }

            @Override
            public void onInitializeAccessibilityNodeInfo(AccessibilityNodeInfo info) {
                super.onInitializeAccessibilityNodeInfo(info);
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    info.setStateDescription(valText.getText());
                } else {
                    info.setContentDescription(label + ", " + valText.getText());
                }
            }
        };
        slider.setTag(entry);
        slider.setContentDescription(label);
        chrome.bind(slider, (v, palette) -> v.setSurfaceColors(palette.surfaceAccent(), palette.surface(), palette.surfaceSecondary(), ColorUtils.calculateLuminance(palette.surface()) > .5));
        slider.setOnTouchStateListener(dragging -> {
            if (dragging) {
                if (activePreviewSlider != null && activePreviewSlider != slider) {
                    activePreviewSlider.cancelPendingInputEvents();
                }
                if (entry == StudioEntry.MAIN_BG_BLUR || entry == StudioEntry.MAIN_BG_TRANSPARENCY) {
                    activePreviewSlider = slider;
                }
                sliderInteracting = true;
            } else if (activePreviewSlider == null || activePreviewSlider == slider) {
                activePreviewSlider = null;
                finishSliderGesture();
            }
        });
        wrap.addView(slider, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, 48));
        return wrap;
    }

    // Keep intermediate steps in the preview. Only the final value needs a global redraw and a write.
    private void previewWallpaperStep(boolean blur, int step) {
        if (blur) pendingBlur = step == MainScreenBackground.getBlurStep() ? -1 : step;
        else pendingTransparency = step == MainScreenBackground.getTransparencyStep() ? -1 : step;
        if (sliderInteracting) {
            previewView.refreshBackground();
        } else {
            // Keyboard and accessibility changes arrive without a touch gesture.
            commitWallpaperSteps();
        }
    }

    private void commitWallpaperSteps() {
        int blur = pendingBlur;
        int transparency = pendingTransparency;
        pendingBlur = pendingTransparency = -1;
        if (blur >= 0) MainScreenBackground.setBlurStep(blur);
        if (transparency >= 0) MainScreenBackground.setTransparencyStep(transparency);
    }

    private void finishSliderGesture() {
        sliderInteracting = false;
        commitWallpaperSteps();
        if (pendingSliderChange) {
            pendingSliderChange = false;
            recordStyleChange();
        }
    }

    private View createToggleRow(Context context, StudioEntry entry, String subtitle, boolean initial, BoolConsumer onChanged) {
        String title = entry.title();
        boolean rtl = LocaleController.isRTL;
        LinearLayout row = new LinearLayout(context) {
            private final Paint ring = new Paint(Paint.ANTI_ALIAS_FLAG);

            @Override
            protected void dispatchDraw(Canvas canvas) {
                super.dispatchDraw(canvas);
                if (!isFocused() || !isEnabled() || !hasWindowFocus() || isInTouchMode()) return;
                ring.setStyle(Paint.Style.STROKE);
                ring.setStrokeWidth(dp(2));
                ring.setColor(Theme.getColor(Theme.key_windowBackgroundWhiteBlackText));
                canvas.drawRoundRect(dp(1), dp(2), getWidth() - dp(1), getHeight() - dp(2), dp(10), dp(10), ring);
            }
        };
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) row.setDefaultFocusHighlightEnabled(false);
        row.setTag(entry);
        row.setOrientation(LinearLayout.VERTICAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(5), dp(10), dp(5), dp(10));
        row.setMinimumHeight(dp(52));
        row.setBackground(Theme.createSelectorDrawable(Theme.getColor(Theme.key_listSelector), Theme.RIPPLE_MASK_ALL));

        row.setContentDescription(TextUtils.isEmpty(subtitle) ? title : title + ", " + subtitle);
        TextView tv = new TextView(context);
        tv.setText(title);
        chrome.bind(tv, (v, palette) -> v.setTextColor(palette.surfaceText()));
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14.5f);
        tv.setGravity(LayoutHelper.getAbsoluteGravityStart());

        Switch sw = new Switch(context);
        sw.setColors(Theme.key_switchTrack, Theme.key_switchTrackChecked,
                Theme.key_windowBackgroundWhite, Theme.key_windowBackgroundWhite);
        sw.setChecked(initial, false);
        sw.setClickable(false);
        sw.setFocusable(false);
        sw.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);

        // At very narrow widths keep a readable title, then place the switch below it.
        float minTitle = Math.min(Layout.getDesiredWidth(title, tv.getPaint()), tv.getTextSize() * 5);
        FrameLayout titleLine = new FrameLayout(context) {
            @Override
            protected void onMeasure(int widthSpec, int heightSpec) {
                LayoutParams control = (LayoutParams) sw.getLayoutParams();
                LayoutParams text = (LayoutParams) tv.getLayoutParams();
                int reserved = control.width + dp(12);
                boolean stack = MeasureSpec.getMode(widthSpec) != MeasureSpec.UNSPECIFIED
                        && MeasureSpec.getSize(widthSpec) < reserved + minTitle;
                text.leftMargin = rtl && !stack ? reserved : 0;
                text.rightMargin = !rtl && !stack ? reserved : 0;
                text.bottomMargin = stack ? control.height + dp(4) : 0;
                control.gravity = LayoutHelper.getAbsoluteGravityEnd() | (stack ? Gravity.BOTTOM : Gravity.CENTER_VERTICAL);
                super.onMeasure(widthSpec, heightSpec);
            }
        };
        titleLine.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
        titleLine.addView(tv, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));
        titleLine.addView(sw, LayoutHelper.createFrame(37, 20));
        row.addView(titleLine, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));

        if (!TextUtils.isEmpty(subtitle)) {
            TextView sub = new TextView(context);
            sub.setText(subtitle);
            chrome.bind(sub, (v, palette) -> v.setTextColor(palette.surfaceSecondary()));
            sub.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
            sub.setGravity(LayoutHelper.getAbsoluteGravityStart());
            sub.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            row.addView(sub, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 2, 0, 0));
        }

        row.setFocusable(true);
        row.setAccessibilityDelegate(new View.AccessibilityDelegate() {
            @Override
            public void onInitializeAccessibilityNodeInfo(View host, AccessibilityNodeInfo info) {
                super.onInitializeAccessibilityNodeInfo(host, info);
                info.setClassName("android.widget.Switch");
                info.setCheckable(true);
                info.setChecked(sw.isChecked());
            }
        });
        row.setOnClickListener(v -> {
            sw.setChecked(!sw.isChecked(), SharedConfig.animationsEnabled());
            CustomUiDrawHelper.performHaptic(v, false);
            onChanged.accept(sw.isChecked());
            if (previewView != null) {
                previewView.refreshContent();
            }
        });
        return row;
    }

    // ---- THEME TOGGLE / EXPORT / IMPORT / RESET ----

    private void toggleStudioDayNight() {
        boolean isDark = Theme.isCurrentThemeDark();
        Theme.ThemeInfo targetTheme;
        if (isDark) {
            targetTheme = Theme.getTheme(org.telegram.messenger.MessagesController.getGlobalMainSettings().getString("dayTheme", "Blue"));
            if (targetTheme == null) {
                targetTheme = Theme.getTheme("Blue");
            }
        } else {
            targetTheme = Theme.getTheme(org.telegram.messenger.MessagesController.getGlobalMainSettings().getString("nightTheme", "Dark Blue"));
            if (targetTheme == null) {
                targetTheme = Theme.getTheme("Dark Blue");
            }
        }
        if (targetTheme != null) {
            Theme.selectedAutoNightType = Theme.AUTO_NIGHT_TYPE_NONE;
            Theme.saveAutoNightThemeConfig();
            Theme.applyTheme(targetTheme, !isDark);
            updateThemeButton();
            if (fragmentView != null) {
                fragmentView.setBackgroundColor(Theme.getColor(Theme.key_windowBackgroundGray));
            }
            refreshHeader();
            if (getParentActivity() != null) {
                rebuildControls(getParentActivity());
            }
            if (previewView != null) {
                previewView.refreshBackground();
            }
        }
    }

    private void exportProfileToClipboard(Context context) {
        if (!isStudioActive(context)) return;
        boolean copied = false;
        try {
            ClipboardManager cm = (ClipboardManager) context.getSystemService(Context.CLIPBOARD_SERVICE);
            if (cm != null && isStudioActive(context)) {
                String json = CustomUiConfig.exportProfileJson();
                if (json != null && !json.isEmpty()) {
                    cm.setPrimaryClip(ClipData.newPlainText("ForkCustomUI", json));
                    copied = true;
                }
            }
        } catch (RuntimeException ignored) {
            // Report the failure only to the editor that requested the copy.
        }
        if (!isStudioActive(context)) return;
        int message = copied ? R.string.CustomStudioExportedToast : R.string.CustomStudioCopyFailed;
        Toast.makeText(context, LocaleController.getString(message), Toast.LENGTH_SHORT).show();
    }

    private void showImportProfileDialog(Context context) {
        EditText input = new EditText(context);
        input.setHint("{...}");
        input.setTextColor(Theme.getColor(Theme.key_dialogTextBlack));
        input.setHintTextColor(Theme.getColor(Theme.key_dialogTextHint));
        input.setSingleLine(false);
        input.setMaxLines(6);

        TextView skipped = new TextView(context);
        skipped.setTextColor(Theme.getColor(Theme.key_dialogTextBlack));
        skipped.setTextSize(14);
        skipped.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        skipped.setPadding(0, 0, 0, dp(8));
        skipped.setVisibility(View.GONE);
        input.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
                if (skipped.getVisibility() == View.VISIBLE) {
                    skipped.setVisibility(View.GONE);
                    skipped.setText(null);
                }
            }
            @Override
            public void afterTextChanged(Editable s) {
                // Warn without clipping the paste, parsing it, or pushing the field below the keyboard.
                if (s.length() > CustomUiConfig.PROFILE_TEXT_LIMIT) {
                    input.setError(LocaleController.formatString(R.string.CustomStudioImportLimit,
                            s.length(), CustomUiConfig.PROFILE_TEXT_LIMIT));
                } else if (input.getError() != null) {
                    input.setError(null);
                }
            }
        });
        LinearLayout box = new LinearLayout(context);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(20), dp(8), dp(20), dp(4));
        box.addView(skipped, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));
        box.addView(input, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));

        CompactDialogHeading heading = CompactDialogHeading.create(context, getResourceProvider(), R.string.CustomStudioImport);
        AlertDialog dialog = heading.header(new AlertDialog.Builder(context, Theme.getWindowsProvider(getResourceProvider())), null)
                .setView(box)
                .setNegativeButton(LocaleController.getString(R.string.Cancel), (d, w) -> d.dismiss())
                .setNeutralButton(LocaleController.getString(R.string.CustomStudioImportCheck), (d, w) -> {
                    if (!isStudioDialogActive(d)) return;
                    CustomUiConfig.ProfilePreview preview = CustomUiConfig.previewProfileFromText(input.getText());
                    if (preview.result != CustomUiConfig.ProfileImportResult.READY) {
                        showProfileError(input, preview.result);
                        return;
                    }
                    input.setError(null);
                    if (preview.skippedFields > 0) {
                        skipped.setText(LocaleController.formatString(R.string.CustomStudioImportSkipped, preview.skippedFields));
                        skipped.setVisibility(View.VISIBLE);
                    }
                    String style = preview.mode == CustomUiConfig.MODE_BASIC
                            ? LocaleController.getString(R.string.CustomStudioModeBasic) : presetName(preview.preset);
                    Toast.makeText(context, LocaleController.formatString(R.string.CustomStudioImportReady, style),
                            Toast.LENGTH_SHORT).show();
                })
                .setPositiveButton(LocaleController.getString(R.string.OK), (d, w) -> {
                    if (!isStudioDialogActive(d)) return;
                    CustomUiConfig.ProfileImportResult result = CustomUiConfig.importProfileFromText(input.getText());
                    if (result != CustomUiConfig.ProfileImportResult.APPLIED) {
                        showProfileError(input, result);
                        return;
                    }
                    d.dismiss();
                    pendingDestination = null;
                    refreshHeader();
                    rebuildControls(context);
                    Toast.makeText(context, LocaleController.getString(R.string.CustomStudioImportedToast), Toast.LENGTH_SHORT).show();
                }).create();
        dialog.setDismissDialogByButtons(false);
        showStudioDialog(dialog, heading);
    }

    private void showStudioDialog(AlertDialog dialog) {
        showStudioDialog(dialog, null);
    }

    private void showStudioDialog(AlertDialog dialog, CompactDialogHeading heading) {
        if (!isStudioActive(dialog.getContext())) return;
        DialogCapturePolicy.inherit(dialog, getParentActivity());
        if (showDialog(dialog) != null && dialog.isShowing()) {
            if (heading == null) ModActionKeys.enableButtons(dialog);
            else heading.afterShow(dialog);
        }
    }

    private boolean isStudioActive(Context context) {
        android.app.Activity owner = getParentActivity();
        return !isPaused() && !isFinished && !isFinishing()
                && owner != null && !owner.isFinishing() && !owner.isDestroyed()
                && AndroidUtilities.findActivity(context) == owner;
    }

    private boolean isStudioDialogActive(DialogInterface candidate) {
        // Queued clicks can arrive during the exit animation, even after dismissal.
        return candidate instanceof AlertDialog dialog && !dialog.isDismissed()
                && dialog.isShowing() && isStudioActive(dialog.getContext());
    }

    private static void showProfileError(EditText input, CustomUiConfig.ProfileImportResult result) {
        int message;
        switch (result) {
            case EMPTY: message = R.string.CustomStudioImportEmpty; break;
            case TOO_LONG: message = R.string.CustomStudioImportTooLong; break;
            case INCOMPLETE: message = R.string.CustomStudioImportIncomplete; break;
            case UNSUPPORTED_VERSION: message = R.string.CustomStudioImportVersion; break;
            case UNSUPPORTED_STYLE: message = R.string.CustomStudioImportStyle; break;
            default: message = R.string.CustomStudioImportErrorToast; break;
        }
        input.setError(LocaleController.getString(message));
    }

    private void confirmResetDefaults(Context context) {
        showStudioDialog(new AlertDialog.Builder(context, Theme.getWindowsProvider(getResourceProvider()))
                .setTitle(LocaleController.getString(R.string.CustomStudioReset))
                .setMessage(LocaleController.getString(R.string.CustomStudioResetConfirm))
                .setNegativeButton(LocaleController.getString(R.string.Cancel), null)
                .setPositiveButton(LocaleController.getString(R.string.Reset), (d, w) -> {
                    if (!isStudioDialogActive(d)) return;
                    pendingDestination = null;
                    CustomUiConfig.resetCustomDefaults();
                    refreshHeader();
                    rebuildControls(context);
                })
                .create());
    }

    // ---- LIVE INTERACTIVE SWIPE-REACTIVE MINI PREVIEW STAGE ----

    private class StudioLivePreviewView extends FrameLayout {
        private final LiveWallpaperRenderer liveRenderer = new LiveWallpaperRenderer();
        private final LiveProceduralBackdropView liveBackground;
        private final View previewContent;
        private final ChatUnreadBadge unreadBadge = new ChatUnreadBadge();
        private boolean animating;
        private float sceneScale = 1f;
        private int previewActiveTab = -1;
        private float previewFabPulse = 0f;
        private final RectF lastFabRect = new RectF();
        private final RectF lastDockRect = new RectF();
        private float lastX, lastY, downX, downY;
        private boolean tracking;
        private VelocityTracker vt;

        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint strokePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final TextPaint textPaint = new TextPaint(Paint.ANTI_ALIAS_FLAG);
        private final RectF rTmp = new RectF();
        private final RectF rTmp2 = new RectF();

        // Sample strings and drawables are bound once. A preview never needs chat history.
        private final String[] examples = {
                LocaleController.getString(R.string.CustomStudioExampleName),
                LocaleController.getString(R.string.CustomStudioExampleSavedChat),
                LocaleController.getString(R.string.CustomStudioExampleMessage),
                LocaleController.getString(R.string.CustomStudioExampleNote)
        };
        private final String dayLabel = LocaleController.getString(R.string.CustomStudioExampleDay);
        private final String inputLabel = LocaleController.getString(R.string.CustomStudioExampleInput);
        private final String notificationsLabel = LocaleController.getString(R.string.CustomStudioExampleNotifications);
        private final String themeLabel = LocaleController.getString(R.string.CustomStudioExampleTheme);
        private final String themeName = LocaleController.getString(R.string.CustomStudioExampleThemeName);
        private final String applyLabel = LocaleController.getString(R.string.CustomStudioExampleApply);
        private final String confirmation = LocaleController.getString(R.string.CustomStudioExampleSaved);
        private final String avatarLetter = examples[0].substring(0, 1);
        private final DockTabGeometry dockTab = new DockTabGeometry();
        private final String[] dockLabels = {
                LocaleController.getString(R.string.MainTabsChats), LocaleController.getString(R.string.MainTabsContacts),
                LocaleController.getString(R.string.MainTabsCalls), LocaleController.getString(R.string.Settings),
                LocaleController.getString(R.string.NewsTitle), LocaleController.getString(R.string.MainTabsProfile)
        };
        private final int[] dockIcons = {R.drawable.msg_discussion, R.drawable.msg_contacts, R.drawable.msg_calls,
                R.drawable.msg_settings, R.drawable.news_chats, R.drawable.msg_openprofile};
        private final float[] waveHeights = {5f, 9f, 13f, 7f, 14f, 10f, 6f, 12f, 15f, 8f, 11f, 6f, 9f, 5f};
        private final SparseArray<Drawable> icons = new SparseArray<>();
        private final SparseIntArray iconColors = new SparseIntArray();
        private final Path previewClip = new Path();
        private final Paint backgroundPaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
        private final RectF backgroundBounds = new RectF();
        private final Rect sampleBounds = new Rect();
        private final RectF samplePosition = new RectF();
        private LandscapePreview landscape;
        private int cachedAccent;
        private int cachedSurface;
        private LinearGradient sceneGradient;
        private LinearGradient sceneRibbon;
        private int source, blur, style, transparency;
        private boolean zoom;
        private String title;

        private void refreshContent() {
            previewContent.invalidate();
            invalidate();
        }

        private void refreshBackground() {
            int selected = MainScreenBackground.getSource();
            if (wallpaperGallery != null) wallpaperGallery.select(selected);
            if (selected == MainScreenBackground.SOURCE_NONE && (pendingBlur >= 0 || pendingTransparency >= 0)) {
                selected = MainScreenBackground.SOURCE_PRESET_MOUNTAINS;
            }
            boolean chat = previewMode == 1;
            source = chat && !CustomUiConfig.isWallpaperSyncToChats()
                    ? MainScreenBackground.SOURCE_NONE : selected;
            boolean inheritsHome = chat && source != MainScreenBackground.SOURCE_NONE;
            blur = chat && !inheritsHome ? ChatGlassStyle.getBlurStep()
                    : pendingBlur >= 0 ? pendingBlur : MainScreenBackground.getBlurStep();
            style = chat && !inheritsHome ? ChatGlassStyle.getStyle() : MainScreenBackground.getStyle();
            transparency = pendingTransparency >= 0 ? pendingTransparency : MainScreenBackground.getTransparencyStep();
            zoom = MainScreenBackground.isZoom();
            title = MainScreenBackground.getClientTitle();
            boolean live = MainScreenBackground.isProceduralLive(source);
            liveBackground.setVisibility(live ? VISIBLE : GONE);
            if (live) liveBackground.setConfig(source, blur, style, zoom, false);
            previewContent.setAlpha(chat || source == MainScreenBackground.SOURCE_NONE
                    ? 1f : MainScreenBackground.getUiAlpha(transparency));
            prepareLandscape();
            refreshContent();
        }

        @Override
        protected void onSizeChanged(int w, int h, int oldw, int oldh) {
            super.onSizeChanged(w, h, oldw, oldh);
            backgroundBounds.set(0, 0, w, h);
            previewClip.rewind();
            previewClip.addRoundRect(backgroundBounds, dp(18), dp(18), Path.Direction.CW);
            sceneGradient = null;
            clearLandscape();
            prepareLandscape();
        }

        private void clearLandscape() {
            if (landscape != null) {
                landscape.generation++;
                landscape = null;
            }
        }

        private void prepareLandscape() {
            if (!MainScreenBackground.isStaticPreset(source) || !isAttachedToWindow()
                    || getWidth() <= 0 || getHeight() <= 0) {
                clearLandscape();
                return;
            }
            if (landscape == null || landscape.source != source) {
                clearLandscape();
                landscape = new LandscapePreview(source);
            }
            landscape.render(blur, style, zoom);
        }

        // Reuse a single crop for all slider steps at this size. Only globalQueue accesses the original.
        private final class LandscapePreview {
            private final int source;
            private final float ratio = Math.min(1f, 900f / Math.max(getWidth(), getHeight()));
            private final int width = Math.max(2, Math.round(getWidth() * ratio));
            private final int height = Math.max(2, Math.round(getHeight() * ratio));
            private Bitmap original, sample;
            private volatile int generation;
            private int lastBlur = -1;
            private int lastStyle;
            private boolean lastZoom;

            LandscapePreview(int source) { this.source = source; }

            void render(int blur, int style, boolean zoom) {
                if (blur == lastBlur && style == lastStyle && zoom == lastZoom) return;
                lastBlur = blur;
                lastStyle = style;
                lastZoom = zoom;
                int request = ++generation;
                Utilities.globalQueue.postRunnable(() -> {
                    if (request != generation) return;
                    if (original == null) {
                        original = MainScreenBackground.createPresetBitmap(source, width, height);
                    }
                    if (request != generation) return;
                    Bitmap rendered = MainScreenBackground.renderWallpaperBase(original, width, height, blur, style, zoom);
                    AndroidUtilities.runOnUIThread(() -> {
                        if (request != generation) {
                            if (rendered != null && rendered != original) rendered.recycle();
                            return;
                        }
                        sample = rendered;
                        invalidate();
                    });
                });
            }
        }

        @Override
        protected void onDraw(@NonNull Canvas canvas) {
            if (liveBackground.getVisibility() == VISIBLE) return;
            int w = getWidth(), h = getHeight();
            if (w <= 0 || h <= 0) return;
            boolean moving = liveRenderer.stepPhysics();
            Bitmap sample = landscape == null ? null : landscape.sample;
            if (sample != null) {
                sampleBounds.set(0, 0, sample.getWidth(), sample.getHeight());
                MainScreenBackground.positionBackground(sampleBounds, samplePosition, w, h,
                        liveRenderer.getParallaxX(), liveRenderer.getParallaxY());
                canvas.drawBitmap(sample, sampleBounds, samplePosition, backgroundPaint);
            } else {
                int accent = previewCompareBasic ? Theme.getColor(Theme.key_featuredStickers_addButton) : accentColor();
                int surface = surfaceColor();
                boolean dark = Theme.isCurrentThemeDark();
                // A theme-based sample keeps private photos and videos out of the studio.
                if (sceneGradient == null || cachedAccent != accent || cachedSurface != surface) {
                    cachedAccent = accent;
                    cachedSurface = surface;
                    int companion = CustomUiDrawHelper.shiftHue(accent, 53f);
                    int start = ColorUtils.blendARGB(surface, accent, dark ? 0.26f : 0.32f);
                    int end = ColorUtils.blendARGB(surface, companion, dark ? 0.22f : 0.30f);
                    sceneGradient = new LinearGradient(0, 0, w, h, start, end, Shader.TileMode.CLAMP);
                    sceneRibbon = new LinearGradient(w, 0, w * 0.32f, h,
                            ColorUtils.setAlphaComponent(Color.WHITE, dark ? 12 : 96),
                            ColorUtils.setAlphaComponent(accent, dark ? 40 : 72), Shader.TileMode.CLAMP);
                }
                backgroundPaint.setShader(sceneGradient);
                canvas.drawRect(backgroundBounds, backgroundPaint);
                backgroundPaint.setShader(sceneRibbon);
                float dx = liveRenderer.getParallaxX() * w * 0.12f;
                float dy = liveRenderer.getParallaxY() * h * 0.12f;
                canvas.drawCircle(w * 0.88f - dx, h * 0.12f - dy, w * 0.51f, backgroundPaint);
                canvas.drawCircle(w * 0.15f + dx, h * 1.12f + dy, w * 0.4f, backgroundPaint);
                backgroundPaint.setShader(null);
            }
            liveRenderer.drawInteractiveSwipeOverlay(canvas, w, h);
            if (moving && animating && isShown() && hasWindowFocus() && SharedConfig.animationsEnabled()) {
                postInvalidateOnAnimation();
            }
        }

        @Override
        protected boolean drawChild(Canvas canvas, View child, long drawingTime) {
            if (child == previewContent) {
                if (previewMode == 1) {
                    if (landscape != null) {
                        MainScreenBackground.positionGlass(canvas, getWidth(), getHeight(), style,
                                liveRenderer.getParallaxX(), liveRenderer.getParallaxY());
                    } else {
                        MainScreenBackground.drawGlassMaterialOverlay(canvas, getWidth(), getHeight(), style);
                    }
                } else if (source != MainScreenBackground.SOURCE_NONE) {
                    MainScreenBackground.drawWallpaperFinish(canvas, getContext(), getWidth(), getHeight(),
                            surfaceColor(), Theme.isCurrentThemeDark(), transparency, blur,
                            source, style, liveRenderer.getParallaxX(), liveRenderer.getParallaxY());
                }
            }
            return super.drawChild(canvas, child, drawingTime);
        }

        @Override
        public void draw(@NonNull Canvas canvas) {
            if (canvas.isHardwareAccelerated()) {
                super.draw(canvas);
            } else {
                int save = canvas.save();
                canvas.clipPath(previewClip);
                super.draw(canvas);
                canvas.restoreToCount(save);
            }
        }

        private void icon(Canvas canvas, int id, float x, float y, float side, int tint) {
            Drawable drawable = icons.get(id);
            if (drawable == null) {
                drawable = getContext().getDrawable(id).mutate();
                icons.put(id, drawable);
            }
            if (iconColors.get(id) != tint) {
                iconColors.put(id, tint);
                drawable.setTint(tint);
            }
            int l = Math.round(x - side / 2);
            int t = Math.round(y - side / 2);
            drawable.setBounds(l, t, l + Math.round(side), t + Math.round(side));
            drawable.draw(canvas);
        }

        private void label(Canvas canvas, String label, int tint, float size, float x, float centerY, float width,
                           Paint.Align align) {
            if (width <= 0 || TextUtils.isEmpty(label)) return;
            textPaint.setTextSize(dpf2(size));
            textPaint.setColor(tint);
            textPaint.setTextAlign(align);
            CharSequence line = textPaint.measureText(label) <= width ? label
                    : TextUtils.ellipsize(label, textPaint, width, TextUtils.TruncateAt.END);
            canvas.drawText(line, 0, line.length(), x, centerY - (textPaint.descent() + textPaint.ascent()) / 2f, textPaint);
            textPaint.setTextAlign(Paint.Align.LEFT);
        }

        StudioLivePreviewView(Context context) {
            super(context);
            setContentDescription(LocaleController.getString(R.string.CustomStudioSwipeHint));
            setWillNotDraw(false);
            // Isolate live frames so they can reuse the display list for labels, icons and chat rows.
            liveBackground = new LiveProceduralBackdropView(context, liveRenderer);
            liveBackground.setAnimating(false);
            liveBackground.setVisibility(GONE);
            addView(liveBackground);
            previewContent = new View(context) {
                @Override
                protected void onDraw(@NonNull Canvas canvas) {
                    drawPreview(canvas);
                }
            };
            addView(previewContent);
            strokePaint.setStyle(Paint.Style.STROKE);
            textPaint.setTypeface(AndroidUtilities.bold());
        }

        void setAnimating(boolean active) {
            animating = active;
            updatePlayback();
            if (active) refreshContent();
        }

        private void updatePlayback() {
            boolean playing = animating && isShown() && hasWindowFocus() && SharedConfig.animationsEnabled();
            liveBackground.setAnimating(playing);
            if (playing) liveRenderer.resetClock();
        }

        private void invalidateWallpaper() {
            if (liveBackground.getVisibility() == VISIBLE) liveBackground.invalidate();
            else invalidate();
        }

        @Override
        public boolean onTouchEvent(MotionEvent ev) {
            int action = ev.getActionMasked();
            float w = Math.max(dp(120), getWidth());
            float h = Math.max(dp(120), getHeight());
            if (action == MotionEvent.ACTION_DOWN) {
                if (getParent() != null) getParent().requestDisallowInterceptTouchEvent(true);
                downX = lastX = ev.getX();
                downY = lastY = ev.getY();
                tracking = true;
                if (vt == null) vt = VelocityTracker.obtain();
                else vt.clear();
                vt.addMovement(ev);
                return true;
            } else if (action == MotionEvent.ACTION_MOVE && tracking) {
                if (vt != null) vt.addMovement(ev);
                float dx = ev.getX() - lastX;
                float dy = ev.getY() - lastY;
                lastX = ev.getX();
                lastY = ev.getY();
                liveRenderer.onTouchSwipe(ev.getX() / w, ev.getY() / h, -dx / (w * 0.45f), -dy / (h * 0.55f));
                invalidateWallpaper();
                return true;
            } else if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
                if (getParent() != null) getParent().requestDisallowInterceptTouchEvent(false);
                tracking = false;
                float vx = 0f, vy = 0f;
                if (vt != null) {
                    vt.addMovement(ev);
                    vt.computeCurrentVelocity(1000);
                    vx = -vt.getXVelocity() / (w * 1.0f);
                    vy = -vt.getYVelocity() / (h * 1.0f);
                    vt.recycle();
                    vt = null;
                }
                if (action == MotionEvent.ACTION_CANCEL) {
                    liveRenderer.onTouchRelease(0, 0);
                    invalidateWallpaper();
                    return true;
                }
                if (action == MotionEvent.ACTION_UP && Math.hypot(ev.getX() - downX, ev.getY() - downY) < dp(12)) {
                    liveRenderer.onTap(ev.getX() / w, ev.getY() / h);
                    if (previewMode == 0 && lastFabRect.contains(ev.getX() / sceneScale, ev.getY() / sceneScale)) {
                        previewFabPulse = 1f;
                        previewContent.invalidate();
                        CustomUiDrawHelper.performHaptic(this, true);
                    } else if (previewMode == 0 && lastDockRect.contains(ev.getX() / sceneScale, ev.getY() / sceneScale)) {
                        float rel = (ev.getX() / sceneScale - lastDockRect.left) / Math.max(1f, lastDockRect.width());
                        previewActiveTab = Math.max(0, Math.min(3, (int) (rel * 4f)));
                        previewContent.invalidate();
                        CustomUiDrawHelper.performHaptic(this, false);
                    }
                }
                liveRenderer.onTouchRelease(vx, vy);
                invalidateWallpaper();
                return true;
            }
            return super.onTouchEvent(ev);
        }

        private void drawPreview(Canvas canvas) {
            int w = getWidth();
            int h = getHeight();
            if (w <= 0 || h <= 0) return;

            boolean isDark = Theme.isCurrentThemeDark();
            boolean custom = CustomUiConfig.isCustomMode() && !previewCompareBasic;
            int accent = custom
                    ? CustomUiConfig.getEffectiveAccent(Theme.getColor(Theme.key_featuredStickers_addButton))
                    : Theme.getColor(Theme.key_featuredStickers_addButton);
            int surface = Theme.getColor(Theme.key_windowBackgroundWhite);
            int textPrimary = Theme.getColor(Theme.key_windowBackgroundWhiteBlackText);

            if (!SharedConfig.animationsEnabled()) previewFabPulse = 0f;
            if (previewFabPulse > 0.01f) {
                previewFabPulse *= 0.84f;
                if (previewFabPulse < 0.01f) previewFabPulse = 0f;
            }

            // Scale the scene uniformly on small windows. Touch coordinates use the same transform.
            sceneScale = Math.min(1.42f, Math.min(w / dpf2(250), h / dpf2(218)));
            canvas.save();
            canvas.scale(sceneScale, sceneScale);
            w = Math.round(w / sceneScale);
            h = Math.round(h / sceneScale);
            if (previewMode == 1) {
                drawChatPreview(canvas, w, h, custom, isDark, accent, surface, textPrimary);
            } else if (previewMode == 2) {
                drawMenuPreview(canvas, w, h, custom, isDark, accent, surface, textPrimary);
            } else {
                drawMainScreenPreview(canvas, w, h, custom, isDark, accent, surface, textPrimary);
            }

            canvas.restore();
            if (previewFabPulse > 0f && animating && isShown() && hasWindowFocus()) {
                previewContent.postInvalidateOnAnimation();
            }
        }

        @Override
        public void onWindowFocusChanged(boolean hasWindowFocus) {
            super.onWindowFocusChanged(hasWindowFocus);
            updatePlayback();
            if (hasWindowFocus && animating) refreshContent();
        }

        @Override
        protected void onVisibilityChanged(View changedView, int visibility) {
            super.onVisibilityChanged(changedView, visibility);
            if (liveBackground != null) updatePlayback();
        }

        @Override
        protected void onAttachedToWindow() {
            super.onAttachedToWindow();
            refreshBackground();
            updatePlayback();
        }

        @Override
        protected void onDetachedFromWindow() {
            clearLandscape();
            if (vt != null) {
                vt.recycle();
                vt = null;
            }
            if (tracking) {
                liveRenderer.onTouchRelease(0, 0);
                tracking = false;
            }
            super.onDetachedFromWindow();
        }

        private void drawMainScreenPreview(Canvas canvas, int w, int h, boolean custom, boolean isDark, int accent, int surface, int textPrimary) {
            // Mini Header
            float hdrH = dp(34);
            int hdrStyle = custom ? CustomUiConfig.getHeaderStyle() : CustomUiConfig.HEADER_STYLE_NATIVE;
            if (hdrStyle == CustomUiConfig.HEADER_STYLE_FLOATING_ISLAND) {
                rTmp.set(dp(8), dp(5), w - dp(8), dp(5) + hdrH - dp(4));
                CustomUiDrawHelper.drawGlassCardSurface(canvas, rTmp, dp(15), surface, 56, false, false, accent, isDark, CustomUiConfig.ROW_STYLE_FLOATING_GLASS);
            } else if (hdrStyle == CustomUiConfig.HEADER_STYLE_FROSTED_BAR || !custom) {
                paint.setShader(null);
                paint.setColor(ColorUtils.setAlphaComponent(surface, custom ? 195 : 235));
                canvas.drawRect(0, 0, w, hdrH, paint);
            }

            // Mini Header Button (Menu/Search)
            if (custom && CustomUiConfig.getHeaderButtonStyle() != CustomUiConfig.ICON_BTN_BARE) {
                CustomUiDrawHelper.drawIconButtonBackdrop(canvas, dp(22), dp(20), dp(22),
                        CustomUiConfig.getHeaderButtonStyle(), CustomUiConfig.getHeaderButtonRadiusDp() * 0.65f,
                        accent, isDark, false);
            }
            paint.setShader(null);
            paint.setColor(textPrimary);
            canvas.drawRect(dp(17), dp(17), dp(27), dp(18.5f), paint);
            canvas.drawRect(dp(17), dp(20), dp(27), dp(21.5f), paint);
            canvas.drawRect(dp(17), dp(23), dp(27), dp(24.5f), paint);

            boolean centered = custom && CustomUiConfig.isHeaderTitleCenter();
            label(canvas, title, textPrimary, 13, centered ? w * 0.5f : dp(41), dp(20),
                    w - dp(82), centered ? Paint.Align.CENTER : Paint.Align.LEFT);
            icon(canvas, R.drawable.msg_search, w - dp(23), dp(20), dp(17), textPrimary);
            if (LumaWinterLights.isEnabled()) {
                float gw = Math.min(dp(136), w * 0.58f);
                float gh = dp(9);
                canvas.save();
                canvas.translate((w - gw) * 0.5f, hdrH - dp(6));
                LumaWinterLights.draw(canvas, gw, gh);
                canvas.restore();
            }

            // Mini 3D Folder Carousel strip when enabled
            float rowTop = dp(44);
            if (MainScreenBackground.isFolderCarouselEnabled()) {
                float fcH = dp(24);
                float fcW = dp(86);
                float fcCy = dp(49);
                float fcRad = custom ? Math.min(dp(12), CustomUiConfig.scaleRadiusPx(CustomUiConfig.getFolderCardRadiusDp() * 0.55f)) : dp(10);
                // Side tilted mini folder cards
                rTmp.set(w * 0.5f - fcW * 1.18f, fcCy - fcH * 0.40f, w * 0.5f - fcW * 0.54f, fcCy + fcH * 0.40f);
                CustomUiDrawHelper.drawGlassCardSurface(canvas, rTmp, fcRad * 0.8f, surface, 38, false, false, accent, isDark, CustomUiConfig.ROW_STYLE_FLOATING_GLASS);
                rTmp.set(w * 0.5f + fcW * 0.54f, fcCy - fcH * 0.40f, w * 0.5f + fcW * 1.18f, fcCy + fcH * 0.40f);
                CustomUiDrawHelper.drawGlassCardSurface(canvas, rTmp, fcRad * 0.8f, surface, 38, false, false, accent, isDark, CustomUiConfig.ROW_STYLE_FLOATING_GLASS);
                // Center active mini 3D glass folder card
                rTmp.set(w * 0.5f - fcW * 0.5f, fcCy - fcH * 0.5f, w * 0.5f + fcW * 0.5f, fcCy + fcH * 0.5f);
                CustomUiDrawHelper.drawGlassCardSurface(canvas, rTmp, fcRad, surface,
                        custom ? Math.min(82, CustomUiConfig.getFolderOpacityPct()) : 64, false, true, accent, isDark, CustomUiConfig.ROW_STYLE_FLOATING_GLASS);
                paint.setShader(null);
                paint.setColor(accent);
                canvas.drawCircle(rTmp.left + dp(13), fcCy, dp(4.5f), paint);
                paint.setColor(ColorUtils.setAlphaComponent(textPrimary, 190));
                canvas.drawRoundRect(rTmp.left + dp(23), fcCy - dp(2.2f), rTmp.right - dp(12), fcCy + dp(2.2f), dp(2), dp(2), paint);
                rowTop = dp(67);
            }

            // 2 Mini Chat Rows
            int density = custom ? CustomUiConfig.getChatRowDensity() : CustomUiConfig.DENSITY_STANDARD;
            float rowH = dp(density == CustomUiConfig.DENSITY_COMPACT ? 38 : density == CustomUiConfig.DENSITY_SPACIOUS ? 45 : 41);
            int dividerMode = custom ? CustomUiConfig.getEffectiveChatRowDividerMode() : CustomUiConfig.DIVIDER_DEFAULT;
            float marginH = custom ? dpf2(CustomUiConfig.getChatRowMarginHDp() * 0.72f) : 0f;
            float gapV = custom ? dpf2(CustomUiConfig.getChatRowGapVDp() * 0.72f) : 0f;
            for (int i = 0; i < 2; i++) {
                float rt = rowTop + i * (rowH + gapV);
                rTmp.set(marginH, rt, w - marginH, rt + rowH);
                if (custom && CustomUiConfig.getChatRowStyle() != CustomUiConfig.ROW_STYLE_CLASSIC
                        && CustomUiConfig.getChatRowStyle() != CustomUiConfig.ROW_STYLE_AIRY_MINIMAL) {
                    float r = Math.min(rowH * 0.45f, CustomUiConfig.scaleRadiusPx(CustomUiConfig.getChatRowRadiusDp() * 0.72f));
                    boolean outlined = CustomUiConfig.getChatRowStyle() == CustomUiConfig.ROW_STYLE_OUTLINED_CARDS;
                    int opacity = CustomUiConfig.getChatRowOpacityPct();
                    if (CustomUiConfig.getChatRowStyle() == CustomUiConfig.ROW_STYLE_SOFT_CARDS) opacity = Math.min(100, opacity + 6);
                    CustomUiDrawHelper.drawGlassCardSurface(canvas, rTmp, r, surface,
                            opacity, outlined,
                            i == 0 && CustomUiConfig.isPinnedRowAccent(), accent, isDark, CustomUiConfig.getChatRowStyle());
                } else if (!custom) {
                    paint.setColor(ColorUtils.setAlphaComponent(surface, 225));
                    canvas.drawRect(rTmp, paint);
                }

                // Mini Avatar
                float avSz = dp(26);
                float avL = rTmp.left + dp(10);
                float avT = rt + (rowH - avSz) * 0.5f;
                rTmp2.set(avL, avT, avL + avSz, avT + avSz);
                float avR = avSz * 0.5f;
                if (custom) {
                    int ash = CustomUiConfig.getChatAvatarShape();
                    if (ash == CustomUiConfig.AVATAR_SQUIRCLE) avR = avSz * 0.34f;
                    else if (ash == CustomUiConfig.AVATAR_ROUNDED_SQUARE) avR = avSz * 0.24f;
                    else if (ash == CustomUiConfig.AVATAR_SOFT_SQUARE) avR = avSz * 0.14f;
                }
                paint.setShader(null);
                int avatar = i == 0 ? (isDark ? 0xFFA38AF9 : 0xFF9267D6) : accent;
                paint.setColor(avatar);
                canvas.drawRoundRect(rTmp2, avR, avR, paint);
                if (custom && CustomUiConfig.isChatAvatarRing()) {
                    strokePaint.setStrokeWidth(dpf2(0.95f));
                    strokePaint.setColor(ColorUtils.setAlphaComponent(i == 0 ? accent : Color.WHITE, 128));
                    rTmp2.inset(-dpf2(1.4f), -dpf2(1.4f));
                    canvas.drawRoundRect(rTmp2, avR + dpf2(1.4f), avR + dpf2(1.4f), strokePaint);
                }
                if (i == 0) {
                    label(canvas, avatarLetter, CustomUiDrawHelper.contrastText(avatar),
                            12, rTmp2.centerX(), rTmp2.centerY(), avSz, Paint.Align.CENTER);
                } else {
                    icon(canvas, R.drawable.msg_saved, rTmp2.centerX(), rTmp2.centerY(), dp(17),
                            CustomUiDrawHelper.contrastText(avatar));
                }

                if (i == 0) {
                    int oStyle = custom ? CustomUiConfig.getOnlineDotStyle() : CustomUiConfig.ONLINE_DOT_NATIVE;
                    int dotCol = oStyle == CustomUiConfig.ONLINE_DOT_ACCENT ? accent : 0xFF22C55E;
                    float ox = avL + avSz - dp(2);
                    float oy = avT + avSz - dp(2);
                    if (oStyle == CustomUiConfig.ONLINE_DOT_GLOW || oStyle == CustomUiConfig.ONLINE_DOT_ACCENT) {
                        paint.setColor(ColorUtils.setAlphaComponent(dotCol, 85));
                        canvas.drawCircle(ox, oy, dp(5.2f), paint);
                    }
                    paint.setColor(surface);
                    canvas.drawCircle(ox, oy, dp(3.6f), paint);
                    paint.setColor(dotCol);
                    canvas.drawCircle(ox, oy, dp(2.5f), paint);
                }

                float textX = avL + avSz + dp(9);
                float textWidth = rTmp.right - textX - dp(56);
                label(canvas, examples[i], textPrimary, 11.5f, textX, avT + dp(6), textWidth, Paint.Align.LEFT);
                label(canvas, examples[i + 2], ColorUtils.setAlphaComponent(textPrimary, 196),
                        10, textX, avT + dp(20), textWidth, Paint.Align.LEFT);
                label(canvas, i == 0 ? "14:25" : "12:04", ColorUtils.setAlphaComponent(textPrimary, 192),
                        9, rTmp.right - dp(12), avT + dp(5.5f), dp(36), Paint.Align.RIGHT);

                // Unread Badge on row 0
                if (i == 0) {
                    float bw = dp(17);
                    float bh = dp(13);
                    rTmp2.set(rTmp.right - bw - dp(12), avT + dp(14), rTmp.right - dp(12), avT + dp(14) + bh);
                    int badgeText;
                    if (custom) {
                        badgeText = unreadBadge.draw(canvas, rTmp2, CustomUiConfig.getEffectiveAccent(
                                Theme.getColor(Theme.key_chats_unreadCounter)), surface, 255, 0.63f, null);
                    } else {
                        paint.setColor(Theme.getColor(Theme.key_chats_unreadCounter));
                        canvas.drawRoundRect(rTmp2, bh * 0.5f, bh * 0.5f, paint);
                        badgeText = Theme.getColor(Theme.key_chats_unreadCounterText);
                    }
                    if (dividerMode != CustomUiConfig.DIVIDER_HIDDEN) {
                        float end = dividerMode == CustomUiConfig.DIVIDER_INSET ? rTmp.right - dp(12) : w;
                        float y = rTmp.bottom + gapV * 0.5f;
                        paint.setColor(ColorUtils.setAlphaComponent(textPrimary, 28));
                        canvas.drawRect(textX, y - dpf2(0.6f), end, y, paint);
                    }
                    label(canvas, "5", badgeText, 9.5f, rTmp2.centerX(), rTmp2.centerY(), bw, Paint.Align.CENTER);
                }
            }

            // Mini FAB (tappable!)
            float fabSz = custom ? dp(CustomUiConfig.getFabSizeDp() * 0.56f) : dp(28);
            float fabW = (custom && CustomUiConfig.getFabShape() == CustomUiConfig.SHAPE_SOFT_PILL) ? fabSz * 1.24f : fabSz;
            float fabR = w - dp(12);
            float dockH = custom ? dp(CustomUiConfig.getDockHeightDp() * 0.56f) : dp(30);
            float dockBottomM = custom ? dp(6 + CustomUiConfig.getDockBottomMarginDp() * 0.4f) : dp(8);
            float fabB = h - dockH - dockBottomM - dp(8);
            rTmp.set(fabR - fabW, fabB - fabSz, fabR, fabB);
            lastFabRect.set(rTmp);
            canvas.save();
            if (previewFabPulse > 0.01f) {
                float pScale = 1f - 0.14f * (float) Math.sin(previewFabPulse * Math.PI);
                canvas.scale(pScale, pScale, rTmp.centerX(), rTmp.centerY());
            }
            if (custom) {
                CustomUiDrawHelper.drawStyledActionButton(canvas, rTmp,
                        CustomUiConfig.getFabShape(), CustomUiConfig.getFabStyle(),
                        CustomUiConfig.getFabCornerRadiusDp() * 0.6f, accent,
                        CustomUiConfig.getFabGlassAlphaPct(), CustomUiConfig.getFabBorderWidthDp(),
                        isDark, previewFabPulse > 0.2f);
            } else {
                paint.setShader(null);
                paint.setColor(Theme.getColor(Theme.key_featuredStickers_addButton));
                canvas.drawOval(rTmp, paint);
            }
            int fabIconCol = custom
                    ? CustomUiDrawHelper.resolveActionButtonIconColor(CustomUiConfig.getFabStyle(),
                            CustomUiDrawHelper.contrastText(accent), accent, isDark)
                    : Color.WHITE;
            icon(canvas, R.drawable.msg_edit, rTmp.centerX(), rTmp.centerY(),
                    fabSz * 0.55f * (custom ? CustomUiConfig.getFabIconScalePct() / 100f : 1f), fabIconCol);
            canvas.restore();

            // Mini Secondary FAB above primary FAB when enabled
            if (custom && CustomUiConfig.getSecondaryFabAction() != CustomUiConfig.SEC_FAB_HIDDEN) {
                float subSz = dp(20);
                float subCx = rTmp.left - dp(17);
                float subCy = rTmp.centerY();
                CustomUiDrawHelper.drawIconButtonBackdrop(canvas, subCx, subCy, subSz,
                        CustomUiConfig.getHeaderButtonStyle() == CustomUiConfig.ICON_BTN_BARE
                                ? CustomUiConfig.ICON_BTN_SQUIRCLE_GLASS
                                : CustomUiConfig.getHeaderButtonStyle(),
                        CustomUiConfig.getFabCornerRadiusDp() * 0.6f, accent, isDark, false);
                int action = CustomUiConfig.getSecondaryFabAction();
                int subIcon = action == CustomUiConfig.SEC_FAB_STORIES ? R.drawable.msg_camera
                        : action == CustomUiConfig.SEC_FAB_SAVED ? R.drawable.msg_saved
                        : action == CustomUiConfig.SEC_FAB_STUDIO ? R.drawable.msg_palette : R.drawable.msg_customize;
                icon(canvas, subIcon, subCx, subCy, dp(14), textPrimary);
            }

            // Mini Bottom Dock (tappable tabs!)
            boolean edge = custom && CustomUiConfig.getDockStyle() == CustomUiConfig.DOCK_STYLE_EDGE_TO_EDGE;
            boolean compact = custom && CustomUiConfig.getDockStyle() == CustomUiConfig.DOCK_STYLE_MINIMAL_COMPACT;
            float dockW = edge ? w - dp(12) : Math.min(w - dp(36), dp(compact ? 184 : 212));
            float dockL = (w - dockW) * 0.5f;
            float dockT = h - dockH - dockBottomM;
            rTmp.set(dockL, dockT, dockL + dockW, dockT + dockH);
            lastDockRect.set(rTmp);
            float dockR = custom
                    ? Math.min(dockH * 0.5f, CustomUiConfig.scaleRadiusPx(CustomUiConfig.getDockCornerRadiusDp() * 0.6f))
                    : dockH * 0.5f;
            CustomUiDrawHelper.drawGlassCardSurface(canvas, rTmp, dockR, surface,
                    custom ? CustomUiConfig.getDockOpacityPct() : 72,
                    custom && CustomUiConfig.getDockStyle() == CustomUiConfig.DOCK_STYLE_CONTOUR_GLASS,
                    false, accent, isDark, CustomUiConfig.ROW_STYLE_FLOATING_GLASS);

            // 4 Mini Dock Tabs + Active Indicator
            float tabW = dockW / 4f;
            int ind = custom ? CustomUiConfig.getDockIndicatorStyle() : CustomUiConfig.TAB_IND_SOFT_PILL;
            final boolean news = getMessagesController().newsFeedAllowed();
            final boolean calls = getMessagesController().callsTabShown();
            final int activeTab = previewActiveTab < 0 ? (news ? 1 : 0) : previewActiveTab;
            float actCx = dockL + tabW * (activeTab + 0.5f);
            float marker = ind == CustomUiConfig.TAB_IND_UNDERLINE ? dpf2(2.8f)
                    : ind == CustomUiConfig.TAB_IND_GLOW_DOT ? dpf2(3.8f) : 0f;
            if (ind == CustomUiConfig.TAB_IND_UNDERLINE) {
                paint.setColor(accent);
                canvas.drawRoundRect(actCx - dp(9), rTmp.bottom - dpf2(2.3f), actCx + dp(9), rTmp.bottom - dpf2(0.7f), dp(1), dp(1), paint);
            } else if (ind == CustomUiConfig.TAB_IND_GLOW_DOT) {
                paint.setColor(accent);
                canvas.drawCircle(actCx, rTmp.bottom - dpf2(1.9f), dpf2(1.4f), paint);
            } else if (ind != CustomUiConfig.TAB_IND_NONE) {
                rTmp2.set(dockL + tabW * activeTab + dp(3), dockT + dp(3), dockL + tabW * (activeTab + 1) - dp(3), rTmp.bottom - dp(3));
                paint.setColor(ColorUtils.setAlphaComponent(accent, ind == CustomUiConfig.TAB_IND_ACCENT_GLOW ? 64 : 32));
                canvas.drawRoundRect(rTmp2, dockR * 0.8f, dockR * 0.8f, paint);
                if (ind == CustomUiConfig.TAB_IND_OUTLINED_RING) {
                    strokePaint.setStrokeWidth(dpf2(1f));
                    strokePaint.setColor(accent);
                    canvas.drawRoundRect(rTmp2, dockR * 0.8f, dockR * 0.8f, strokePaint);
                }
            }
            int labels = custom ? CustomUiConfig.getDockLabelMode() : CustomUiConfig.DOCK_LABELS_ALWAYS;
            int activeInk = CustomUiDrawHelper.readableText(accent, surface);
            for (int t = 0; t < 4; t++) {
                final int item = switch (t) {
                    case 0 -> news ? 4 : 0; // News precedes Chats, when enabled.
                    case 1 -> news ? 0 : 1;
                    case 2 -> calls ? 2 : 3;
                    default -> 5; // Neutral profile icon, never the user's photo.
                };
                float tcx = dockL + tabW * (t + 0.5f);
                boolean active = t == activeTab;
                boolean showLabel = labels == CustomUiConfig.DOCK_LABELS_ALWAYS
                        || (labels == CustomUiConfig.DOCK_LABELS_ACTIVE_ONLY && active);
                float iconSize = dpf2(15) * (custom ? CustomUiConfig.getDockIconScalePct() / 100f : 1f);
                if (active && custom && CustomUiConfig.isDockTabScaleBounce()) iconSize *= 1.11f;
                dockTab.measure(tabW, dockH, iconSize, dpf2(9f), showLabel ? 1f : 0f, marker, dpf2(0.65f));
                int tint = active ? activeInk : ColorUtils.setAlphaComponent(textPrimary, 205);
                icon(canvas, dockIcons[item], tcx, dockT + dockTab.iconCenterY, dockTab.iconSize, tint);
                if (showLabel) {
                    label(canvas, dockLabels[item], tint, 7.5f, tcx, dockT + dockTab.labelTop + dpf2(4.5f),
                            tabW - dp(4), Paint.Align.CENTER);
                }
            }
        }

        private void drawChatPreview(Canvas canvas, int w, int h, boolean custom, boolean isDark, int accent, int surface, int textPrimary) {
            // Mini Date / Service Pill at top center
            float dpW = dp(52);
            float dpH = dp(16);
            rTmp.set(w * 0.5f - dpW * 0.5f, dp(12), w * 0.5f + dpW * 0.5f, dp(12) + dpH);
            paint.setShader(null);
            paint.setColor(isDark ? 0x99091223 : 0xA0233D58);
            canvas.drawRoundRect(rTmp, dpH * 0.5f, dpH * 0.5f, paint);
            if (custom && CustomUiConfig.getServicePillStyle() != CustomUiConfig.SERVICE_PILL_NATIVE) {
                CustomUiDrawHelper.drawSurfaceRimOverlay(canvas, rTmp, dpH * 0.5f, CustomUiConfig.getServicePillStyle(), accent, isDark, 0.9f);
            }
            label(canvas, dayLabel, Color.WHITE, 9.5f, rTmp.centerX(), rTmp.centerY(), dpW - dp(6), Paint.Align.CENTER);

            // Mini Incoming Bubble
            float bubRad = custom ? Math.min(dp(18), CustomUiConfig.scaleRadiusPx(CustomUiConfig.getBubbleRadiusDp() * 0.78f)) : dp(12);
            int inAlpha = custom ? Math.round(255 * CustomUiConfig.getEffectiveBubbleAlphaFactor(false)) : 235;
            int outAlpha = custom ? Math.round(255 * CustomUiConfig.getEffectiveBubbleAlphaFactor(true)) : 240;

            rTmp.set(dp(14), dp(34), w * 0.62f, dp(72));
            paint.setShader(null);
            paint.setColor(ColorUtils.setAlphaComponent(surface, inAlpha));
            canvas.drawRoundRect(rTmp, bubRad, bubRad, paint);
            if (custom && (CustomUiConfig.isBubbleGlassRim() || CustomUiConfig.isBubbleShadowGlow())) {
                CustomUiDrawHelper.drawBubbleDecoration(canvas, rTmp, bubRad, CustomUiConfig.getBubbleRimStrength(), false, accent, isDark);
            }
            label(canvas, examples[2], textPrimary, 11, rTmp.left + dp(11), rTmp.centerY() - dp(3),
                    rTmp.width() - dp(22), Paint.Align.LEFT);
            label(canvas, "14:25", ColorUtils.setAlphaComponent(textPrimary, 178), 8.5f, rTmp.right - dp(10),
                    rTmp.bottom - dp(7), dp(40), Paint.Align.RIGHT);

            // Mini Reaction Pill below incoming bubble
            float rxW = dp(32);
            float rxH = dp(14);
            rTmp2.set(dp(18), dp(74), dp(18) + rxW, dp(74) + rxH);
            int rStyle = custom ? CustomUiConfig.getReactionPillStyle() : CustomUiConfig.REACTION_NATIVE;
            float rxRad = rStyle == CustomUiConfig.REACTION_SQUIRCLE ? dp(4.5f) : rxH * 0.5f;
            paint.setColor(ColorUtils.blendARGB(surface, accent, isDark ? 0.32f : 0.16f));
            canvas.drawRoundRect(rTmp2, rxRad, rxRad, paint);
            if (rStyle != CustomUiConfig.REACTION_NATIVE) {
                CustomUiDrawHelper.drawSurfaceRimOverlay(canvas, rTmp2, rxRad, rStyle == CustomUiConfig.REACTION_OUTLINED ? 2 : 1, accent, isDark, 0.9f);
            }
            icon(canvas, R.drawable.msg_input_like, rTmp2.left + dp(10), rTmp2.centerY(), dp(12), isDark ? 0xFFFF8196 : 0xFFD92E59);
            label(canvas, "1", textPrimary, 9, rTmp2.right - dp(10), rTmp2.centerY(), dp(10), Paint.Align.CENTER);

            // Mini Outgoing Bubble (shows mini voice waveform preview reflecting waveformStyle!)
            rTmp.set(w * 0.36f, dp(94), w - dp(14), dp(132));
            int outColor = isDark ? ColorUtils.blendARGB(surface, accent, 0.55f) : ColorUtils.blendARGB(Color.WHITE, accent, 0.25f);
            paint.setColor(ColorUtils.setAlphaComponent(outColor, outAlpha));
            canvas.drawRoundRect(rTmp, bubRad, bubRad, paint);
            if (custom && (CustomUiConfig.isBubbleGlassRim() || CustomUiConfig.isBubbleShadowGlow())) {
                CustomUiDrawHelper.drawBubbleDecoration(canvas, rTmp, bubRad, CustomUiConfig.getBubbleRimStrength(), true, accent, isDark);
            }
            int wfStyle = custom ? CustomUiConfig.getWaveformStyle() : CustomUiConfig.WAVEFORM_NATIVE;
            float barW = wfStyle == CustomUiConfig.WAVEFORM_PILL_BOLD ? dp(2.7f)
                    : (wfStyle == CustomUiConfig.WAVEFORM_SLIM_NEON ? dp(1.4f) : dp(2.1f));
            int playedCol = (wfStyle == CustomUiConfig.WAVEFORM_ACCENT_GLOW)
                    ? accent : ColorUtils.setAlphaComponent(isDark ? Color.WHITE : textPrimary, 215);
            int restCol = ColorUtils.setAlphaComponent(isDark ? Color.WHITE : textPrimary, 95);
            // Play circle
            paint.setColor(playedCol);
            canvas.drawCircle(rTmp.left + dp(16), rTmp.centerY(), dp(8), paint);
            icon(canvas, R.drawable.ic_play, rTmp.left + dp(16), rTmp.centerY(), dp(11),
                    CustomUiDrawHelper.contrastText(playedCol));
            float wx = rTmp.left + dp(29);
            float stepX = Math.max(dp(4.2f), (rTmp.right - dp(12) - wx) / waveHeights.length);
            for (int k = 0; k < waveHeights.length; k++) {
                float bh = dp(waveHeights[k] * (wfStyle == CustomUiConfig.WAVEFORM_SLIM_NEON ? 1.12f : 0.95f));
                paint.setColor(k < 8 ? playedCol : restCol);
                float bx = wx + k * stepX;
                canvas.drawRoundRect(bx, rTmp.centerY() - bh * 0.5f, bx + barW, rTmp.centerY() + bh * 0.5f, barW * 0.5f, barW * 0.5f, paint);
            }

            // Mini Composer Bar & Send Button
            float compH = dp(36);
            float compTop = h - compH - dp(10);
            float sendW = dp(34);
            rTmp.set(dp(10), compTop, w - sendW - dp(16), compTop + compH);
            float compRad = custom ? Math.min(compH * 0.5f, CustomUiConfig.scaleRadiusPx(CustomUiConfig.getComposerRadiusDp() * 0.72f)) : compH * 0.5f;
            CustomUiDrawHelper.drawGlassCardSurface(canvas, rTmp, compRad, surface,
                    custom ? CustomUiConfig.getComposerOpacityPct() : 76,
                    custom && CustomUiConfig.getComposerStyle() == CustomUiConfig.COMPOSER_OUTLINED_GLASS,
                    false, accent, isDark, CustomUiConfig.ROW_STYLE_FLOATING_GLASS);

            // Side icons (Emoji + Attach)
            if (custom && CustomUiConfig.getComposerSideButtonStyle() != CustomUiConfig.ICON_BTN_BARE) {
                CustomUiDrawHelper.drawIconButtonBackdrop(canvas, rTmp.left + dp(17), rTmp.centerY(), dp(22),
                        CustomUiConfig.getComposerSideButtonStyle(), 12f, accent, isDark, false);
                CustomUiDrawHelper.drawIconButtonBackdrop(canvas, rTmp.right - dp(17), rTmp.centerY(), dp(22),
                        CustomUiConfig.getComposerSideButtonStyle(), 12f, accent, isDark, false);
            }
            int sideColor = ColorUtils.setAlphaComponent(textPrimary, 195);
            icon(canvas, R.drawable.msg_emoji_smiles, rTmp.left + dp(17), rTmp.centerY(), dp(16), sideColor);
            label(canvas, inputLabel, sideColor, 11.5f, rTmp.left + dp(36), rTmp.centerY(), rTmp.width() - dp(72), Paint.Align.LEFT);
            icon(canvas, R.drawable.msg_input_attach2, rTmp.right - dp(17), rTmp.centerY(), dp(16), sideColor);

            // Send Button
            rTmp2.set(w - sendW - dp(10), compTop + dp(1), w - dp(10), compTop + compH - dp(1));
            if (custom) {
                CustomUiDrawHelper.drawStyledActionButton(canvas, rTmp2,
                        CustomUiConfig.getSendButtonShape(), CustomUiConfig.getSendButtonStyle(),
                        Math.min(18f, CustomUiConfig.getComposerRadiusDp() * 0.72f),
                        accent, CustomUiConfig.getComposerOpacityPct(), 1.0f, isDark, false);
            } else {
                paint.setShader(null);
                paint.setColor(Theme.getColor(Theme.key_featuredStickers_addButton));
                canvas.drawOval(rTmp2, paint);
            }
            int sendColor = custom
                    ? CustomUiDrawHelper.resolveActionButtonIconColor(CustomUiConfig.getSendButtonStyle(),
                            CustomUiDrawHelper.contrastText(accent), accent, isDark)
                    : Color.WHITE;
            icon(canvas, R.drawable.msg_send, rTmp2.centerX(), rTmp2.centerY(), dp(20), sendColor);
        }

        private void drawMenuPreview(Canvas canvas, int w, int h, boolean custom, boolean isDark, int accent, int surface, int textPrimary) {
            // Mini Settings Card with 2 rows (Icon Tiles + Switch + Accent Value)
            rTmp.set(dp(12), dp(36), w - dp(12), dp(112));
            float cardRad = custom ? Math.min(dp(20), CustomUiConfig.scaleRadiusPx(16f)) : dp(12);
            CustomUiDrawHelper.drawGlassCardSurface(canvas, rTmp, cardRad, surface, custom ? 68 : 88, false, false, accent, isDark, CustomUiConfig.ROW_STYLE_FLOATING_GLASS);

            int iconTile = custom ? CustomUiConfig.getSettingsIconStyle() : CustomUiConfig.SETTINGS_ICON_NATIVE;
            for (int rIdx = 0; rIdx < 2; rIdx++) {
                float cy = rTmp.top + dp(19) + rIdx * dp(36);
                float icx = rTmp.left + dp(22);
                if (iconTile != CustomUiConfig.SETTINGS_ICON_NATIVE) {
                    int mapped = iconTile == CustomUiConfig.SETTINGS_ICON_CIRCLE ? CustomUiConfig.ICON_BTN_CIRCLE_GLASS
                            : (iconTile == CustomUiConfig.SETTINGS_ICON_SOFT_TINT ? CustomUiConfig.ICON_BTN_SOFT_TINT
                            : CustomUiConfig.ICON_BTN_SQUIRCLE_GLASS);
                    CustomUiDrawHelper.drawIconButtonBackdrop(canvas, icx, cy, dp(24), mapped, 8f, accent, isDark, false);
                }
                int iconColor = iconTile == CustomUiConfig.SETTINGS_ICON_SOFT_TINT
                        ? CustomUiDrawHelper.ensureContrast(accent, surface, 3) : textPrimary;
                icon(canvas, rIdx == 0 ? R.drawable.msg_notifications : R.drawable.msg_palette,
                        icx, cy, dp(16), iconColor);
                label(canvas, rIdx == 0 ? notificationsLabel : themeLabel, textPrimary, 11.5f,
                        icx + dp(19), cy, rTmp.width() - dp(112), Paint.Align.LEFT);

                if (rIdx == 0) {
                    // Mini Switch reflecting switchStyle
                    int swStyle = custom ? CustomUiConfig.getSwitchStyle() : CustomUiConfig.SWITCH_CLASSIC;
                    float swW = dp(28);
                    float swH = swStyle == CustomUiConfig.SWITCH_SLIM ? dp(10) : dp(15);
                    rTmp2.set(rTmp.right - swW - dp(12), cy - swH * 0.5f, rTmp.right - dp(12), cy + swH * 0.5f);
                    if (swStyle == CustomUiConfig.SWITCH_GLOWING) {
                        paint.setColor(ColorUtils.setAlphaComponent(accent, 75));
                        canvas.drawRoundRect(rTmp2.left - dp(2), rTmp2.top - dp(2), rTmp2.right + dp(2), rTmp2.bottom + dp(2), swH, swH, paint);
                    }
                    paint.setColor(accent);
                    canvas.drawRoundRect(rTmp2, swH * 0.5f, swH * 0.5f, paint);
                    paint.setColor(CustomUiDrawHelper.contrastText(accent));
                    canvas.drawCircle(rTmp2.right - swH * 0.5f, cy, swH * 0.38f, paint);
                } else {
                    // Mini Accent Value label
                    label(canvas, themeName, CustomUiDrawHelper.readableText(accent, surface),
                            11, rTmp.right - dp(12), cy, dp(52), Paint.Align.RIGHT);
                }
            }

            // Mini Dialog Action Buttons Row (reflecting alertBtnStyle)
            int alertStyle = custom ? CustomUiConfig.getAlertBtnStyle() : CustomUiConfig.ALERT_BTN_NATIVE;
            float btnTop = dp(120);
            float btnH = dp(24);
            float btnR = custom ? CustomUiConfig.scaleRadiusPx(alertStyle == CustomUiConfig.ALERT_BTN_OUTLINED ? 8f : 12f) : dp(12);
            // Positive button
            rTmp2.set(w - dp(86), btnTop, w - dp(14), btnTop + btnH);
            if (alertStyle == CustomUiConfig.ALERT_BTN_FILLED_PILL) {
                paint.setColor(accent);
                canvas.drawRoundRect(rTmp2, btnR, btnR, paint);
            } else if (alertStyle == CustomUiConfig.ALERT_BTN_OUTLINED) {
                paint.setColor(ColorUtils.setAlphaComponent(accent, 34));
                canvas.drawRoundRect(rTmp2, btnR, btnR, paint);
                strokePaint.setStrokeWidth(dpf2(1.1f));
                strokePaint.setColor(accent);
                canvas.drawRoundRect(rTmp2, btnR, btnR, strokePaint);
            } else if (alertStyle == CustomUiConfig.ALERT_BTN_SOFT_TINT) {
                paint.setColor(ColorUtils.setAlphaComponent(accent, isDark ? 56 : 36));
                canvas.drawRoundRect(rTmp2, btnR, btnR, paint);
            }
            int actionColor = alertStyle == CustomUiConfig.ALERT_BTN_FILLED_PILL
                    ? CustomUiDrawHelper.contrastText(accent) : CustomUiDrawHelper.readableText(accent, surface);
            label(canvas, applyLabel, actionColor, 10.5f, rTmp2.centerX(), rTmp2.centerY(), rTmp2.width() - dp(8), Paint.Align.CENTER);

            // Mini Floating Bulletin Toast at bottom (reflecting bulletinStyle)
            rTmp.set(dp(16), h - dp(36), w - dp(16), h - dp(10));
            paint.setColor(isDark ? 0xDD1A2232 : 0xE6222B3B);
            float bulR = custom ? Math.min(dp(13), CustomUiConfig.scaleRadiusPx(11f)) : dp(10);
            canvas.drawRoundRect(rTmp, bulR, bulR, paint);
            if (custom && CustomUiConfig.getBulletinStyle() != CustomUiConfig.BULLETIN_NATIVE) {
                CustomUiDrawHelper.drawSurfaceRimOverlay(canvas, rTmp, bulR, CustomUiConfig.getBulletinStyle(), accent, true, 0.92f);
            }
            icon(canvas, R.drawable.msg_check_s, rTmp.left + dp(15), rTmp.centerY(), dp(15),
                    CustomUiDrawHelper.ensureContrast(accent, 0xFF222B3B, 3));
            label(canvas, confirmation, Color.WHITE, 10.5f, rTmp.left + dp(28), rTmp.centerY(), rTmp.width() - dp(40), Paint.Align.LEFT);
        }
    }
}
