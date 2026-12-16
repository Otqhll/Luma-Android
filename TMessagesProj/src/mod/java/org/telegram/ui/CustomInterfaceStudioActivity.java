package org.telegram.ui;

import static org.telegram.messenger.AndroidUtilities.dp;
import static org.telegram.messenger.AndroidUtilities.dpf2;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ObjectAnimator;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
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
import android.os.Build;
import android.text.Editable;
import android.text.InputFilter;
import android.text.TextPaint;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.util.SparseArray;
import android.util.SparseIntArray;
import android.util.TypedValue;
import android.view.Gravity;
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
import org.telegram.ui.Components.GlassBlurHelper;
import org.telegram.ui.Components.GlassStylePicker;
import org.telegram.ui.Components.InterfaceModeSelector;
import org.telegram.ui.Components.LayoutHelper;
import org.telegram.ui.Components.LiveProceduralBackdropView;
import org.telegram.ui.Components.LiveWallpaperRenderer;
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
            R.string.CustomStudioPresetStealth, R.string.CustomStudioPresetDaylight
    };

    static String presetName(int preset) {
        return LocaleController.getString(preset >= 0 && preset < PRESET_NAMES.length
                ? PRESET_NAMES[preset] : R.string.CustomStudioManual);
    }

    private int activeCategory = CAT_STYLES;
    private int previewMode = 0; // 0 = Chats, 1 = Chat, 2 = Menu/Settings
    private boolean previewCompareBasic = false;
    private boolean sliderInteracting = false;
    private final StudioEditHistory history = new StudioEditHistory();
    private ActionBarMenuItem moreItem;
    private ActionBarMenuSubItem themeButton;
    private final int[] categoryOffsets = new int[StudioEntry.CATEGORY_TITLES.length];
    private StudioEntry pendingDestination;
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
        if (returningFromWallpaper && controlsContainer != null) {
            returningFromWallpaper = false;
            rebuildControls(controlsContainer.getContext());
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
        finishSliderGesture();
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
                if (headerAccent != accentColor() || headerCustom != CustomUiConfig.isCustomMode()) refreshHeader();
                if (clearPresetSelection != null && CustomUiConfig.getActivePreset() == CustomUiConfig.PRESET_MANUAL) {
                    clearPresetSelection.run();
                    clearPresetSelection = null;
                }
            }
        }
    }

    @Override
    public View createView(Context context) {
        actionBar.setBackButtonImage(R.drawable.ic_ab_back);
        actionBar.setAllowOverlayTitle(true);
        actionBar.setTitle(LocaleController.getString(R.string.CustomStudioTitle));

        ActionBarMenu menu = actionBar.createMenu();
        ActionBarMenuItem search = menu.addItem(MENU_SEARCH, R.drawable.outline_header_search).setIsSearchField(true);
        String searchHint = LocaleController.getString(R.string.CustomStudioSearch);
        search.setContentDescription(searchHint);
        search.setSearchFieldHint(searchHint);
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

        categoryScroll = new HorizontalScrollView(context);
        categoryScroll.setHorizontalScrollBarEnabled(false);
        categoryScroll.setClipToPadding(false);
        categoryScroll.setPadding(dp(12), 0, dp(12), 0);
        LinearLayout catRow = new LinearLayout(context);
        int[] titles = StudioEntry.CATEGORY_TITLES;
        categoryTabs = new TextView[titles.length];
        for (int i = 0; i < titles.length; i++) {
            final int category = i;
            TextView tab = new TextView(context) {
                @Override
                protected void onDraw(Canvas canvas) {
                    super.onDraw(canvas);
                    if (isSelected()) {
                        int previousColor = getPaint().getColor();
                        getPaint().setColor(getCurrentTextColor());
                        canvas.drawRoundRect(dp(10), getHeight() - dp(4), getWidth() - dp(10), getHeight() - dp(1),
                                dp(1.5f), dp(1.5f), getPaint());
                        getPaint().setColor(previousColor);
                    }
                }
            };
            tab.setText(LocaleController.getString(titles[i]));
            tab.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 14);
            tab.setTypeface(AndroidUtilities.bold());
            tab.setGravity(Gravity.CENTER);
            tab.setPadding(dp(11), 0, dp(11), 0);
            tab.setMinWidth(dp(52));
            tab.setOnClickListener(v -> selectCategory(category, null));
            categoryTabs[i] = tab;
            catRow.addView(tab, LayoutHelper.createLinear(LayoutHelper.WRAP_CONTENT, 48));
        }
        categoryScroll.addView(catRow);
        editor.addView(categoryScroll, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));
        revealOnLayout(categoryScroll, categoryTabs[activeCategory]);

        controlsScroll = new ScrollView(context);
        controlsScroll.setVerticalScrollBarEnabled(false);
        controlsContainer = new LinearLayout(context);
        controlsContainer.setOrientation(LinearLayout.VERTICAL);
        controlsContainer.setPadding(dp(12), dp(8), dp(12), dp(24));
        controlsScroll.addView(controlsContainer, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));
        editor.addView(controlsScroll, new LinearLayout.LayoutParams(LayoutHelper.MATCH_PARENT, 0, 1f));

        FrameLayout root = new FrameLayout(context);
        root.setLayoutDirection(LocaleController.isRTL ? View.LAYOUT_DIRECTION_RTL : View.LAYOUT_DIRECTION_LTR);
        root.setBackgroundColor(Theme.getColor(Theme.key_windowBackgroundGray));
        StudioLayout studio = new StudioLayout(context, previewPane, editor);
        root.addView(studio);
        fragmentView = root;
        search.setActionBarMenuItemSearchListener(new ActionBarMenuItem.ActionBarMenuItemSearchListener() {
            private StudioSearchList results;

            @Override
            public void onSearchExpand() {
                results = new StudioSearchList(context, accentColor(), entry -> {
                    actionBar.closeSearchField();
                    selectCategory(entry.category, entry);
                });
                moreItem.setVisibility(View.GONE);
                studio.setVisibility(View.INVISIBLE);
                root.addView(results);
            }

            @Override
            public void onTextChanged(EditText editText) {
                if (results != null) results.search(editText.getText().toString());
            }

            @Override
            public void onSearchPressed(EditText editText) {
                if (results != null) results.submit();
            }

            @Override
            public void onSearchCollapse() {
                if (results != null) root.removeView(results);
                results = null;
                moreItem.setVisibility(View.VISIBLE);
                studio.setVisibility(View.VISIBLE);
                previewView.refreshContent();
            }
        });
        history.record(CustomUiConfig.exportProfileJson());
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
        if (!showsControls()) {
            // Keep a search destination until the user explicitly enables customization.
            controlsScroll.scrollTo(0, 0);
            return;
        }
        StudioEntry entry = pendingDestination;
        pendingDestination = null;
        int category = activeCategory;
        AndroidUtilities.doOnPreDraw(controlsContainer, () -> {
            if (activeCategory != category || !showsControls()) return;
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
            controlsScroll.scrollTo(0, Math.max(0, bounds.top - dp(12)));
            if (AndroidUtilities.isAccessibilityScreenReaderEnabled()) {
                focus.performAccessibilityAction(AccessibilityNodeInfo.ACTION_ACCESSIBILITY_FOCUS, null);
            }
            highlightResult(target);
        });
    }

    private static void highlightResult(View target) {
        if (!SharedConfig.animationsEnabled()) return;
        GradientDrawable mark = new GradientDrawable();
        mark.setCornerRadius(dp(12));
        mark.setColor(accentColor());
        mark.setBounds(0, 0, target.getWidth(), target.getHeight());
        mark.setAlpha(42);
        target.getOverlay().add(mark);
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
        int base = Theme.getColor(Theme.key_windowBackgroundGray);
        int surface = surfaceColor();
        int accent = accentColor();
        int normal = secondaryText(base);
        int selected = CustomUiDrawHelper.readableText(accent, surface);
        for (int i = 0; i < previewTabs.length; i++) {
            TextView tab = previewTabs[i];
            boolean active = previewMode == i;
            tab.setSelected(active);
            tab.setBackground(Theme.createSimpleSelectorRoundRectDrawable(dp(13),
                    active ? surface : Color.TRANSPARENT, Theme.getColor(Theme.key_listSelector), Color.WHITE));
            tab.setTextColor(active ? selected : normal);
        }
        compareButton.setVisibility(CustomUiConfig.isCustomMode() ? View.VISIBLE : View.GONE);
        compareButton.setSelected(previewCompareBasic);
        compareButton.setText(LocaleController.getString(previewCompareBasic
                ? R.string.CustomStudioCompareEnd : R.string.CustomStudioCompare));
        compareButton.setContentDescription(LocaleController.getString(previewCompareBasic
                ? R.string.CustomStudioCompareEnd : R.string.CustomStudioHoldCompare));
        compareButton.setTextColor(CustomUiDrawHelper.readableText(accent, base));
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            compareButton.setTooltipText(compareButton.getContentDescription());
        }
    }

    private void refreshHeader() {
        headerAccent = accentColor();
        headerCustom = CustomUiConfig.isCustomMode();
        if (modeBar != null) modeBar.refresh(headerAccent, surfaceColor());
        updateCategoryTabsVisual();
        updatePreviewTabs();
    }

    private void updateCategoryTabsVisual() {
        if (categoryTabs == null) return;
        int base = Theme.getColor(Theme.key_windowBackgroundGray);
        int active = CustomUiDrawHelper.readableText(accentColor(), base);
        int idle = secondaryText(base);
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
            body.setTextColor(secondaryText(surfaceColor()));
            body.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 13.5f);
            noticeCard.addView(body, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 2, 0, 12));

            TextView enableBtn = createPrimaryActionButton(context, LocaleController.getString(R.string.CustomStudioEnableCustomBtn));
            enableBtn.setOnClickListener(v -> selectMode(context, CustomUiConfig.MODE_CUSTOM));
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

    private void recordStyleChange() {
        if (history.record(CustomUiConfig.exportProfileJson())) updateHistoryActions();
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

    private void moveInHistory(Context context, boolean redo) {
        if (sliderInteracting || !history.move(redo, CustomUiConfig::importProfileJson)) return;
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
        int fill = Theme.getColor(Theme.key_windowBackgroundGray);
        button.setColorFilter(CustomUiDrawHelper.readableText(accentColor(), fill), PorterDuff.Mode.SRC_IN);
        button.setBackground(Theme.createSimpleSelectorRoundRectDrawable(dp(14), fill,
                Theme.getColor(Theme.key_listSelector), Color.WHITE));
        button.setContentDescription(LocaleController.getString(redo
                ? R.string.CustomStudioRedoStyle : R.string.CustomStudioUndoStyle));
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) button.setTooltipText(button.getContentDescription());
        button.setOnClickListener(v -> {
            CustomUiDrawHelper.performHaptic(v, false);
            moveInHistory(context, redo);
        });
        LinearLayout.LayoutParams params = LayoutHelper.createLinear(48, 48);
        params.setMarginStart(dp(6));
        button.setLayoutParams(params);
        return button;
    }

    // ---- CATEGORY 0: GLOBAL STYLES & PRESETS ----
    private void buildStylesCategory(Context context) {
        LinearLayout presetsCard = createSectionCard(context, StudioEntry.PRESETS);
        String[] presetNames = new String[PRESET_NAMES.length];
        for (int i = 0; i < presetNames.length; i++) presetNames[i] = presetName(i);
        presetsCard.addView(createVisualPresetGallery(context, presetNames, CustomUiConfig.getActivePreset(), idx -> {
            CustomUiConfig.applyPreset(idx);
            refreshHeader();
            rebuildControls(context);
        }));

        LinearLayout rndRow = new LinearLayout(context);
        rndRow.setOrientation(LinearLayout.HORIZONTAL);
        rndRow.setGravity(Gravity.CENTER_VERTICAL);
        TextView rndBtn = createPrimaryActionButton(context, StudioEntry.RANDOMIZE_BTN);
        rndBtn.setOnClickListener(v -> {
            CustomUiDrawHelper.performHaptic(v, true);
            CustomUiConfig.applyRandomHarmonicStyle();
            refreshHeader();
            rebuildControls(context);
        });
        rndRow.addView(rndBtn, new LinearLayout.LayoutParams(0, LayoutHelper.WRAP_CONTENT, 1f));
        undoButton = historyButton(context, false);
        redoButton = historyButton(context, true);
        rndRow.addView(undoButton);
        rndRow.addView(redoButton);
        updateHistoryActions();
        presetsCard.addView(rndRow, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 10, 0, 0));
        controlsContainer.addView(presetsCard, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 0, 0, 10));

        LinearLayout slotsCard = createSectionCard(context, StudioEntry.PROFILES);
        for (int i = 0; i < CustomUiConfig.USER_SLOT_COUNT; i++) {
            slotsCard.addView(createSlotRow(context, i), LayoutHelper.createLinear(
                    LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, i == 0 ? 0 : 6, 0, 0));
        }
        controlsContainer.addView(slotsCard, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 0, 0, 10));

        // Accent color swatches
        LinearLayout accentCard = createSectionCard(context, StudioEntry.ACCENT);
        accentCard.addView(createAccentSwatchRow(context));
        controlsContainer.addView(accentCard, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 0, 0, 10));

        // Global geometry & micro-interactions
        LinearLayout microCard = createSectionCard(context, StudioEntry.EFFECTS);
        microCard.addView(createSliderRow(context, StudioEntry.CORNER_SCALE,
                60, 140, 5, CustomUiConfig.getCornerScalePct(), "%",
                CustomUiConfig::setCornerScalePct));

        microCard.addView(createSliderRow(context, StudioEntry.ANIM_SPEED,
                50, 150, 10, CustomUiConfig.getUiAnimSpeedPct(), "%",
                CustomUiConfig::setUiAnimSpeedPct));

        String[] bounceLabels = {
                LocaleController.getString(R.string.ControlCenterOff),
                LocaleController.getString(R.string.CustomStudioBounceSubtle),
                LocaleController.getString(R.string.CustomStudioBounceSnappy),
                LocaleController.getString(R.string.CustomStudioBounceElastic)
        };
        microCard.addView(createSubLabel(context, StudioEntry.PRESS_BOUNCE));
        microCard.addView(createChipSelector(context, bounceLabels, CustomUiConfig.getPressBounceLevel(),
                CustomUiConfig::setPressBounceLevel));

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
        microCard.addView(createSubLabel(context, StudioEntry.HAPTICS));
        microCard.addView(createChipSelector(context, hapticLabels, CustomUiConfig.getHapticLevel(),
                CustomUiConfig::setHapticLevel));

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
        LinearLayout row = new LinearLayout(context);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setMinimumHeight(dp(52));
        row.setPadding(dp(12), dp(8), dp(12), dp(8));
        row.setBackground(Theme.createSimpleSelectorRoundRectDrawable(dp(13), fill, Theme.getColor(Theme.key_listSelector), Color.WHITE));

        TextView marker = new TextView(context);
        marker.setGravity(Gravity.CENTER);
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
            marker.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 14);
            marker.setTextColor(CustomUiDrawHelper.contrastText(color));
        }
        row.addView(marker, LayoutHelper.createLinear(32, 32));
        LinearLayout labels = new LinearLayout(context);
        labels.setOrientation(LinearLayout.VERTICAL);
        labels.setPadding(dp(10), 0, dp(10), 0);
        TextView name = new TextView(context);
        name.setText(title);
        name.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 14);
        name.setTypeface(AndroidUtilities.bold());
        name.setTextColor(CustomUiDrawHelper.readableText(Theme.getColor(Theme.key_windowBackgroundWhiteBlackText), fill));
        labels.addView(name);
        TextView detail = new TextView(context);
        detail.setText(saved == null ? LocaleController.getString(R.string.CustomStudioSlotSave)
                : presetName(saved.preset) + " · " + (saved.accent == 0
                        ? LocaleController.getString(R.string.CustomStudioThemeAccent) : CustomUiConfig.formatAccentHex(color)));
        detail.setTextColor(secondaryText(fill));
        detail.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 12.5f);
        labels.addView(detail);
        row.addView(labels, new LinearLayout.LayoutParams(0, LayoutHelper.WRAP_CONTENT, 1f));
        ImageView arrow = new ImageView(context);
        arrow.setImageResource(saved == null ? R.drawable.msg_arrowright : R.drawable.ic_ab_other);
        arrow.setColorFilter(secondaryText(fill), PorterDuff.Mode.SRC_IN);
        if (LocaleController.isRTL) arrow.setScaleX(-1);
        row.addView(arrow, LayoutHelper.createLinear(20, 20));
        row.setFocusable(true);
        row.setOnClickListener(v -> {
            CustomUiDrawHelper.performHaptic(v, false);
            if (saved == null) {
                editSlotName(context, index, null);
            } else {
                showUserSlotDialog(context, index, saved);
            }
        });
        return row;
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
        showDialog(new AlertDialog.Builder(context)
                .setTitle(LocaleController.getString(saved == null ? R.string.CustomStudioSlotSave : R.string.Rename))
                .setView(box)
                .setNegativeButton(LocaleController.getString(R.string.Cancel), null)
                .setPositiveButton(LocaleController.getString(R.string.Save), (d, w) -> {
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
        showDialog(new AlertDialog.Builder(context)
                .setTitle(title)
                .setItems(items, (dialog, which) -> {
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
                        showDialog(new AlertDialog.Builder(context)
                                .setTitle(items[which])
                                .setMessage(LocaleController.formatString(clear ? R.string.CustomStudioSlotDeletePrompt
                                        : R.string.CustomStudioSlotReplacePrompt, title))
                                .setNegativeButton(LocaleController.getString(R.string.Cancel), null)
                                .setPositiveButton(LocaleController.getString(clear ? R.string.Delete : R.string.Replace), (d, w) -> {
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
        input.setText(MainScreenBackground.getCustomClientTitleRaw());
        input.setTextColor(Theme.getColor(Theme.key_dialogTextBlack));
        input.setHintTextColor(Theme.getColor(Theme.key_dialogTextHint));
        input.setSingleLine(true);
        FrameLayout box = new FrameLayout(context);
        box.setPadding(dp(20), dp(8), dp(20), dp(4));
        box.addView(input, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));

        new AlertDialog.Builder(context)
                .setTitle(LocaleController.getString(R.string.CustomStudioClientTitle))
                .setView(box)
                .setNegativeButton(LocaleController.getString(R.string.Cancel), null)
                .setPositiveButton(LocaleController.getString(R.string.OK), (d, w) -> {
                    MainScreenBackground.setClientTitle(input.getText() != null ? input.getText().toString() : "");
                    rebuildControls(context);
                    if (previewView != null) previewView.refreshBackground();
                })
                .show();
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
        swipeCard.addView(createSubLabel(context, StudioEntry.WP_TOUCH_FX));
        swipeCard.addView(createChipSelector(context, touchFxLabels,
                CustomUiConfig.getWallpaperTouchEffectStyle(),
                CustomUiConfig::setWallpaperTouchEffectStyle));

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
        fabCard.addView(createSubLabel(context, StudioEntry.SHAPE));
        fabCard.addView(createChipSelector(context, fabShapes, CustomUiConfig.getFabShape(), CustomUiConfig::setFabShape));

        fabCard.addView(createSubLabel(context, StudioEntry.FAB_STYLE));
        fabCard.addView(createChipSelector(context, btnStyles, CustomUiConfig.getFabStyle(), CustomUiConfig::setFabStyle));

        fabCard.addView(createSliderRow(context, StudioEntry.FAB_SIZE,
                44, 64, 2, CustomUiConfig.getFabSizeDp(), " dp", CustomUiConfig::setFabSizeDp));
        fabCard.addView(createSliderRow(context, StudioEntry.FAB_RADIUS,
                6, 28, 2, CustomUiConfig.getFabCornerRadiusDp(), " dp", CustomUiConfig::setFabCornerRadiusDp));
        fabCard.addView(createSliderRow(context, StudioEntry.FAB_ICON_SCALE,
                75, 125, 5, CustomUiConfig.getFabIconScalePct(), "%", CustomUiConfig::setFabIconScalePct));
        fabCard.addView(createSliderRow(context, StudioEntry.FAB_OPACITY,
                35, 100, 5, CustomUiConfig.getFabGlassAlphaPct(), "%", CustomUiConfig::setFabGlassAlphaPct));
        fabCard.addView(createSliderRow(context, StudioEntry.BORDER_WIDTH,
                0, 25, 1, CustomUiConfig.getFabBorderWidthTenths(), "×0.1", CustomUiConfig::setFabBorderWidthTenths));
        String[] secFabLabels = {
                LocaleController.getString(R.string.CustomStudioSecFabStories),
                LocaleController.getString(R.string.CustomStudioSecFabControl),
                LocaleController.getString(R.string.CustomStudioSecFabStudio),
                LocaleController.getString(R.string.CustomStudioSecFabSaved),
                LocaleController.getString(R.string.CustomStudioSecFabHidden)
        };
        fabCard.addView(createSubLabel(context, StudioEntry.SEC_FAB));
        fabCard.addView(createChipSelector(context, secFabLabels,
                CustomUiConfig.getSecondaryFabAction(), CustomUiConfig::setSecondaryFabAction));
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
        sendCard.addView(createSubLabel(context, StudioEntry.SEND_BTN_SHAPE));
        sendCard.addView(createChipSelector(context, sendShapes, CustomUiConfig.getSendButtonShape(), CustomUiConfig::setSendButtonShape));
        sendCard.addView(createSubLabel(context, StudioEntry.SEND_BTN_STYLE));
        sendCard.addView(createChipSelector(context, btnStyles, CustomUiConfig.getSendButtonStyle(), CustomUiConfig::setSendButtonStyle));
        sendCard.addView(createSubLabel(context, StudioEntry.COMPOSER_SIDE_BTNS));
        sendCard.addView(createChipSelector(context, iconBtnStyles, CustomUiConfig.getComposerSideButtonStyle(), CustomUiConfig::setComposerSideButtonStyle));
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
        extraBtnCard.addView(createSubLabel(context, StudioEntry.SWITCH_STYLE));
        extraBtnCard.addView(createChipSelector(context, swStyles, CustomUiConfig.getSwitchStyle(), idx -> {
            CustomUiConfig.setSwitchStyle(idx);
            rebuildControls(context);
        }));
        extraBtnCard.addView(createSubLabel(context, StudioEntry.INLINE_BTN));
        extraBtnCard.addView(createChipSelector(context, inlineStyles, CustomUiConfig.getInlineButtonStyle(), CustomUiConfig::setInlineButtonStyle));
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
        surfacesCard.addView(createSubLabel(context, StudioEntry.PROFILE_BTN_STYLE));
        surfacesCard.addView(createChipSelector(context, profileBtnStyles, CustomUiConfig.getProfileBtnStyle(), CustomUiConfig::setProfileBtnStyle));
        surfacesCard.addView(createSliderRow(context, StudioEntry.PROFILE_BTN_RADIUS,
                8, 28, 2, CustomUiConfig.getProfileBtnRadiusDp(), " dp", CustomUiConfig::setProfileBtnRadiusDp));
        surfacesCard.addView(createSubLabel(context, StudioEntry.ALERT_BTN_STYLE));
        surfacesCard.addView(createChipSelector(context, alertBtnStyles, CustomUiConfig.getAlertBtnStyle(), CustomUiConfig::setAlertBtnStyle));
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
        surfacesCard.addView(createSubLabel(context, StudioEntry.SETTINGS_ICONS));
        surfacesCard.addView(createChipSelector(context, settingsIconStyles, CustomUiConfig.getSettingsIconStyle(), CustomUiConfig::setSettingsIconStyle));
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
        titleLbl.setTextColor(Theme.getColor(Theme.key_windowBackgroundWhiteBlackText));
        titleLbl.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 14.5f);
        titleRow.addView(titleLbl);
        TextView titleVal = new TextView(context);
        titleVal.setText(MainScreenBackground.getClientTitle());
        titleVal.setTextColor(CustomUiDrawHelper.readableText(accentColor(), surfaceColor()));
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
        hdrCard.addView(createSubLabel(context, StudioEntry.SEARCH_BAR_STYLE));
        hdrCard.addView(createChipSelector(context, searchStyles, CustomUiConfig.getSearchBarStyle(), CustomUiConfig::setSearchBarStyle));

        String[] pinnedBarStyles = {
                LocaleController.getString(R.string.CustomStudioHeaderNative),
                LocaleController.getString(R.string.CustomStudioInlineGlass),
                LocaleController.getString(R.string.CustomStudioBtnOutlined),
                LocaleController.getString(R.string.CustomStudioShapePill)
        };
        hdrCard.addView(createSubLabel(context, StudioEntry.PINNED_BAR_STYLE));
        hdrCard.addView(createChipSelector(context, pinnedBarStyles, CustomUiConfig.getPinnedBarStyle(), CustomUiConfig::setPinnedBarStyle));

        String[] bulletinStyles = {
                LocaleController.getString(R.string.CustomStudioHeaderNative),
                LocaleController.getString(R.string.CustomStudioInlineGlass),
                LocaleController.getString(R.string.CustomStudioBtnOutlined),
                LocaleController.getString(R.string.CustomStudioIconSoftTint)
        };
        hdrCard.addView(createSubLabel(context, StudioEntry.BULLETIN_STYLE));
        hdrCard.addView(createChipSelector(context, bulletinStyles, CustomUiConfig.getBulletinStyle(), CustomUiConfig::setBulletinStyle));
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
        dockCard.addView(createSubLabel(context, StudioEntry.DOCK_STYLE));
        dockCard.addView(createChipSelector(context, dockStyles, CustomUiConfig.getDockStyle(), CustomUiConfig::setDockStyle));

        dockCard.addView(createSubLabel(context, StudioEntry.DOCK_INDICATOR));
        dockCard.addView(createChipSelector(context, indStyles, CustomUiConfig.getDockIndicatorStyle(), CustomUiConfig::setDockIndicatorStyle));

        dockCard.addView(createSubLabel(context, StudioEntry.DOCK_LABELS));
        dockCard.addView(createChipSelector(context, labelModes, CustomUiConfig.getDockLabelMode(), CustomUiConfig::setDockLabelMode));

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
                MainScreenBackground.isAutoHideBarsEnabled(), MainScreenBackground::setAutoHideBarsEnabled));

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
        rowsCard.addView(createSubLabel(context, StudioEntry.ROW_DIVIDERS));
        rowsCard.addView(createChipSelector(context, divModes, CustomUiConfig.getChatRowDividerMode(), CustomUiConfig::setChatRowDividerMode));

        String[] densityLabels = {
                LocaleController.getString(R.string.CustomStudioDensityCompact),
                LocaleController.getString(R.string.CustomStudioDensityStandard),
                LocaleController.getString(R.string.CustomStudioDensitySpacious)
        };
        rowsCard.addView(createSubLabel(context, StudioEntry.ROW_DENSITY));
        rowsCard.addView(createChipSelector(context, densityLabels, CustomUiConfig.getChatRowDensity(), CustomUiConfig::setChatRowDensity));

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
        avCard.addView(createSubLabel(context, StudioEntry.AVATAR_SHAPE));
        avCard.addView(createChipSelector(context, avatarShapes, CustomUiConfig.getChatAvatarShape(), CustomUiConfig::setChatAvatarShape));
        avCard.addView(createToggleRow(context, StudioEntry.AVATAR_RING, null,
                CustomUiConfig.isChatAvatarRing(), CustomUiConfig::setChatAvatarRing));

        String[] onlineDotStyles = {
                LocaleController.getString(R.string.CustomStudioHeaderNative),
                LocaleController.getString(R.string.CustomStudioOnlineGlow),
                LocaleController.getString(R.string.CustomStudioOnlineAccent),
                LocaleController.getString(R.string.CustomStudioSecFabHidden)
        };
        avCard.addView(createSubLabel(context, StudioEntry.ONLINE_DOT_STYLE));
        avCard.addView(createChipSelector(context, onlineDotStyles, CustomUiConfig.getOnlineDotStyle(), CustomUiConfig::setOnlineDotStyle));
        avCard.addView(createSubLabel(context, StudioEntry.UNREAD_BADGE_STYLE));
        avCard.addView(createChipSelector(context, badgeStyles, CustomUiConfig.getUnreadBadgeStyle(), CustomUiConfig::setUnreadBadgeStyle));
        avCard.addView(createSliderRow(context, StudioEntry.BADGE_RADIUS,
                4, 14, 1, CustomUiConfig.getUnreadBadgeRadiusDp(), " dp", CustomUiConfig::setUnreadBadgeRadiusDp));
        controlsContainer.addView(avCard, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 0, 0, 10));

        // 3D Folder Carousel
        LinearLayout fldCard = createSectionCard(context, StudioEntry.FOLDERS);
        fldCard.addView(createToggleRow(context, StudioEntry.MAIN_BG_FOLDER_CAROUSEL, null,
                MainScreenBackground.isFolderCarouselEnabled(), MainScreenBackground::setFolderCarouselEnabled));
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
                4, 26, 1, CustomUiConfig.getBubbleRadiusDp(), " dp", CustomUiConfig::setBubbleRadiusDp));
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
        pillsCard.addView(createSubLabel(context, StudioEntry.REACTION_PILL_STYLE));
        pillsCard.addView(createChipSelector(context, reactionStyles, CustomUiConfig.getReactionPillStyle(), CustomUiConfig::setReactionPillStyle));
        pillsCard.addView(createSubLabel(context, StudioEntry.SERVICE_PILL_STYLE));
        pillsCard.addView(createChipSelector(context, serviceStyles, CustomUiConfig.getServicePillStyle(), CustomUiConfig::setServicePillStyle));

        String[] waveformStyles = {
                LocaleController.getString(R.string.CustomStudioHeaderNative),
                LocaleController.getString(R.string.CustomStudioWaveBold),
                LocaleController.getString(R.string.CustomStudioWaveSlim),
                LocaleController.getString(R.string.CustomStudioWaveAccent)
        };
        pillsCard.addView(createSubLabel(context, StudioEntry.WAVEFORM_STYLE));
        pillsCard.addView(createChipSelector(context, waveformStyles, CustomUiConfig.getWaveformStyle(), CustomUiConfig::setWaveformStyle));

        String[] replyBarStyles = {
                LocaleController.getString(R.string.CustomStudioHeaderNative),
                LocaleController.getString(R.string.CustomStudioReplyBold),
                LocaleController.getString(R.string.CustomStudioReplyGlow),
                LocaleController.getString(R.string.CustomStudioReplyGlass)
        };
        pillsCard.addView(createSubLabel(context, StudioEntry.REPLY_BAR_STYLE));
        pillsCard.addView(createChipSelector(context, replyBarStyles, CustomUiConfig.getReplyBarStyle(), CustomUiConfig::setReplyBarStyle));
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
        bg.setColor(Theme.getColor(Theme.key_windowBackgroundWhite));
        bg.setCornerRadius(dp(18));
        card.setBackground(bg);

        TextView header = new TextView(context);
        header.setText(title);
        header.setTextColor(Theme.getColor(Theme.key_windowBackgroundWhiteBlackText));
        header.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 16);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) header.setAccessibilityHeading(true);
        header.setTypeface(AndroidUtilities.bold());
        card.addView(header, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 0, 0, 8));
        return card;
    }

    private TextView createSubLabel(Context context, StudioEntry entry) {
        TextView tv = new TextView(context);
        tv.setTag(entry);
        tv.setText(entry.title());
        tv.setTextColor(secondaryText(surfaceColor()));
        tv.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 13.5f);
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
        int fill = CustomUiDrawHelper.actionColor(accentColor(), surfaceColor());
        int textColor = CustomUiDrawHelper.contrastText(fill);
        btn.setTextColor(textColor);
        btn.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 14.5f);
        btn.setTypeface(AndroidUtilities.bold());
        btn.setGravity(Gravity.CENTER);
        btn.setMinHeight(dp(48));
        btn.setPadding(dp(10), dp(8), dp(10), dp(8));
        btn.setBackground(Theme.createSimpleSelectorRoundRectDrawable(dp(14),
                fill, ColorUtils.setAlphaComponent(textColor, 36), Color.WHITE));
        return btn;
    }

    private interface IntConsumer {
        void accept(int value);
    }

    private interface BoolConsumer {
        void accept(boolean value);
    }

    private View createChipSelector(Context context, String[] labels, int selectedIdx, IntConsumer onSelected) {
        HorizontalScrollView scroll = new HorizontalScrollView(context);
        scroll.setHorizontalScrollBarEnabled(false);
        LinearLayout row = new LinearLayout(context);
        row.setOrientation(LinearLayout.HORIZONTAL);
        TextView[] chips = new TextView[labels.length];
        final int[] cur = {selectedIdx};

        Runnable refresh = () -> {
            int accent = accentColor();
            int fill = ColorUtils.blendARGB(surfaceColor(), accent, Theme.isCurrentThemeDark() ? 0.20f : 0.13f);
            int idleBg = Theme.getColor(Theme.key_windowBackgroundGray);
            int idleTxt = Theme.getColor(Theme.key_windowBackgroundWhiteBlackText);
            for (int i = 0; i < chips.length; i++) {
                boolean active = i == cur[0];
                GradientDrawable bg = new GradientDrawable();
                bg.setCornerRadius(dp(12));
                chips[i].setSelected(active);
                if (active) {
                    bg.setColor(fill);
                    bg.setStroke(dp(1), CustomUiDrawHelper.ensureContrast(accent, fill, 3));
                    chips[i].setTextColor(CustomUiDrawHelper.readableText(accent, fill));
                } else {
                    bg.setColor(idleBg);
                    chips[i].setTextColor(idleTxt);
                }
                chips[i].setBackground(bg);
            }
        };

        for (int i = 0; i < labels.length; i++) {
            final int idx = i;
            TextView chip = new TextView(context);
            chip.setText(labels[i]);
            chip.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 13f);
            chip.setTypeface(AndroidUtilities.bold());
            chip.setPadding(dp(13), dp(8), dp(13), dp(8));
            chip.setMinHeight(dp(48));
            chip.setMinWidth(dp(48));
            chip.setGravity(Gravity.CENTER);
            chip.setOnClickListener(v -> {
                revealSelection(scroll, v, true);
                if (cur[0] == idx) return;
                cur[0] = idx;
                CustomUiDrawHelper.performHaptic(v, false);
                refresh.run();
                onSelected.accept(idx);
                if (previewView != null) {
                    previewView.refreshContent();
                }
            });
            chips[i] = chip;
            LinearLayout.LayoutParams lp = LayoutHelper.createLinear(LayoutHelper.WRAP_CONTENT, LayoutHelper.WRAP_CONTENT, 0, 2, 0, 2);
            if (i > 0) lp.setMarginStart(dp(6));
            row.addView(chip, lp);
        }
        refresh.run();
        scroll.addView(row);
        if (selectedIdx >= 0 && selectedIdx < chips.length) revealOnLayout(scroll, chips[selectedIdx]);
        return scroll;
    }

    private View createAccentSwatchRow(Context context) {
        HorizontalScrollView scroll = new HorizontalScrollView(context);
        scroll.setHorizontalScrollBarEnabled(false);
        LinearLayout row = new LinearLayout(context);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setPadding(0, dp(4), 0, dp(4));

        int curOverride = CustomUiConfig.getAccentOverride();
        boolean matchedPresetSwatch = false;
        for (int i = 0; i < CustomUiConfig.ACCENT_SWATCHES.length; i++) {
            final int colorVal = CustomUiConfig.ACCENT_SWATCHES[i];
            if (colorVal == curOverride) {
                matchedPresetSwatch = true;
            }
            final int idx = i;
            FrameLayout holder = new FrameLayout(context);
            View dot = new View(context);
            holder.addView(dot, LayoutHelper.createFrame(32, 32, Gravity.CENTER));
            holder.setContentDescription(LocaleController.getString(colorVal == 0
                    ? R.string.CustomStudioThemeAccent : R.string.CustomStudioAccentHeader)
                    + (colorVal == 0 ? "" : " " + CustomUiConfig.formatAccentHex(colorVal)));
            holder.setFocusable(true);
            holder.setSelected(colorVal == curOverride);
            if (holder.isSelected()) revealOnLayout(scroll, holder);
            holder.setOnClickListener(v -> {
                CustomUiDrawHelper.performHaptic(v, false);
                CustomUiConfig.setAccentOverride(colorVal);
                refreshHeader();
                rebuildControls(context);
            });
            styleSwatch(holder, dot, colorVal, colorVal == curOverride);
            row.addView(holder, LayoutHelper.createLinear(42, 42, idx == 0 ? 0 : 6, 0, 0, 0));
        }

        // Custom HEX Color Swatch Button (#RRGGBB)
        boolean customHexActive = curOverride != 0 && !matchedPresetSwatch;
        FrameLayout hexHolder = new FrameLayout(context);
        TextView hexBtn = new TextView(context);
        hexBtn.setText("#");
        hexBtn.setGravity(Gravity.CENTER);
        hexBtn.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 14f);
        hexBtn.setTypeface(AndroidUtilities.bold());
        hexBtn.setTextColor(customHexActive ? CustomUiDrawHelper.contrastText(curOverride)
                : Theme.getColor(Theme.key_windowBackgroundWhiteBlackText));
        hexHolder.setContentDescription(LocaleController.getString(R.string.CustomStudioHexAccentTitle));
        hexHolder.setFocusable(true);
        hexHolder.setSelected(customHexActive);
        if (customHexActive) revealOnLayout(scroll, hexHolder);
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
        hexHolder.setBackground(hexRing);
        hexHolder.setOnClickListener(v -> {
            CustomUiDrawHelper.performHaptic(v, false);
            showCustomHexColorDialog(context);
        });
        row.addView(hexHolder, LayoutHelper.createLinear(42, 42, 6, 0, 0, 0));

        scroll.addView(row);
        return scroll;
    }

    private void showCustomHexColorDialog(Context context) {
        LinearLayout box = new LinearLayout(context);
        box.setOrientation(LinearLayout.HORIZONTAL);
        box.setGravity(Gravity.CENTER_VERTICAL);
        box.setPadding(dp(20), dp(12), dp(20), dp(6));

        View colorPreview = new View(context);
        int initColor = CustomUiConfig.getAccentOverride() != 0
                ? CustomUiConfig.getAccentOverride()
                : Theme.getColor(Theme.key_featuredStickers_addButton);
        GradientDrawable previewBg = new GradientDrawable();
        previewBg.setShape(GradientDrawable.OVAL);
        previewBg.setColor(initColor);
        previewBg.setStroke(dp(1.5f), ColorUtils.setAlphaComponent(Theme.getColor(Theme.key_divider), 130));
        colorPreview.setBackground(previewBg);
        box.addView(colorPreview, LayoutHelper.createLinear(38, 38, 0, 0, 12, 0));

        EditText input = new EditText(context);
        input.setHint("#3B82F6");
        input.setText(CustomUiConfig.formatAccentHex(initColor));
        input.setTextColor(Theme.getColor(Theme.key_dialogTextBlack));
        input.setHintTextColor(Theme.getColor(Theme.key_dialogTextHint));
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
        box.addView(input, new LinearLayout.LayoutParams(0, LayoutHelper.WRAP_CONTENT, 1f));

        input.selectAll();
        AlertDialog dialog = new AlertDialog.Builder(context)
                .setTitle(LocaleController.getString(R.string.CustomStudioHexAccentTitle))
                .setView(box)
                .setNegativeButton(LocaleController.getString(R.string.Cancel), (d, w) -> d.dismiss())
                .setPositiveButton(LocaleController.getString(R.string.OK), (d, w) -> {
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
        showDialog(dialog);
    }

    private View createVisualPresetGallery(Context context, String[] names, int activePreset, IntConsumer onSelected) {
        View[] art = new View[names.length];
        for (int i = 0; i < art.length; i++) art[i] = new PresetMiniCardView(context, i);
        return choices(context, names, art, activePreset, onSelected);
    }

    private View choices(Context context, String[] names, View[] artwork, int selected, IntConsumer onSelected) {
        HorizontalScrollView scroll = new HorizontalScrollView(context);
        scroll.setHorizontalScrollBarEnabled(false);
        LinearLayout row = new LinearLayout(context);
        scroll.addView(row);

        int surface = surfaceColor();
        int fill = CustomUiDrawHelper.actionColor(accentColor(), surface);
        int ink = CustomUiDrawHelper.readableText(accentColor(), surface);
        int normal = Theme.getColor(Theme.key_windowBackgroundWhiteBlackText);
        for (int i = 0; i < names.length; i++) {
            final int index = i;
            boolean current = i == selected;
            LinearLayout option = new LinearLayout(context) {
                @Override
                public void setPressed(boolean pressed) {
                    super.setPressed(pressed);
                    CustomUiDrawHelper.applyPressBounce(this, pressed);
                }
            };
            option.setOrientation(LinearLayout.VERTICAL);
            option.setContentDescription(names[i]);
            option.setSelected(current);
            option.setFocusable(true);
            option.setOnClickListener(v -> {
                CustomUiDrawHelper.performHaptic(v, false);
                onSelected.accept(index);
            });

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
            caption.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 12.5f);
            caption.setTextColor(current ? ink : normal);
            caption.setTypeface(AndroidUtilities.bold());
            caption.setGravity(Gravity.CENTER_HORIZONTAL);
            caption.setMaxLines(2);
            caption.setEllipsize(TextUtils.TruncateAt.END);
            option.addView(caption, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 3, 0, 2));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(110), LayoutHelper.WRAP_CONTENT);
            if (i > 0) lp.setMarginStart(dp(6));
            row.addView(option, lp);
            if (current) {
                ImageView check = new ImageView(context);
                GradientDrawable border = new GradientDrawable();
                border.setColor(Color.TRANSPARENT);
                border.setCornerRadius(dp(16));
                border.setStroke(dp(2), fill);
                frame.setBackground(border);
                check.setImageResource(R.drawable.msg_check_s);
                check.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
                check.setColorFilter(CustomUiDrawHelper.contrastText(fill), PorterDuff.Mode.SRC_IN);
                check.setBackground(Theme.createRoundRectDrawable(dp(10), fill));
                frame.addView(check, LayoutHelper.createFrame(19, 19, Gravity.END | Gravity.TOP, 4, 4, 4, 0));
                revealOnLayout(scroll, option);
                clearPresetSelection = () -> {
                    option.setSelected(false);
                    caption.setTextColor(normal);
                    frame.setBackground(null);
                    check.setVisibility(View.GONE);
                };
            }
        }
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
            tick.setImageResource(R.drawable.msg_check_s);
            tick.setColorFilter(CustomUiDrawHelper.contrastText(displayColor), PorterDuff.Mode.SRC_IN);
            holder.addView(tick, LayoutHelper.createFrame(20, 20, Gravity.CENTER));
        } else {
            ring.setStroke(dp(1), ColorUtils.setAlphaComponent(Theme.getColor(Theme.key_divider), 90));
        }
        holder.setBackground(ring);

        GradientDrawable fill = new GradientDrawable();
        fill.setShape(GradientDrawable.OVAL);
        fill.setColor(displayColor);
        if (colorVal == 0) {
            fill.setStroke(dp(2), Color.WHITE);
        }
        dot.setBackground(fill);
    }

    private View createSliderRow(Context context, StudioEntry entry, int min, int max, int step, int current, String unit, IntConsumer onChanged) {
        String label = entry.title();
        LinearLayout wrap = new LinearLayout(context);
        wrap.setOrientation(LinearLayout.VERTICAL);
        wrap.setPadding(0, dp(8), 0, dp(2));

        LinearLayout hdr = new LinearLayout(context);
        hdr.setOrientation(LinearLayout.HORIZONTAL);
        TextView lbl = new TextView(context);
        lbl.setText(label);
        lbl.setTextColor(Theme.getColor(Theme.key_windowBackgroundWhiteBlackText));
        lbl.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 14f);
        hdr.addView(lbl, new LinearLayout.LayoutParams(0, LayoutHelper.WRAP_CONTENT, 1f));

        TextView valText = new TextView(context);
        valText.setText(current + unit);
        valText.setTextColor(CustomUiDrawHelper.readableText(accentColor(), surfaceColor()));
        valText.setPaddingRelative(dp(8), 0, 0, 0);
        valText.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 13.5f);
        valText.setTypeface(AndroidUtilities.bold());
        valText.setGravity(Gravity.END);
        valText.setSingleLine();
        // Keep the label width stable while the value changes from one to three digits.
        int valueWidth = (int) Math.ceil(valText.getPaint().measureText(max + unit)) + dp(12);
        hdr.addView(valText, new LinearLayout.LayoutParams(valueWidth, LayoutHelper.WRAP_CONTENT));
        hdr.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
        wrap.addView(hdr, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 0, 0, 4));

        GlassBlurHelper.GlassSteppedSlider slider = new GlassBlurHelper.GlassSteppedSlider(context, min, max, step, current, val -> {
            valText.setText(val + unit);
            onChanged.accept(val);
        }) {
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
        slider.setAccentColor(accentColor());
        slider.setOnTouchStateListener(dragging -> {
            if (dragging) sliderInteracting = true;
            else finishSliderGesture();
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
        LinearLayout row = new LinearLayout(context);
        row.setTag(entry);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(0, dp(10), 0, dp(10));
        row.setMinimumHeight(dp(52));
        row.setBackground(Theme.createSelectorDrawable(Theme.getColor(Theme.key_listSelector), Theme.RIPPLE_MASK_ALL));

        LinearLayout textCol = new LinearLayout(context);
        textCol.setOrientation(LinearLayout.VERTICAL);
        TextView tv = new TextView(context);
        tv.setText(title);
        tv.setTextColor(Theme.getColor(Theme.key_windowBackgroundWhiteBlackText));
        tv.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 14.5f);
        textCol.addView(tv);

        if (!TextUtils.isEmpty(subtitle)) {
            TextView sub = new TextView(context);
            sub.setText(subtitle);
            sub.setTextColor(secondaryText(surfaceColor()));
            sub.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 13);
            textCol.addView(sub, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 2, 0, 0));
        }
        row.addView(textCol, new LinearLayout.LayoutParams(0, LayoutHelper.WRAP_CONTENT, 1f));

        Switch sw = new Switch(context);
        sw.setColors(Theme.key_switchTrack, Theme.key_switchTrackChecked,
                Theme.key_windowBackgroundWhite, Theme.key_windowBackgroundWhite);
        sw.setChecked(initial, false);
        sw.setClickable(false);
        sw.setFocusable(false);
        sw.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(dp(37), dp(20));
        params.setMarginStart(dp(12));
        row.addView(sw, params);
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
        String json = CustomUiConfig.exportProfileJson();
        try {
            ClipboardManager cm = (ClipboardManager) context.getSystemService(Context.CLIPBOARD_SERVICE);
            if (cm != null) {
                cm.setPrimaryClip(ClipData.newPlainText("ForkCustomUI", json));
                Toast.makeText(context, LocaleController.getString(R.string.CustomStudioExportedToast), Toast.LENGTH_SHORT).show();
            }
        } catch (Throwable ignored) {
        }
    }

    private void showImportProfileDialog(Context context) {
        EditText input = new EditText(context);
        input.setHint("{...}");
        input.setTextColor(Theme.getColor(Theme.key_dialogTextBlack));
        input.setHintTextColor(Theme.getColor(Theme.key_dialogTextHint));
        input.setSingleLine(false);
        input.setMaxLines(6);
        FrameLayout box = new FrameLayout(context);
        box.setPadding(dp(20), dp(8), dp(20), dp(4));
        box.addView(input, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));

        AlertDialog dialog = new AlertDialog.Builder(context)
                .setTitle(LocaleController.getString(R.string.CustomStudioImport))
                .setView(box)
                .setNegativeButton(LocaleController.getString(R.string.Cancel), (d, w) -> d.dismiss())
                .setPositiveButton(LocaleController.getString(R.string.OK), (d, w) -> {
                    if (!CustomUiConfig.importProfileJson(input.getText().toString())) {
                        input.setError(LocaleController.getString(R.string.CustomStudioImportErrorToast));
                        return;
                    }
                    d.dismiss();
                    pendingDestination = null;
                    refreshHeader();
                    rebuildControls(context);
                    Toast.makeText(context, LocaleController.getString(R.string.CustomStudioImportedToast), Toast.LENGTH_SHORT).show();
                }).create();
        dialog.setDismissDialogByButtons(false);
        showDialog(dialog);
    }

    private void confirmResetDefaults(Context context) {
        new AlertDialog.Builder(context)
                .setTitle(LocaleController.getString(R.string.CustomStudioReset))
                .setMessage(LocaleController.getString(R.string.CustomStudioResetConfirm))
                .setNegativeButton(LocaleController.getString(R.string.Cancel), null)
                .setPositiveButton(LocaleController.getString(R.string.Reset), (d, w) -> {
                    pendingDestination = null;
                    CustomUiConfig.resetCustomDefaults();
                    refreshHeader();
                    rebuildControls(context);
                })
                .show();
    }

    // ---- LIVE INTERACTIVE SWIPE-REACTIVE MINI PREVIEW STAGE ----

    private class StudioLivePreviewView extends FrameLayout {
        private final LiveWallpaperRenderer liveRenderer = new LiveWallpaperRenderer();
        private final LiveProceduralBackdropView liveBackground;
        private final View previewContent;
        private final ChatUnreadBadge unreadBadge = new ChatUnreadBadge();
        private boolean animating;
        private float sceneScale = 1f;
        private int previewActiveTab = 0;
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
                LocaleController.getString(R.string.MainTabsCalls), LocaleController.getString(R.string.Settings)
        };
        private final int[] dockIcons = {R.drawable.msg_discussion, R.drawable.msg_contacts, R.drawable.msg_calls, R.drawable.msg_settings};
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
            source = chat && (!CustomUiConfig.isWallpaperSyncToChats() || !MainScreenBackground.isProceduralLive(selected))
                    ? MainScreenBackground.SOURCE_NONE : selected;
            blur = chat ? ChatGlassStyle.getBlurStep() : pendingBlur >= 0 ? pendingBlur : MainScreenBackground.getBlurStep();
            style = chat ? ChatGlassStyle.getStyle() : MainScreenBackground.getStyle();
            transparency = pendingTransparency >= 0 ? pendingTransparency : MainScreenBackground.getTransparencyStep();
            zoom = MainScreenBackground.isZoom();
            title = MainScreenBackground.getClientTitle();
            boolean live = MainScreenBackground.isProceduralLive(source);
            liveBackground.setVisibility(live ? VISIBLE : GONE);
            if (live) liveBackground.setConfig(source, blur, zoom, false);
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
            if (source != MainScreenBackground.SOURCE_PRESET_MOUNTAINS || !isAttachedToWindow()
                    || getWidth() <= 0 || getHeight() <= 0) {
                clearLandscape();
                return;
            }
            if (landscape == null) landscape = new LandscapePreview();
            landscape.render(blur, style, zoom);
        }

        // Reuse a single crop for all slider steps at this size. Only globalQueue accesses the original.
        private final class LandscapePreview {
            private final float ratio = Math.min(1f, 900f / Math.max(getWidth(), getHeight()));
            private final int width = Math.max(2, Math.round(getWidth() * ratio));
            private final int height = Math.max(2, Math.round(getHeight() * ratio));
            private Bitmap original, sample;
            private volatile int generation;
            private int lastBlur = -1;
            private int lastStyle;
            private boolean lastZoom;

            void render(int blur, int style, boolean zoom) {
                if (blur == lastBlur && style == lastStyle && zoom == lastZoom) return;
                lastBlur = blur;
                lastStyle = style;
                lastZoom = zoom;
                int request = ++generation;
                Utilities.globalQueue.postRunnable(() -> {
                    if (request != generation) return;
                    if (original == null) {
                        original = MainScreenBackground.createPresetBitmap(MainScreenBackground.SOURCE_PRESET_MOUNTAINS, width, height);
                    }
                    if (request != generation) return;
                    Bitmap rendered = MainScreenBackground.renderStyledBitmap(original, width, height, blur, style, zoom);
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
                if (previewMode == 1 || source != MainScreenBackground.SOURCE_NONE && landscape == null) {
                    MainScreenBackground.drawGlassMaterialOverlay(canvas, getWidth(), getHeight(), style);
                }
                if (previewMode != 1 && source != MainScreenBackground.SOURCE_NONE) {
                    int alpha = MainScreenBackground.getAdaptiveScrimAlpha(getContext(), Theme.isCurrentThemeDark(),
                            transparency, blur, MainScreenBackground.isSystemLiveWallpaper(source));
                    canvas.drawColor(ColorUtils.setAlphaComponent(surfaceColor(), alpha));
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
                CustomUiDrawHelper.drawGlassCardSurface(canvas, rTmp, dp(15), surface, 78, false, false, accent, isDark);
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

            // Mini 3D Folder Carousel strip when enabled
            float rowTop = dp(44);
            if (MainScreenBackground.isFolderCarouselEnabled()) {
                float fcH = dp(24);
                float fcW = dp(86);
                float fcCy = dp(49);
                float fcRad = custom ? Math.min(dp(12), CustomUiConfig.scaleRadiusPx(CustomUiConfig.getFolderCardRadiusDp() * 0.55f)) : dp(10);
                // Side tilted mini folder cards
                rTmp.set(w * 0.5f - fcW * 1.18f, fcCy - fcH * 0.40f, w * 0.5f - fcW * 0.54f, fcCy + fcH * 0.40f);
                CustomUiDrawHelper.drawGlassCardSurface(canvas, rTmp, fcRad * 0.8f, surface, 56, false, false, accent, isDark);
                rTmp.set(w * 0.5f + fcW * 0.54f, fcCy - fcH * 0.40f, w * 0.5f + fcW * 1.18f, fcCy + fcH * 0.40f);
                CustomUiDrawHelper.drawGlassCardSurface(canvas, rTmp, fcRad * 0.8f, surface, 56, false, false, accent, isDark);
                // Center active mini 3D glass folder card
                rTmp.set(w * 0.5f - fcW * 0.5f, fcCy - fcH * 0.5f, w * 0.5f + fcW * 0.5f, fcCy + fcH * 0.5f);
                CustomUiDrawHelper.drawGlassCardSurface(canvas, rTmp, fcRad, surface,
                        custom ? CustomUiConfig.getFolderOpacityPct() : 80, false, true, accent, isDark);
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
                    if (CustomUiConfig.getChatRowStyle() == CustomUiConfig.ROW_STYLE_SOFT_CARDS) opacity = Math.min(100, opacity + 12);
                    CustomUiDrawHelper.drawGlassCardSurface(canvas, rTmp, r, surface,
                            opacity, outlined,
                            i == 0 && CustomUiConfig.isPinnedRowAccent(), accent, isDark);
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
                    strokePaint.setStrokeWidth(dpf2(1.1f));
                    strokePaint.setColor(ColorUtils.setAlphaComponent(i == 0 ? accent : Color.WHITE, 165));
                    rTmp2.inset(-dpf2(1.5f), -dpf2(1.5f));
                    canvas.drawRoundRect(rTmp2, avR + dpf2(1.5f), avR + dpf2(1.5f), strokePaint);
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
                    if (oStyle != CustomUiConfig.ONLINE_DOT_HIDDEN) {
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
                        paint.setColor(ColorUtils.setAlphaComponent(textPrimary, 46));
                        canvas.drawRect(textX, y - dpf2(0.65f), end, y, paint);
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
                    custom ? CustomUiConfig.getDockOpacityPct() : 85,
                    custom && CustomUiConfig.getDockStyle() == CustomUiConfig.DOCK_STYLE_CONTOUR_GLASS,
                    false, accent, isDark);

            // 4 Mini Dock Tabs + Active Indicator
            float tabW = dockW / 4f;
            int ind = custom ? CustomUiConfig.getDockIndicatorStyle() : CustomUiConfig.TAB_IND_SOFT_PILL;
            float actCx = dockL + tabW * (previewActiveTab + 0.5f);
            float marker = ind == CustomUiConfig.TAB_IND_UNDERLINE ? dpf2(2.8f)
                    : ind == CustomUiConfig.TAB_IND_GLOW_DOT ? dpf2(3.8f) : 0f;
            if (ind == CustomUiConfig.TAB_IND_UNDERLINE) {
                paint.setColor(accent);
                canvas.drawRoundRect(actCx - dp(9), rTmp.bottom - dpf2(2.3f), actCx + dp(9), rTmp.bottom - dpf2(0.7f), dp(1), dp(1), paint);
            } else if (ind == CustomUiConfig.TAB_IND_GLOW_DOT) {
                paint.setColor(accent);
                canvas.drawCircle(actCx, rTmp.bottom - dpf2(1.9f), dpf2(1.4f), paint);
            } else if (ind != CustomUiConfig.TAB_IND_NONE) {
                rTmp2.set(dockL + tabW * previewActiveTab + dp(3), dockT + dp(3), dockL + tabW * (previewActiveTab + 1) - dp(3), rTmp.bottom - dp(3));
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
            for (int t = 0; t < dockIcons.length; t++) {
                float tcx = dockL + tabW * (t + 0.5f);
                boolean active = t == previewActiveTab;
                boolean showLabel = labels == CustomUiConfig.DOCK_LABELS_ALWAYS
                        || (labels == CustomUiConfig.DOCK_LABELS_ACTIVE_ONLY && active);
                float iconSize = dpf2(15) * (custom ? CustomUiConfig.getDockIconScalePct() / 100f : 1f);
                if (active && custom && CustomUiConfig.isDockTabScaleBounce()) iconSize *= 1.11f;
                dockTab.measure(tabW, dockH, iconSize, dpf2(9f), showLabel ? 1f : 0f, marker, dpf2(0.65f));
                int tint = active ? activeInk : ColorUtils.setAlphaComponent(textPrimary, 205);
                icon(canvas, dockIcons[t], tcx, dockT + dockTab.iconCenterY, dockTab.iconSize, tint);
                if (showLabel) {
                    label(canvas, dockLabels[t], tint, 7.5f, tcx, dockT + dockTab.labelTop + dpf2(4.5f),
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
            if (custom && CustomUiConfig.isBubbleGlassRim()) {
                CustomUiDrawHelper.drawBubbleGlassRim(canvas, rTmp, bubRad, CustomUiConfig.getBubbleRimStrength(), false, accent, isDark);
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
            if (custom && CustomUiConfig.isBubbleGlassRim()) {
                CustomUiDrawHelper.drawBubbleGlassRim(canvas, rTmp, bubRad, CustomUiConfig.getBubbleRimStrength(), true, accent, isDark);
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
                    custom ? CustomUiConfig.getComposerOpacityPct() : 90,
                    custom && CustomUiConfig.getComposerStyle() == CustomUiConfig.COMPOSER_OUTLINED_GLASS,
                    false, accent, isDark);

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
            CustomUiDrawHelper.drawGlassCardSurface(canvas, rTmp, cardRad, surface, custom ? 86 : 95, false, false, accent, isDark);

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
