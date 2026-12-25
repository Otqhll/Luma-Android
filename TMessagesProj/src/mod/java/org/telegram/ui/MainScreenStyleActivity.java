package org.telegram.ui;

import static org.telegram.messenger.AndroidUtilities.dp;
import static org.telegram.messenger.AndroidUtilities.dpf2;

import android.app.Activity;
import android.app.WallpaperManager;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Outline;
import android.graphics.Paint;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffColorFilter;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.LayerDrawable;
import android.net.Uri;
import android.text.TextPaint;
import android.text.TextUtils;
import android.util.DisplayMetrics;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.VelocityTracker;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewGroup;
import android.view.accessibility.AccessibilityNodeInfo;
import android.view.ViewOutlineProvider;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.core.graphics.ColorUtils;
import androidx.core.widget.NestedScrollView;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.FileLog;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.NotificationCenter;
import org.telegram.messenger.R;
import org.telegram.messenger.Utilities;
import org.telegram.messenger.forkgram.CustomUiConfig;
import org.telegram.messenger.forkgram.MainScreenBackground;
import org.telegram.ui.ActionBar.ActionBar;
import org.telegram.ui.ActionBar.ActionBarMenuItem;
import org.telegram.ui.ActionBar.AlertDialog;
import org.telegram.ui.ActionBar.BaseFragment;
import org.telegram.ui.ActionBar.BottomSheet;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Components.CustomUiDrawHelper;
import org.telegram.ui.Components.DialogCapturePolicy;
import org.telegram.ui.Components.GlassBlurHelper;
import org.telegram.ui.Components.GlassStylePicker;
import org.telegram.ui.Components.LayoutHelper;
import org.telegram.ui.Components.LiveProceduralBackdropView;
import org.telegram.ui.Components.LiveVideoBackdropView;
import org.telegram.ui.Components.LiveWallpaperRenderer;
import org.telegram.ui.Components.LumaWinterLights;
import org.telegram.ui.Components.Switch;
import org.telegram.ui.Components.WallpaperReadability;

import java.io.File;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Native Telegram themed Main Screen background, blur, transparency, and live wallpaper editor.
 */
public class MainScreenStyleActivity extends BaseFragment implements NotificationCenter.NotificationCenterDelegate {

    private static final int REQUEST_PICK_BACKGROUND = 7415;
    private static final int REQUEST_PICK_LIVE_VIDEO = 7416;
    private static final int MENU_APPLY = 1;
    private static final int MENU_PREVIEW = 2;

    private WallpaperLayout wallpaperLayout;
    private FrameLayout previewHost;
    private FrameLayout controlsPane;
    private boolean sheetSplitMode;
    private LumaScreenPalette.Bindings skin;
    private ActionBarMenuItem previewToggle;

    private boolean openPickerWhenVisible;
    private boolean sliderInteracting = false;

    private WallpaperDraft draft;
    private boolean refreshPending;
    private boolean applying;

    private Bitmap draftBaseBitmap;
    private long observedWallpaperVersion;
    private final AtomicInteger previewRenderToken = new AtomicInteger(0);
    private final Runnable delayedStaticPreview = this::renderStaticPreview;
    private boolean staticPreviewPending;

    private PreviewCardView previewCard;
    private TextView readabilityHint;
    private GlassBlurHelper.GlassSteppedSlider blurSlider;
    private GlassBlurHelper.GlassSteppedSlider transparencySlider;
    private TextView blurPercentText;
    private TextView blurNoteText;
    private TextView transparencyPercentText;
    private GlassStylePicker stylePicker;
    private Switch zoomSwitch;
    private Switch carouselSwitch;
    private Switch autoHideSwitch;
    private Switch scopeHomeSwitch;
    private Switch scopeSettingsSwitch;
    private Switch scopeProfileSwitch;
    private Switch scopeModSwitch;
    private Switch scopeContactsSwitch;
    private Switch scopeChatsSwitch;
    private boolean updatingScope;
    private Switch winterLightsSwitch;
    private Switch iceLightsSwitch;
    private WallpaperGallery winterGallery;
    private TextView winterSnowButton;
    private Runnable stopWinterObserver;
    private final boolean winterEntry;

    public MainScreenStyleActivity() {
        this(false);
    }

    public MainScreenStyleActivity(boolean openPickerWhenVisible) {
        this(openPickerWhenVisible, false);
    }

    private MainScreenStyleActivity(boolean openPickerWhenVisible, boolean winterEntry) {
        super();
        this.openPickerWhenVisible = openPickerWhenVisible;
        this.winterEntry = winterEntry;
    }

    public static MainScreenStyleActivity forWinter() {
        return new MainScreenStyleActivity(false, true);
    }

    @Override
    public boolean canBeginSlide() {
        return !sliderInteracting && !isExpanded() && (draft == null || !draft.hasChanges());
    }

    @Override
    public boolean onBackPressed(boolean invoked) {
        if (!super.onBackPressed(invoked)) return false;
        if (isExpanded()) {
            if (invoked) setExpanded(false);
            return false;
        }
        if (draft == null || !draft.hasChanges()) return true;
        if (invoked && !applying && isWallpaperEditorActive() && getVisibleDialog() == null) {
            Activity owner = getParentActivity();
            AlertDialog prompt = new AlertDialog.Builder(owner, Theme.getWindowsProvider(getResourceProvider()))
                    .setTitle(LocaleController.getString(R.string.MainBgApplyPrompt))
                    .setMessage(LocaleController.getString(R.string.MainBgDiscardHint))
                    .setPositiveButton(LocaleController.getString(R.string.MainBgApply), (dialog, which) -> {
                        if (isActiveDraftDialog(dialog)) applyDraft();
                    })
                    .setNegativeButton(LocaleController.getString(R.string.MainBgCancel), null)
                    .setNeutralButton(LocaleController.getString(R.string.MainBgDiscard), (dialog, which) -> {
                        if (isActiveDraftDialog(dialog)) {
                            // Drop the reservation and invalidate any pending import
                            // before the closing animation can expose another editor.
                            draft.selectSource(draft.source, false);
                            finishFragment();
                        }
                    })
                    .create();
            DialogCapturePolicy.inherit(prompt, owner);
            showDialog(prompt);
        }
        return false;
    }

    private boolean isActiveDraftDialog(AlertDialog dialog) {
        // A queued click can run before the closing animation detaches the dialog.
        return !dialog.isDismissed() && dialog.isShowing() && !applying && isWallpaperEditorActive()
                && AndroidUtilities.findActivity(dialog.getContext()) == getParentActivity();
    }

    private boolean isWallpaperEditorActive() {
        Activity owner = getParentActivity();
        return !isPaused() && !isFinished && !isFinishing()
                && owner != null && !owner.isFinishing() && !owner.isDestroyed();
    }

    private void applyDraft() {
        if (applying || !isWallpaperEditorActive()) return;
        applying = true;
        // A slider drag or navigation animation can delay the settings event.
        // Merge untouched fields before saveConfig writes the full snapshot.
        draft.refresh(savedSettings());
        if (draft.hasChanges() && !MainScreenBackground.saveConfig(draft.source, draft.blur, draft.transparency,
                draft.style, draft.zoom, draft.folderCarousel, draft.autoHideBars, draft.newMedia)) {
            applying = false;
            Activity activity = getParentActivity();
            if (activity != null) {
                Toast.makeText(activity, LocaleController.getString(R.string.MainBgApplySaveError), Toast.LENGTH_LONG).show();
            }
            return;
        }
        // The promoted file no longer belongs to the preview. Another window
        // may resume before our closing animation calls onFragmentDestroy.
        if (draft.newMedia) WallpaperDraft.MEDIA_FILES.release(draft);
        finishFragment();
    }

    private static WallpaperDraft.Saved savedSettings() {
        return new WallpaperDraft.Saved(MainScreenBackground.getSource(), MainScreenBackground.getBlurStep(),
                MainScreenBackground.getTransparencyStep(), MainScreenBackground.getStyle(), MainScreenBackground.isZoom(),
                MainScreenBackground.isFolderCarouselEnabled(), MainScreenBackground.isAutoHideBarsEnabled());
    }

    @Override
    public boolean onFragmentCreate() {
        // The same fragment can be presented again while opening as a sheet.
        if (draft != null) return !isFinished;
        if (!super.onFragmentCreate()) return false;
        draft = new WallpaperDraft(savedSettings());
        observedWallpaperVersion = MainScreenBackground.getVersion();
        stopWinterObserver = LumaWinterLights.observe(this::refreshWinterControls);
        NotificationCenter.getGlobalInstance().addObserver(this, NotificationCenter.mainScreenBgChangedFork);
        if (WallpaperDraft.MEDIA_FILES.acquire(draft)) {
            MainScreenBackground.discardDraftPhoto();
            MainScreenBackground.discardDraftVideo();
        }
        return true;
    }

    @Override
    public void onResume() {
        super.onResume();
        refreshSkin();
        MainScreenBackground.syncSystemWallpaperWindow(getParentActivity(), false, 0);
        if (previewCard != null) {
            previewCard.setPlaybackActive(true);
        }
    }

    @Override
    public void onBecomeFullyVisible() {
        super.onBecomeFullyVisible();
        if (openPickerWhenVisible) {
            // showDialog rejects a request during the opening transition.
            openPickerWhenVisible = false;
            showBackgroundSourcePicker();
        }
    }

    @Override
    public void onPause() {
        super.onPause();
        if (previewCard != null) {
            previewCard.setPlaybackActive(false);
        }
    }

    @Override
    public void onFragmentDestroy() {
        if (stopWinterObserver != null) {
            stopWinterObserver.run();
            stopWinterObserver = null;
        }
        cancelPendingPreview();
        previewRenderToken.incrementAndGet();
        NotificationCenter.getGlobalInstance().removeObserver(this, NotificationCenter.mainScreenBgChangedFork);
        super.onFragmentDestroy();
        if (previewCard != null) {
            previewCard.releaseLiveVideo();
        }
        if (WallpaperDraft.MEDIA_FILES.release(draft)) {
            MainScreenBackground.discardDraftPhoto();
            MainScreenBackground.discardDraftVideo();
        }
    }

    @Override
    public void didReceivedNotification(int id, int account, Object... args) {
        if (id != NotificationCenter.mainScreenBgChangedFork || applying) return;
        if (updatingScope) {
            refreshScopeSwitches();
            return;
        }
        refreshSkin();
        if (sliderInteracting) {
            refreshPending = true;
        } else {
            refreshDraft();
        }
    }

    private void setSliderInteracting(boolean dragging) {
        sliderInteracting = dragging;
        if (!dragging && refreshPending) refreshDraft();
        if (!dragging && staticPreviewPending) {
            cancelPendingPreview();
            renderStaticPreview();
        }
    }

    private void refreshDraft() {
        refreshPending = false;
        int previousSource = draft.source;
        int previousBlur = draft.blur;
        int previousStyle = draft.style;
        boolean previousZoom = draft.zoom;
        long savedVersion = MainScreenBackground.getVersion();
        boolean savedVersionChanged = observedWallpaperVersion != savedVersion;
        observedWallpaperVersion = savedVersion;
        draft.refresh(savedSettings());
        boolean appliedMediaMayHaveChanged = savedVersionChanged && !draft.newMedia
                && (draft.source == MainScreenBackground.SOURCE_CUSTOM_PHOTO
                || draft.source == MainScreenBackground.SOURCE_LIVE_VIDEO);
        if (fragmentView == null) return;
        previewCard.updateTitle();
        transparencySlider.setStep(draft.transparency, false);
        transparencyPercentText.setText(percent(draft.transparency));
        blurSlider.setStep(draft.blur, false);
        blurPercentText.setText(percent(draft.blur));
        zoomSwitch.setChecked(draft.zoom, false);
        carouselSwitch.setChecked(draft.folderCarousel, false);
        autoHideSwitch.setChecked(draft.autoHideBars, false);
        refreshScopeSwitches();
        stylePicker.setSelectedStyle(draft.style, false);
        if (previousSource != draft.source || appliedMediaMayHaveChanged) {
            loadDraftBaseAndRefresh();
        } else if (previousBlur != draft.blur || previousStyle != draft.style || previousZoom != draft.zoom) {
            requestPreviewRender();
        } else {
            previewCard.invalidate();
        }
    }

    private void refreshSkin() {
        if (skin != null) skin.use(LumaScreenPalette.from(getResourceProvider()));
        if (previewCard != null) previewCard.invalidate();
    }

    @Override public void onThemeColorsChanged() {
        super.onThemeColorsChanged();
        refreshSkin();
    }

    private static void styleSlider(GlassBlurHelper.GlassSteppedSlider v, LumaScreenPalette p) {
        v.setSurfaceColors(p.surfaceAccent(), p.surface(), p.surfaceSecondary(), ColorUtils.calculateLuminance(p.surface()) > .5);
    }

    private static String percent(int step) {
        return Math.round(100f * step / MainScreenBackground.MAX_STEP) + "%";
    }

    @Override
    public View createView(Context context) {
        boolean restoreExpanded = isExpanded();
        int restoreScroll = wallpaperLayout == null ? 0 : wallpaperLayout.controlsScrollY();
        skin = new LumaScreenPalette.Bindings(LumaScreenPalette.from(getResourceProvider()));

        actionBar.setBackButtonImage(R.drawable.ic_ab_back);
        actionBar.setAllowOverlayTitle(true);
        actionBar.setTitle(LocaleController.getString(R.string.MainBgScreenTitle));
        previewToggle = actionBar.createMenu().addItemWithWidth(MENU_PREVIEW, R.drawable.ic_gofullscreen,
                dp(48), LocaleController.getString(R.string.MainBgExpandPreview));
        actionBar.createMenu().addItemWithWidth(MENU_APPLY, R.drawable.ic_ab_done, dp(56), LocaleController.getString(R.string.MainBgApply));
        actionBar.setActionBarMenuOnItemClick(new ActionBar.ActionBarMenuOnItemClick() {
            @Override
            public void onItemClick(int id) {
                if (id == -1) {
                    if (onBackPressed(true)) finishFragment();
                } else if (id == MENU_PREVIEW) {
                    setExpanded(!isExpanded());
                } else if (id == MENU_APPLY) {
                    applyDraft();
                }
            }
        });

        WallpaperLayout root = wallpaperLayout = new WallpaperLayout(context);
        skin.bind(root, (v, p) -> v.setBackgroundColor(p.page()));

        // Elevated phone preview stage
        previewHost = new FrameLayout(context);
        previewHost.setClipChildren(false);
        previewHost.setClipToPadding(false);
        previewHost.setPadding(dp(22), dp(14), dp(22), dp(14));
        skin.bind(previewHost, (v, p) -> {
            if (isExpanded()) {
                v.setBackgroundColor(p.page());
                return;
            }
            boolean dark = ColorUtils.calculateLuminance(p.surface()) <= 0.45;
            v.setBackgroundColor(ColorUtils.blendARGB(p.page(), dark ? Color.BLACK : p.rawAccent(), dark ? 0.22f : 0.045f));
        });
        previewCard = new PreviewCardView(context);
        previewCard.setFocusable(true);
        previewCard.setContentDescription(LocaleController.getString(R.string.MainBgChooseTitle));
        previewCard.setOnClickListener(v -> {
            if (isExpanded()) setExpanded(false);
            else showBackgroundSourcePicker();
        });
        previewHost.addView(previewCard, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.MATCH_PARENT, Gravity.CENTER));
        readabilityHint = new TextView(context);
        readabilityHint.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f);
        readabilityHint.setTypeface(AndroidUtilities.bold());
        readabilityHint.setGravity(Gravity.CENTER);
        readabilityHint.setPadding(dp(11), dp(5), dp(11), dp(5));
        readabilityHint.setElevation(dpf2(3f));
        readabilityHint.setVisibility(View.GONE);
        GradientDrawable warnBg = new GradientDrawable();
        warnBg.setCornerRadius(dp(12));
        readabilityHint.setBackground(warnBg);
        previewHost.addView(readabilityHint, LayoutHelper.createFrame(LayoutHelper.WRAP_CONTENT, LayoutHelper.WRAP_CONTENT,
                Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL, 12, 0, 12, 10));
        root.addView(previewHost);

        // Controls pane: rounded sheet containing sectioned cards + frosted bottom Apply/Cancel bar
        controlsPane = new FrameLayout(context);
        controlsPane.setLayoutDirection(LocaleController.isRTL ? View.LAYOUT_DIRECTION_RTL : View.LAYOUT_DIRECTION_LTR);
        controlsPane.setOutlineProvider(new ViewOutlineProvider() {
            @Override
            public void getOutline(View view, Outline outline) {
                if (sheetSplitMode) {
                    outline.setRect(0, 0, view.getWidth(), view.getHeight());
                } else {
                    outline.setRoundRect(0, 0, view.getWidth(), view.getHeight() + dp(22), dp(22));
                }
            }
        });
        controlsPane.setClipToOutline(true);
        skin.bind(controlsPane, (v, p) -> v.setBackground(createSheetBackground(p, sheetSplitMode)));

        ScrollView controlsScroll = new ScrollView(context);
        controlsScroll.setVerticalScrollBarEnabled(false);
        controlsScroll.setClipToPadding(false);
        controlsScroll.setPadding(0, dp(10), 0, dp(90));
        root.setScrollTarget(controlsScroll);

        LinearLayout panel = new LinearLayout(context);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setLayoutDirection(LocaleController.isRTL ? View.LAYOUT_DIRECTION_RTL : View.LAYOUT_DIRECTION_LTR);
        panel.setPadding(dp(16), dp(4), dp(16), dp(12));
        if (winterEntry) {
            LinearLayout winterCard = createSectionCard(context);
            addWinterControls(context, winterCard);
            panel.addView(winterCard, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 0, 0, 12));
            addWinterPreviewControls(context, panel);
        }

        BounceTextView choose = new BounceTextView(context);
        choose.setFocusable(true);
        choose.setText(LocaleController.getString(R.string.MainBgChooseTitle));
        choose.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        choose.setTypeface(AndroidUtilities.bold());
        choose.setGravity(Gravity.CENTER);
        choose.setMinHeight(dp(48));
        choose.setPadding(dp(16), dp(10), dp(16), dp(10));
        choose.setCompoundDrawablePadding(dp(8));
        Drawable galleryIcon = context.getDrawable(R.drawable.msg_gallery);
        if (galleryIcon != null) {
            galleryIcon = galleryIcon.mutate();
            galleryIcon.setBounds(0, 0, dp(20), dp(20));
            choose.setCompoundDrawablesRelative(galleryIcon, null, null, null);
        }
        Drawable finalGalleryIcon = galleryIcon;
        skin.bind(choose, (v, p) -> {
            int fill = ColorUtils.blendARGB(p.surface(), p.rawAccent(), .13f);
            int ink = CustomUiDrawHelper.readableText(p.rawAccent(), fill);
            v.setTextColor(ink);
            if (finalGalleryIcon != null) {
                finalGalleryIcon.setColorFilter(new PorterDuffColorFilter(ink, PorterDuff.Mode.SRC_IN));
            }
            Drawable base = Theme.createSimpleSelectorRoundRectDrawable(dp(16), fill, p.selector(), Color.WHITE);
            GradientDrawable rim = new GradientDrawable();
            rim.setColor(Color.TRANSPARENT);
            rim.setCornerRadius(dp(16));
            rim.setStroke(Math.max(1, dp(0.85f)), ColorUtils.setAlphaComponent(p.rawAccent(), 72));
            v.setBackground(new LayerDrawable(new Drawable[]{base, rim}));
        });
        choose.setOnClickListener(v -> {
            CustomUiDrawHelper.performHaptic(v, false);
            showBackgroundSourcePicker();
        });
        panel.addView(choose, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 0, 0, 12));

        // Card 1: Blur, transparency & texture style
        LinearLayout adjustCard = createSectionCard(context);
        adjustCard.setPadding(0, dp(14), 0, dp(14));

        LinearLayout blurHeader = createSliderHeader(context, LocaleController.getString(R.string.MainBgBlur));
        blurPercentText = (TextView) blurHeader.getChildAt(1);
        blurPercentText.setText(percent(draft.blur));
        adjustCard.addView(blurHeader, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 16, 0, 16, 4));

        blurSlider = new GlassBlurHelper.GlassSteppedSlider(context, MainScreenBackground.MAX_STEP, draft.blur, step -> {
            draft.blur = step;
            blurPercentText.setText(percent(step));
            if (MainScreenBackground.isLiveVideo(draft.source)) {
                previewCard.liveVideoView.applyBlurStep(step);
            } else {
                requestPreviewRender();
            }
        });
        blurSlider.setContentDescription(((TextView) blurHeader.getChildAt(0)).getText());
        skin.bind(blurSlider, MainScreenStyleActivity::styleSlider);
        blurSlider.setOnTouchStateListener(this::setSliderInteracting);
        adjustCard.addView(blurSlider, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, 48, 12, 0, 12, 0));

        blurNoteText = new TextView(context);
        blurNoteText.setText(LocaleController.getString(R.string.MainBgSystemBlurFallbackHint));
        skin.bind(blurNoteText, (v, p) -> v.setTextColor(p.surfaceSecondary()));
        blurNoteText.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f);
        blurNoteText.setVisibility(View.GONE);
        adjustCard.addView(blurNoteText, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 16, 2, 16, 4));

        adjustCard.addView(createInsetDivider(context, 16, 16, 6, 12));

        LinearLayout transHeader = createSliderHeader(context, LocaleController.getString(R.string.MainBgTransparency));
        transparencyPercentText = (TextView) transHeader.getChildAt(1);
        transparencyPercentText.setText(percent(draft.transparency));
        adjustCard.addView(transHeader, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 16, 0, 16, 4));

        transparencySlider = new GlassBlurHelper.GlassSteppedSlider(context, MainScreenBackground.MAX_STEP, draft.transparency, step -> {
            draft.transparency = step;
            transparencyPercentText.setText(percent(step));
            if (previewCard != null) {
                previewCard.invalidate();
            }
        });
        transparencySlider.setContentDescription(((TextView) transHeader.getChildAt(0)).getText());
        skin.bind(transparencySlider, MainScreenStyleActivity::styleSlider);
        transparencySlider.setOnTouchStateListener(this::setSliderInteracting);
        adjustCard.addView(transparencySlider, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, 48, 12, 0, 12, 0));

        adjustCard.addView(createInsetDivider(context, 16, 16, 6, 12));

        // A separate control: the home backdrop's transparency remains unchanged.
        final int cardTransparency = SettingsBackdrop.getCardTransparency();
        LinearLayout cardTransparencyHeader = createSliderHeader(context, LocaleController.getString(R.string.LumaSettingsTransparencyLabel));
        TextView cardTransparencyValue = (TextView) cardTransparencyHeader.getChildAt(1);
        cardTransparencyValue.setText(LocaleController.formatString(R.string.LumaSettingsTransparencyValue, cardTransparency));
        adjustCard.addView(cardTransparencyHeader, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 16, 0, 16, 2));

        GlassBlurHelper.GlassSteppedSlider cardTransparencySlider = new GlassBlurHelper.GlassSteppedSlider(context,
                0, SettingsCardTransparency.MAX_PERCENT, SettingsCardTransparency.STEP_PERCENT, cardTransparency, value -> {
                    cardTransparencyValue.setText(LocaleController.formatString(R.string.LumaSettingsTransparencyValue, value));
                    SettingsBackdrop.setCardTransparency(value);
                });
        cardTransparencySlider.setContentDescription(((TextView) cardTransparencyHeader.getChildAt(0)).getText());
        skin.bind(cardTransparencySlider, MainScreenStyleActivity::styleSlider);
        cardTransparencySlider.setOnTouchStateListener(this::setSliderInteracting);
        adjustCard.addView(cardTransparencySlider, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, 48, 12, 0, 12, 0));
        TextView cardTransparencyHint = new TextView(context);
        cardTransparencyHint.setText(LocaleController.getString(R.string.LumaSettingsTransparencyHint));
        cardTransparencyHint.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f);
        skin.bind(cardTransparencyHint, (v, p) -> v.setTextColor(p.surfaceSecondary()));
        adjustCard.addView(cardTransparencyHint, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 16, 0, 16, 4));

        adjustCard.addView(createInsetDivider(context, 16, 16, 8, 12));

        TextView styleLabel = new TextView(context);
        styleLabel.setText(LocaleController.getString(R.string.MainBgStyleHeader));
        skin.bind(styleLabel, (v, p) -> v.setTextColor(p.surfaceText()));
        styleLabel.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14.5f);
        styleLabel.setTypeface(AndroidUtilities.bold());
        styleLabel.setGravity(Gravity.START);
        adjustCard.addView(styleLabel, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 16, 0, 16, 8));
        stylePicker = new GlassStylePicker(context, draft.style, skin.colors().rawAccent(), skin.colors().surface(), style -> {
            draft.style = style;
            requestPreviewRender();
        });
        skin.bind(stylePicker, (v, p) -> v.updateColors(p.rawAccent(), p.surface(), p.surfaceText(),
                p.surfaceSecondary(), p.page()));
        adjustCard.addView(stylePicker, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 8, 0, 8, 0));
        panel.addView(adjustCard, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 0, 0, 12));

        // Card 2: Layout & behavior switches
        LinearLayout optionsCard = createSectionCard(context);
        zoomSwitch = new Switch(context);
        zoomSwitch.setChecked(draft.zoom, false);
        optionsCard.addView(createSwitchRow(context, LocaleController.getString(R.string.MainBgZoomWallpaper), zoomSwitch, () -> {
            draft.zoom = !draft.zoom;
            zoomSwitch.setChecked(draft.zoom, true);
            requestPreviewRender();
        }), LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));
        optionsCard.addView(createInsetDivider(context, 16, 16, 0, 0));

        carouselSwitch = new Switch(context);
        carouselSwitch.setChecked(draft.folderCarousel, false);
        optionsCard.addView(createSwitchRow(context, LocaleController.getString(R.string.MainBgFolderCarousel), carouselSwitch, () -> {
            draft.folderCarousel = !draft.folderCarousel;
            carouselSwitch.setChecked(draft.folderCarousel, true);
            if (previewCard != null) {
                previewCard.invalidate();
            }
        }), LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));
        optionsCard.addView(createInsetDivider(context, 16, 16, 0, 0));

        autoHideSwitch = new Switch(context);
        autoHideSwitch.setChecked(draft.autoHideBars, false);
        optionsCard.addView(createSwitchRow(context, LocaleController.getString(R.string.MainBgAutoHideBars), autoHideSwitch, () -> {
            draft.autoHideBars = !draft.autoHideBars;
            autoHideSwitch.setChecked(draft.autoHideBars, true);
        }), LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));
        panel.addView(optionsCard, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 0, 0, 12));

        // Card 3: Scope toggles
        addWallpaperScopeControls(context, panel);

        // Card 4: Winter lights (when not in winter entry)
        if (!winterEntry) {
            LinearLayout winterCard = createSectionCard(context);
            addWinterControls(context, winterCard);
            panel.addView(winterCard, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));
        }

        controlsScroll.addView(panel, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));
        controlsPane.addView(controlsScroll, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.MATCH_PARENT));

        // Frosted bottom Cancel / Apply action bar
        controlsPane.addView(createBottomActionBar(context),
                LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, Gravity.BOTTOM));

        root.addView(controlsPane);

        if (restoreExpanded) setExpanded(true);
        root.restoreScroll = restoreScroll;
        loadDraftBaseAndRefresh();

        fragmentView = root;
        return fragmentView;
    }

    private static Drawable createSheetBackground(LumaScreenPalette p, boolean split) {
        boolean dark = ColorUtils.calculateLuminance(p.surface()) <= 0.45;
        float topRadius = split ? 0f : dp(22);
        GradientDrawable fill = new GradientDrawable();
        fill.setColor(p.page());
        fill.setCornerRadii(new float[]{topRadius, topRadius, topRadius, topRadius, 0, 0, 0, 0});

        GradientDrawable hairline = new GradientDrawable();
        hairline.setColor(ColorUtils.setAlphaComponent(dark ? Color.WHITE : Color.BLACK, dark ? 28 : 18));
        LayerDrawable layered = new LayerDrawable(new Drawable[]{fill, hairline});
        int thickness = Math.max(1, dp(0.75f));
        if (split) {
            layered.setLayerGravity(1, (LocaleController.isRTL ? Gravity.RIGHT : Gravity.LEFT) | Gravity.FILL_VERTICAL);
            layered.setLayerWidth(1, thickness);
        } else {
            layered.setLayerGravity(1, Gravity.TOP | Gravity.FILL_HORIZONTAL);
            layered.setLayerHeight(1, thickness);
        }
        return layered;
    }

    private LinearLayout createSectionCard(Context context) {
        LinearLayout card = new LinearLayout(context);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setLayoutDirection(LocaleController.isRTL ? View.LAYOUT_DIRECTION_RTL : View.LAYOUT_DIRECTION_LTR);
        final float radius = dpf2(18f);
        card.setOutlineProvider(new ViewOutlineProvider() {
            @Override
            public void getOutline(View view, Outline outline) {
                outline.setRoundRect(0, 0, view.getWidth(), view.getHeight(), radius);
            }
        });
        card.setClipToOutline(true);
        skin.bind(card, (v, p) -> {
            boolean dark = ColorUtils.calculateLuminance(p.surface()) <= 0.45;
            GradientDrawable bg = new GradientDrawable();
            bg.setCornerRadius(radius);
            bg.setColor(p.surface());
            bg.setStroke(Math.max(1, dp(0.75f)),
                    ColorUtils.setAlphaComponent(dark ? Color.WHITE : Color.BLACK, dark ? 28 : 18));
            v.setBackground(bg);
        });
        return card;
    }

    private View createInsetDivider(Context context, int startDp, int endDp, int topDp, int bottomDp) {
        View div = new View(context);
        skin.bind(div, (v, p) -> {
            boolean dark = ColorUtils.calculateLuminance(p.surface()) <= 0.45;
            v.setBackgroundColor(ColorUtils.setAlphaComponent(p.surfaceText(), dark ? 24 : 16));
        });
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LayoutHelper.MATCH_PARENT, Math.max(1, dp(0.65f)));
        lp.setMarginStart(dp(startDp));
        lp.setMarginEnd(dp(endDp));
        lp.topMargin = dp(topDp);
        lp.bottomMargin = dp(bottomDp);
        div.setLayoutParams(lp);
        return div;
    }

    private LinearLayout createSliderHeader(Context context, String labelText) {
        LinearLayout header = new LinearLayout(context);
        header.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        TextView label = new TextView(context);
        label.setText(labelText);
        skin.bind(label, (v, p) -> v.setTextColor(p.surfaceText()));
        label.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14.5f);
        label.setGravity(Gravity.START);
        header.addView(label, new LinearLayout.LayoutParams(0, LayoutHelper.WRAP_CONTENT, 1f));

        TextView value = new TextView(context);
        skin.bind(value, (v, p) -> v.setTextColor(p.surfaceAccent()));
        value.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f);
        value.setTypeface(AndroidUtilities.bold());
        header.addView(value);
        return header;
    }

    private View createBottomActionBar(Context context) {
        LinearLayout bar = new LinearLayout(context);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setLayoutDirection(LocaleController.isRTL ? View.LAYOUT_DIRECTION_RTL : View.LAYOUT_DIRECTION_LTR);
        bar.setPadding(dp(16), dp(14), dp(16), dp(14));
        bar.setClickable(true);
        skin.bind(bar, (v, p) -> {
            boolean dark = ColorUtils.calculateLuminance(p.surface()) <= 0.45;
            int frosted = ColorUtils.setAlphaComponent(p.surface(), dark ? 226 : 234);
            int topGlow = ColorUtils.setAlphaComponent(dark ? Color.WHITE : Color.BLACK, dark ? 30 : 18);
            GradientDrawable bg = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                    new int[]{ColorUtils.setAlphaComponent(p.surface(), dark ? 202 : 212), frosted});
            GradientDrawable topHairline = new GradientDrawable();
            topHairline.setColor(topGlow);
            GradientDrawable sheen = new GradientDrawable();
            sheen.setColor(ColorUtils.setAlphaComponent(Color.WHITE, dark ? 18 : 96));
            LayerDrawable layered = new LayerDrawable(new Drawable[]{bg, topHairline, sheen});
            int linePx = Math.max(1, dp(0.75f));
            layered.setLayerGravity(1, Gravity.TOP | Gravity.FILL_HORIZONTAL);
            layered.setLayerHeight(1, linePx);
            layered.setLayerGravity(2, Gravity.TOP | Gravity.FILL_HORIZONTAL);
            layered.setLayerInsetTop(2, linePx);
            layered.setLayerHeight(2, linePx);
            v.setBackground(layered);
        });

        BounceTextView cancelBtn = new BounceTextView(context);
        cancelBtn.setFocusable(true);
        cancelBtn.setText(LocaleController.getString(R.string.MainBgCancel));
        cancelBtn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        cancelBtn.setTypeface(AndroidUtilities.bold());
        cancelBtn.setGravity(Gravity.CENTER);
        cancelBtn.setMinHeight(dp(48));
        cancelBtn.setPadding(dp(12), dp(8), dp(12), dp(8));
        skin.bind(cancelBtn, (v, p) -> {
            boolean dark = ColorUtils.calculateLuminance(p.surface()) <= 0.45;
            int fill = ColorUtils.blendARGB(p.surface(), p.surfaceText(), dark ? 0.06f : 0.03f);
            v.setTextColor(CustomUiDrawHelper.readableText(p.surfaceText(), fill));
            Drawable base = Theme.createSimpleSelectorRoundRectDrawable(dp(14), fill, p.selector(), Color.WHITE);
            GradientDrawable border = new GradientDrawable();
            border.setCornerRadius(dp(14));
            border.setColor(Color.TRANSPARENT);
            border.setStroke(Math.max(1, dp(1f)),
                    ColorUtils.setAlphaComponent(p.surfaceText(), dark ? 54 : 40));
            v.setBackground(new LayerDrawable(new Drawable[]{base, border}));
        });
        cancelBtn.setOnClickListener(v -> {
            CustomUiDrawHelper.performHaptic(v, false);
            if (onBackPressed(true)) finishFragment();
        });
        LinearLayout.LayoutParams cancelLp = new LinearLayout.LayoutParams(0, LayoutHelper.WRAP_CONTENT, 1f);
        cancelLp.setMarginEnd(dp(10));
        bar.addView(cancelBtn, cancelLp);

        BounceTextView applyBtn = new BounceTextView(context);
        applyBtn.setFocusable(true);
        applyBtn.setText(LocaleController.getString(R.string.MainBgApply));
        applyBtn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        applyBtn.setTypeface(AndroidUtilities.bold());
        applyBtn.setGravity(Gravity.CENTER);
        applyBtn.setMinHeight(dp(48));
        applyBtn.setPadding(dp(12), dp(8), dp(12), dp(8));
        applyBtn.setElevation(dpf2(2f));
        skin.bind(applyBtn, (v, p) -> {
            int fill = p.accentFill();
            int start = ColorUtils.blendARGB(fill, Color.WHITE, 0.12f);
            int end = ColorUtils.blendARGB(fill, Color.BLACK, 0.14f);
            int ink = CustomUiDrawHelper.contrastText(fill);
            if (ColorUtils.calculateContrast(ink, start) < 4.5 || ColorUtils.calculateContrast(ink, end) < 4.5) {
                start = fill;
                end = fill;
            }
            v.setTextColor(ink);
            GradientDrawable grad = new GradientDrawable(GradientDrawable.Orientation.TL_BR, new int[]{start, end});
            grad.setCornerRadius(dp(14));
            grad.setStroke(Math.max(1, dp(0.75f)), 0x3AFFFFFF);
            Drawable ripple = Theme.getRoundRectSelectorDrawable(dp(14), ColorUtils.setAlphaComponent(ink, 44));
            v.setBackground(new LayerDrawable(new Drawable[]{grad, ripple}));
        });
        applyBtn.setOnClickListener(v -> {
            CustomUiDrawHelper.performHaptic(v, false);
            applyDraft();
        });
        bar.addView(applyBtn, new LinearLayout.LayoutParams(0, LayoutHelper.WRAP_CONTENT, 1.35f));
        return bar;
    }

    private static final class BounceTextView extends TextView {
        BounceTextView(Context context) {
            super(context);
        }

        @Override
        public void setPressed(boolean pressed) {
            super.setPressed(pressed);
            CustomUiDrawHelper.applyPressBounce(this, pressed);
        }
    }

    private boolean isExpanded() {
        return wallpaperLayout != null && wallpaperLayout.expanded;
    }

    private void setExpanded(boolean expanded) {
        wallpaperLayout.expanded = expanded;
        int x = expanded ? 0 : dp(22), y = expanded ? 0 : dp(14);
        previewHost.setPadding(x, y, x, y);
        controlsPane.setVisibility(expanded ? View.GONE : View.VISIBLE);
        skin.update(previewHost);
        if (readabilityHint != null) updateReadabilityHint();
        previewToggle.setIcon(expanded ? R.drawable.ic_outfullscreen : R.drawable.ic_gofullscreen);
        previewToggle.setContentDescription(LocaleController.getString(
                expanded ? R.string.MainBgCollapsePreview : R.string.MainBgExpandPreview));
        previewCard.setContentDescription(LocaleController.getString(
                expanded ? R.string.MainBgCollapsePreview : R.string.MainBgChooseTitle));
        previewCard.setClipToOutline(!expanded);
        previewCard.setElevation(expanded ? 0f : dpf2(8f));
        previewCard.requestLayout();
        previewCard.invalidate();
    }

    /** Keep the picker reachable even when a short window has no room for a phone preview. */
    private final class WallpaperLayout extends ViewGroup {
        private boolean split;
        private boolean expanded;
        private int restoreScroll;
        private ScrollView scrollTarget;

        void setScrollTarget(ScrollView scroll) {
            scrollTarget = scroll;
        }

        int controlsScrollY() {
            return restoreScroll > 0 ? restoreScroll : (scrollTarget != null ? scrollTarget.getScrollY() : 0);
        }

        WallpaperLayout(Context context) {
            super(context);
            setLayoutDirection(LocaleController.isRTL ? LAYOUT_DIRECTION_RTL : LAYOUT_DIRECTION_LTR);
        }

        @Override
        protected void onMeasure(int widthSpec, int heightSpec) {
            int w = MeasureSpec.getSize(widthSpec), h = MeasureSpec.getSize(heightSpec);
            if (expanded) {
                split = false;
                getChildAt(0).setVisibility(VISIBLE);
                getChildAt(0).measure(exact(w), exact(h));
                setMeasuredDimension(w, h);
                return;
            }
            split = w >= dp(640) || (w >= dp(500) && w > h);
            int pw = split ? Math.min(dp(420), Math.round(w * 0.4f)) : w;
            int ph = split ? h : Math.min(dp(420), Math.min(h - dp(216), Math.round(h * 0.44f)));
            if (ph < dp(174) || pw < dp(160)) {
                split = false;
                ph = 0;
            }
            if (sheetSplitMode != split) {
                sheetSplitMode = split;
                if (controlsPane != null) {
                    controlsPane.post(() -> {
                        if (controlsPane == null) return;
                        controlsPane.invalidateOutline();
                        if (skin != null) skin.update(controlsPane);
                    });
                }
            }
            View preview = getChildAt(0);
            preview.setVisibility(ph == 0 ? GONE : VISIBLE);
            if (ph > 0) preview.measure(exact(pw), exact(ph));
            getChildAt(1).measure(exact(split ? w - pw : w), exact(split ? h : h - ph));
            setMeasuredDimension(w, h);
        }

        private int exact(int size) {
            return MeasureSpec.makeMeasureSpec(size, MeasureSpec.EXACTLY);
        }

        @Override
        protected void onLayout(boolean changed, int l, int t, int r, int b) {
            View preview = getChildAt(0), controls = getChildAt(1);
            boolean rtl = split && LocaleController.isRTL;
            int x = rtl ? getWidth() - preview.getMeasuredWidth() : 0;
            if (preview.getVisibility() == VISIBLE) {
                preview.layout(x, 0, x + preview.getMeasuredWidth(), preview.getMeasuredHeight());
            }
            if (expanded) return;
            int cx = rtl ? 0 : getWidth() - controls.getMeasuredWidth();
            controls.layout(cx, getHeight() - controls.getMeasuredHeight(), cx + controls.getMeasuredWidth(), getHeight());
            if (restoreScroll > 0 && scrollTarget != null) {
                scrollTarget.scrollTo(0, restoreScroll);
                restoreScroll = 0;
            }
        }
    }

    private void refreshScopeSwitches() {
        if (scopeHomeSwitch != null) scopeHomeSwitch.setChecked(MainScreenBackground.isEnabledOnScope(MainScreenBackground.SCOPE_HOME), false);
        if (scopeSettingsSwitch != null) scopeSettingsSwitch.setChecked(MainScreenBackground.isEnabledOnScope(MainScreenBackground.SCOPE_SETTINGS), false);
        if (scopeProfileSwitch != null) scopeProfileSwitch.setChecked(MainScreenBackground.isEnabledOnScope(MainScreenBackground.SCOPE_PROFILE), false);
        if (scopeModSwitch != null) scopeModSwitch.setChecked(MainScreenBackground.isEnabledOnScope(MainScreenBackground.SCOPE_MOD), false);
        if (scopeContactsSwitch != null) scopeContactsSwitch.setChecked(MainScreenBackground.isEnabledOnScope(MainScreenBackground.SCOPE_CONTACTS), false);
        if (scopeChatsSwitch != null) scopeChatsSwitch.setChecked(CustomUiConfig.isWallpaperSyncToChats(), false);
    }

    private void toggleScope(int scope, Switch sw) {
        boolean next = !MainScreenBackground.isEnabledOnScope(scope);
        updatingScope = true;
        try {
            MainScreenBackground.setEnabledOnScope(scope, next);
        } finally {
            updatingScope = false;
        }
        sw.setChecked(next, true);
    }

    private void addWallpaperScopeControls(Context context, LinearLayout panel) {
        LinearLayout scopeCard = createSectionCard(context);
        scopeCard.setPadding(0, dp(14), 0, dp(2));

        TextView scopeTitle = new TextView(context);
        scopeTitle.setText(LocaleController.getString(R.string.MainBgScopeHeader));
        scopeTitle.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14.5f);
        scopeTitle.setTypeface(AndroidUtilities.bold());
        scopeTitle.setGravity(Gravity.START);
        skin.bind(scopeTitle, (v, p) -> v.setTextColor(p.surfaceText()));
        scopeCard.addView(scopeTitle, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 16, 0, 16, 2));

        TextView scopeHint = new TextView(context);
        scopeHint.setText(LocaleController.getString(R.string.MainBgScopeHint));
        scopeHint.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f);
        scopeHint.setGravity(Gravity.START);
        skin.bind(scopeHint, (v, p) -> v.setTextColor(p.surfaceSecondary()));
        scopeCard.addView(scopeHint, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 16, 0, 16, 6));

        scopeHomeSwitch = new Switch(context);
        scopeSettingsSwitch = new Switch(context);
        scopeProfileSwitch = new Switch(context);
        scopeModSwitch = new Switch(context);
        scopeContactsSwitch = new Switch(context);
        scopeChatsSwitch = new Switch(context);
        refreshScopeSwitches();

        scopeCard.addView(createSwitchRow(context, LocaleController.getString(R.string.MainBgScopeHome),
                scopeHomeSwitch, () -> toggleScope(MainScreenBackground.SCOPE_HOME, scopeHomeSwitch)),
                LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));
        scopeCard.addView(createInsetDivider(context, 16, 16, 0, 0));
        scopeCard.addView(createSwitchRow(context, LocaleController.getString(R.string.MainBgScopeSettings),
                scopeSettingsSwitch, () -> toggleScope(MainScreenBackground.SCOPE_SETTINGS, scopeSettingsSwitch)),
                LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));
        scopeCard.addView(createInsetDivider(context, 16, 16, 0, 0));
        scopeCard.addView(createSwitchRow(context, LocaleController.getString(R.string.MainBgScopeProfile),
                scopeProfileSwitch, () -> toggleScope(MainScreenBackground.SCOPE_PROFILE, scopeProfileSwitch)),
                LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));
        scopeCard.addView(createInsetDivider(context, 16, 16, 0, 0));
        scopeCard.addView(createSwitchRow(context, LocaleController.getString(R.string.MainBgScopeMod),
                scopeModSwitch, () -> toggleScope(MainScreenBackground.SCOPE_MOD, scopeModSwitch)),
                LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));
        scopeCard.addView(createInsetDivider(context, 16, 16, 0, 0));
        scopeCard.addView(createSwitchRow(context, LocaleController.getString(R.string.MainBgScopeContacts),
                scopeContactsSwitch, () -> toggleScope(MainScreenBackground.SCOPE_CONTACTS, scopeContactsSwitch)),
                LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));
        scopeCard.addView(createInsetDivider(context, 16, 16, 0, 0));
        scopeCard.addView(createSwitchRow(context, LocaleController.getString(R.string.MainBgScopeChats),
                scopeChatsSwitch, () -> {
                    boolean next = !CustomUiConfig.isWallpaperSyncToChats();
                    CustomUiConfig.setWallpaperSyncToChats(next);
                    scopeChatsSwitch.setChecked(next, true);
                }), LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));

        panel.addView(scopeCard, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 0, 0, 12));
    }

    private void refreshWinterControls() {
        if (winterLightsSwitch != null) winterLightsSwitch.setChecked(LumaWinterLights.isEnabled(), false);
        if (iceLightsSwitch != null) iceLightsSwitch.setChecked(LumaWinterLights.isIcy(), false);
        if (previewCard != null) previewCard.invalidate();
    }

    private void addWinterControls(Context context, LinearLayout panel) {
        winterLightsSwitch = new Switch(context);
        iceLightsSwitch = new Switch(context);
        refreshWinterControls();
        panel.addView(createSwitchRow(context, LocaleController.getString(R.string.LumaWinterLights),
                winterLightsSwitch, () -> {
                    if (isWallpaperEditorActive()) LumaWinterLights.setEnabled(!LumaWinterLights.isEnabled());
                }), LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));
        TextView explanation = new TextView(context);
        explanation.setText(LocaleController.getString(R.string.LumaWinterLightsInfo));
        explanation.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
        explanation.setGravity(Gravity.START);
        skin.bind(explanation, (v, p) -> v.setTextColor(p.surfaceSecondary()));
        panel.addView(explanation, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 16, 0, 16, 8));
        panel.addView(createInsetDivider(context, 16, 16, 0, 0));
        panel.addView(createSwitchRow(context, LocaleController.getString(R.string.LumaWinterLightsIce),
                iceLightsSwitch, () -> {
                    if (isWallpaperEditorActive()) LumaWinterLights.setIcy(!LumaWinterLights.isIcy());
                }), LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));
    }

    private void addWinterPreviewControls(Context context, LinearLayout panel) {
        LinearLayout card = createSectionCard(context);
        card.setPadding(dp(12), dp(12), dp(12), dp(12));
        winterGallery = new WallpaperGallery(context, draft.source, skin.colors().rawAccent(), source -> {
            if (isWallpaperEditorActive() && !applying && getVisibleDialog() == null) selectSource(source);
            winterGallery.select(draft.source);
        }, true);
        skin.bind(winterGallery, (v, p) -> v.updateChrome(p.rawAccent(), p.surface(), p.surfaceText()));
        card.addView(winterGallery, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT,
                LayoutHelper.WRAP_CONTENT, 0, 0, 0, 10));

        winterSnowButton = new BounceTextView(context);
        winterSnowButton.setText(LocaleController.getString(R.string.LumaWinterPreviewSnow));
        winterSnowButton.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        winterSnowButton.setTypeface(AndroidUtilities.bold());
        winterSnowButton.setGravity(Gravity.CENTER);
        winterSnowButton.setMinHeight(dp(48));
        winterSnowButton.setPadding(dp(12), dp(8), dp(12), dp(8));
        winterSnowButton.setFocusable(true);
        skin.bind(winterSnowButton, (view, p) -> {
            int fill = ColorUtils.blendARGB(p.surface(), p.rawAccent(), .13f);
            view.setTextColor(CustomUiDrawHelper.readableText(p.rawAccent(), fill));
            Drawable base = Theme.createSimpleSelectorRoundRectDrawable(dp(14), fill, p.selector(), Color.WHITE);
            GradientDrawable rim = new GradientDrawable();
            rim.setColor(Color.TRANSPARENT);
            rim.setCornerRadius(dp(14));
            rim.setStroke(Math.max(1, dp(0.75f)), ColorUtils.setAlphaComponent(p.rawAccent(), 64));
            view.setBackground(new LayerDrawable(new Drawable[]{base, rim}));
        });
        winterSnowButton.setOnClickListener(v -> {
            if (!applying && isWallpaperEditorActive() && MainScreenBackground.isWinterPreset(draft.source)
                    && previewCard != null && getVisibleDialog() == null) {
                CustomUiDrawHelper.performHaptic(v, false);
                previewCard.snowPreview.startPreview();
            }
        });
        winterSnowButton.setVisibility(MainScreenBackground.isWinterPreset(draft.source) ? View.VISIBLE : View.GONE);
        card.addView(winterSnowButton, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT,
                LayoutHelper.WRAP_CONTENT));
        panel.addView(card, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT,
                LayoutHelper.WRAP_CONTENT, 0, 0, 0, 12));
    }

    private LinearLayout createSwitchRow(Context context, String label, Switch sw, Runnable onToggle) {
        LinearLayout row = new LinearLayout(context);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(16), dp(10), dp(16), dp(10));
        skin.bind(row, (v, p) -> v.setBackground(Theme.createSelectorDrawable(p.selector(), Theme.RIPPLE_MASK_ALL)));

        TextView tv = new TextView(context);
        tv.setText(label);
        tv.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        row.setContentDescription(label);
        skin.bind(tv, (v, p) -> v.setTextColor(p.surfaceText()));
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f);
        row.addView(tv, new LinearLayout.LayoutParams(0, LayoutHelper.WRAP_CONTENT, 1f));
        sw.setClickable(false);
        sw.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        sw.setFocusable(false);
        LinearLayout.LayoutParams params = LayoutHelper.createLinear(37, 20);
        params.setMarginStart(dp(12));
        row.addView(sw, params);
        row.setMinimumHeight(dp(52));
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
            if (onToggle != null) {
                onToggle.run();
            }
        });
        return row;
    }

    private void updateSourceControls() {
        if (winterGallery != null) {
            winterGallery.select(draft.source);
            winterGallery.updateChrome(skin.colors().rawAccent(), skin.colors().surface(), skin.colors().surfaceText());
        }
        boolean winterSource = MainScreenBackground.isWinterPreset(draft.source);
        if (winterSnowButton != null) winterSnowButton.setVisibility(winterSource ? View.VISIBLE : View.GONE);
        if (!winterSource && previewCard != null) previewCard.snowPreview.stopPreview();
        if (actionBar != null) {
            actionBar.setSubtitle(draft.source == MainScreenBackground.SOURCE_CUSTOM_PHOTO
                    ? LocaleController.getString(R.string.AttachPhoto)
                    : WallpaperPreset.nameForSource(draft.source));
        }
        boolean canPreview = draft.source != MainScreenBackground.SOURCE_NONE
                && !MainScreenBackground.isSystemLiveWallpaper(draft.source);
        if (!canPreview && isExpanded()) setExpanded(false);
        if (previewToggle != null) previewToggle.setVisibility(canPreview ? View.VISIBLE : View.GONE);
        if (blurNoteText == null) {
            return;
        }
        final boolean videoBlurUnavailable = MainScreenBackground.isLiveVideo(draft.source)
                && !LiveVideoBackdropView.supportsBlur();
        // Keep the stored blur for photos/other devices instead of silently erasing it.
        blurSlider.setVisibility(videoBlurUnavailable ? View.GONE : View.VISIBLE);
        blurPercentText.setVisibility(videoBlurUnavailable ? View.GONE : View.VISIBLE);
        final boolean showSystemFallback = MainScreenBackground.isSystemLiveWallpaper(draft.source)
                && !MainScreenBackground.isCrossWindowBlurSupported(getParentActivity());
        blurNoteText.setText(LocaleController.getString(videoBlurUnavailable
                ? R.string.LumaVideoBlurUnavailable : R.string.MainBgSystemBlurFallbackHint));
        blurNoteText.setVisibility(videoBlurUnavailable || showSystemFallback ? View.VISIBLE : View.GONE);
    }

    private void showBackgroundSourcePicker() {
        if (applying || !isWallpaperEditorActive() || getVisibleDialog() != null) return;
        showDialog(new BackgroundSourcePickerSheet(getParentActivity()));
    }

    private void openGalleryPicker() {
        try {
            Intent intent = new Intent(Intent.ACTION_GET_CONTENT);
            intent.addCategory(Intent.CATEGORY_OPENABLE);
            intent.setType("image/*");
            startActivityForResult(intent, REQUEST_PICK_BACKGROUND);
        } catch (Exception e) {
            FileLog.e(e);
        }
    }

    private void openLiveVideoPicker() {
        try {
            Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
            intent.addCategory(Intent.CATEGORY_OPENABLE);
            intent.setType("video/*");
            intent.putExtra(Intent.EXTRA_MIME_TYPES, new String[]{"video/mp4", "video/webm", "video/quicktime", "video/x-matroska", "video/*"});
            startActivityForResult(intent, REQUEST_PICK_LIVE_VIDEO);
        } catch (Exception e) {
            try {
                Intent fallback = new Intent(Intent.ACTION_GET_CONTENT);
                fallback.addCategory(Intent.CATEGORY_OPENABLE);
                fallback.setType("video/*");
                startActivityForResult(fallback, REQUEST_PICK_LIVE_VIDEO);
            } catch (Exception e2) {
                FileLog.e(e2);
            }
        }
    }

    private static void openSystemLiveWallpaperChooser(Activity activity) {
        if (activity == null) return;
        try {
            Intent chooser = new Intent(WallpaperManager.ACTION_LIVE_WALLPAPER_CHOOSER);
            if (chooser.resolveActivity(activity.getPackageManager()) != null) {
                activity.startActivity(chooser);
                return;
            }
        } catch (Throwable ignored) {
        }
        try {
            Intent setWallpaper = new Intent(Intent.ACTION_SET_WALLPAPER);
            activity.startActivity(Intent.createChooser(setWallpaper, LocaleController.getString(R.string.MainBgSystemLiveTitle)));
        } catch (Throwable e) {
            FileLog.e(e);
        }
    }

    @Override
    public void onActivityResultFragment(int requestCode, int resultCode, Intent data) {
        if (resultCode != Activity.RESULT_OK || data == null || data.getData() == null) {
            return;
        }
        if (requestCode != REQUEST_PICK_LIVE_VIDEO && requestCode != REQUEST_PICK_BACKGROUND) return;
        int request = draft.beginImport();
        // Picker results can arrive before onResume; only a closed or superseded editor is stale.
        MainScreenBackground.DraftImportOwner owner = () -> {
            Activity activity = getParentActivity();
            if (!draft.isCurrentImport(request) || applying || isFinished || isFinishing()
                    || activity == null || activity.isFinishing() || activity.isDestroyed()) return false;
            if (WallpaperDraft.MEDIA_FILES.acquire(draft)) return true;
            Toast.makeText(activity, LocaleController.getString(R.string.MainBgDraftInUse), Toast.LENGTH_SHORT).show();
            return false;
        };
        // Check before reading as well as right before publishing the chosen file.
        if (!owner.isCurrent()) return;
        Uri uri = data.getData();
        if (requestCode == REQUEST_PICK_LIVE_VIDEO || (requestCode == REQUEST_PICK_BACKGROUND && MainScreenBackground.isVideoUri(getParentActivity(), uri))) {
            MainScreenBackground.saveDraftVideoFromUri(getParentActivity(), uri, owner, thumb -> {
                if (thumb != null) {
                    previewMedia(MainScreenBackground.SOURCE_LIVE_VIDEO, thumb);
                } else if (getParentActivity() != null) {
                    Toast.makeText(getParentActivity(), LocaleController.getString(R.string.MainBgVideoImportError), Toast.LENGTH_SHORT).show();
                }
            });
        } else if (requestCode == REQUEST_PICK_BACKGROUND) {
            MainScreenBackground.saveDraftPhotoFromUri(uri, owner, bitmap -> {
                if (bitmap != null) {
                    previewMedia(MainScreenBackground.SOURCE_CUSTOM_PHOTO, bitmap);
                } else if (getParentActivity() != null) {
                    Toast.makeText(getParentActivity(), LocaleController.getString(R.string.MainBgPhotoImportError), Toast.LENGTH_SHORT).show();
                }
            });
        }
    }

    private void selectSource(int source) {
        if (draft.selectSource(source, false)) {
            if (previewCard != null) previewCard.snowPreview.stopPreview();
            loadDraftBaseAndRefresh();
        }
    }

    private void previewMedia(int source, Bitmap bitmap) {
        cancelPendingPreview();
        previewRenderToken.incrementAndGet();
        draft.selectSource(source, true);
        draftBaseBitmap = bitmap;
        updateSourceControls();
        if (previewCard != null) {
            previewCard.setRenderedBitmap(null);
            previewCard.syncLiveSource();
            requestPreviewRender();
        }
        requestThumbnailsRender();
    }

    private void loadDraftBaseAndRefresh() {
        cancelPendingPreview();
        int source = draft.source;
        int token = previewRenderToken.incrementAndGet();
        boolean useDraft = draft.newMedia;
        draftBaseBitmap = null;
        updateSourceControls();
        if (previewCard != null) {
            previewCard.setRenderedBitmap(null);
            previewCard.syncLiveSource();
        }
        if (source == MainScreenBackground.SOURCE_NONE) {
            requestThumbnailsRender();
            return;
        }
        Utilities.globalQueue.postRunnable(() -> {
            if (token != previewRenderToken.get()) return;
            // Keep the entire ridge for landscape mode. Live scenes only need a style swatch.
            boolean mountain = source == MainScreenBackground.SOURCE_PRESET_MOUNTAINS;
            boolean live = MainScreenBackground.isOrbitalScene(source);
            Bitmap loaded = MainScreenBackground.loadBaseBitmap(source, useDraft,
                    mountain ? 1344 : live ? 240 : 720, mountain ? 1584 : live ? 360 : 1280);
            AndroidUtilities.runOnUIThread(() -> {
                if (draft.source != source || token != previewRenderToken.get()) {
                    return;
                }
                draftBaseBitmap = loaded;
                if (!MainScreenBackground.isProceduralLive(source)) {
                    requestPreviewRender();
                }
                requestThumbnailsRender();
            });
        });
    }

    private void cancelPendingPreview() {
        if (!staticPreviewPending) return;
        AndroidUtilities.cancelRunOnUIThread(delayedStaticPreview);
        staticPreviewPending = false;
    }

    private void requestPreviewRender() {
        if (previewCard == null || isFinished || isFinishing()) return;
        if (draft.source == MainScreenBackground.SOURCE_NONE) {
            previewCard.setRenderedBitmap(null);
            return;
        }
        if (MainScreenBackground.isProceduralLive(draft.source)) {
            previewCard.syncLiveSource();
            return;
        }
        if (MainScreenBackground.isLiveVideo(draft.source)) previewCard.syncLiveSource();
        // The outstanding load will render with the latest slider values.
        if (draftBaseBitmap == null || draftBaseBitmap.isRecycled()) return;
        previewRenderToken.incrementAndGet();
        cancelPendingPreview();
        if (sliderInteracting) {
            // Skip intermediate stops during a fast drag. Release flushes the last value.
            staticPreviewPending = true;
            AndroidUtilities.runOnUIThread(delayedStaticPreview, 60);
        } else {
            renderStaticPreview();
        }
    }

    private void renderStaticPreview() {
        staticPreviewPending = false;
        Bitmap base = draftBaseBitmap;
        if (base == null || base.isRecycled() || isFinished || isFinishing()) return;
        int token = previewRenderToken.get();
        int blur = draft.blur;
        int style = draft.style;
        boolean zoom = draft.zoom;
        int w = previewCard.getWidth(), h = previewCard.getHeight();
        if (w < 2 || h < 2) return;
        int maxEdge = style != MainScreenBackground.STYLE_NORMAL ? MainScreenBackground.GLASS_MAX_EDGE
                : isExpanded() ? 1600 : 960;
        float scale = Math.min(1f, maxEdge / (float) Math.max(w, h));
        int photoStyle = MainScreenBackground.isSystemLiveWallpaper(draft.source) ? MainScreenBackground.STYLE_NORMAL : style;
        int targetW = Math.max(2, Math.round(w * scale)), targetH = Math.max(2, Math.round(h * scale));
        Utilities.globalQueue.postRunnable(() -> {
            if (previewRenderToken.get() != token) {
                return;
            }
            Bitmap rendered = MainScreenBackground.renderWallpaperBase(base, targetW, targetH, blur, photoStyle, zoom);
            AndroidUtilities.runOnUIThread(() -> {
                if (previewRenderToken.get() == token && previewCard != null) {
                    previewCard.setRenderedBitmap(rendered);
                } else if (rendered != null && rendered != base) {
                    rendered.recycle();
                }
            });
        });
    }

    private void requestThumbnailsRender() {
        if (stylePicker != null) {
            stylePicker.renderSamples(draft.source == MainScreenBackground.SOURCE_SYSTEM_LIVE ? null : draftBaseBitmap);
        }
    }

    /**
     * Native Telegram BottomSheet source picker (APK, Video, Photo, System Live Wallpaper, Presets).
     */
    private class BackgroundSourcePickerSheet extends BottomSheet {
        private final boolean dark;
        private final int groupFill;
        private final int rawAccent;
        private final int activeTintAlpha;

        private boolean acceptsSelection() {
            return !isDismissed() && isShowing() && !applying && isWallpaperEditorActive()
                    && getParentActivity() == AndroidUtilities.findActivity(getContext());
        }

        BackgroundSourcePickerSheet(Context context) {
            super(context, false, Theme.getWindowsProvider(MainScreenStyleActivity.this.getResourceProvider()));
            fixNavigationBar();
            DialogCapturePolicy.inherit(this, context);

            int surface = ColorUtils.setAlphaComponent(getThemedColor(Theme.key_dialogBackground), 255);
            double surfaceLum = ColorUtils.calculateLuminance(surface);
            dark = surfaceLum <= 0.45;
            boolean oled = surfaceLum <= 0.012;
            groupFill = ColorUtils.blendARGB(surface, dark ? Color.WHITE : Color.BLACK,
                    oled ? 0.08f : dark ? 0.055f : 0.032f);
            int rawText = getThemedColor(Theme.key_dialogTextBlack);
            int titleColor = CustomUiDrawHelper.readableText(rawText, surface);
            int textPrimary = CustomUiDrawHelper.readableText(rawText, groupFill);
            int textSecondary = CustomUiDrawHelper.readableText(getThemedColor(Theme.key_dialogTextGray3), groupFill);
            int rawAccentColor = CustomUiConfig.getEffectiveAccent(
                    getThemedColor(Theme.key_featuredStickers_addButton));
            rawAccent = ColorUtils.setAlphaComponent(rawAccentColor, 255);
            activeTintAlpha = dark ? 30 : 18;
            int accent = CustomUiDrawHelper.readableText(rawAccent, groupFill);
            int iconColor = CustomUiDrawHelper.readableText(getThemedColor(Theme.key_dialogIcon), groupFill);
            int redColor = CustomUiDrawHelper.readableText(getThemedColor(Theme.key_text_RedRegular), groupFill);
            int dividerColor = ColorUtils.setAlphaComponent(textPrimary, dark ? 28 : 18);

            setCanDismissWithSwipe(false);
            NestedScrollView scroll = new NestedScrollView(context);
            scroll.setVerticalScrollBarEnabled(false);

            LinearLayout root = new LinearLayout(context);
            root.setOrientation(LinearLayout.VERTICAL);
            root.setLayoutDirection(LocaleController.isRTL ? View.LAYOUT_DIRECTION_RTL : View.LAYOUT_DIRECTION_LTR);
            root.setPadding(dp(18), dp(10), dp(18), dp(20));

            if (!(CustomUiConfig.isCustomMode() && CustomUiConfig.isSheetDragHandle())) {
                View handle = new View(context);
                GradientDrawable handleBg = new GradientDrawable();
                handleBg.setCornerRadius(dp(2));
                handleBg.setColor(ColorUtils.setAlphaComponent(
                        CustomUiDrawHelper.readableText(getThemedColor(Theme.key_dialogTextGray3), surface), 80));
                handle.setBackground(handleBg);
                root.addView(handle, LayoutHelper.createLinear(36, 4, Gravity.CENTER_HORIZONTAL, 0, 0, 0, 12));
            }

            TextView title = new TextView(context);
            title.setText(LocaleController.getString(R.string.MainBgChooseTitle));
            title.setTextColor(titleColor);
            title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 19);
            title.setLetterSpacing(-0.015f);
            title.setTypeface(AndroidUtilities.bold());
            title.setGravity(Gravity.START);
            root.addView(title, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 0, 0, 14));

            root.addView(new WallpaperGallery(context, draft.source, accent, source -> {
                if (!acceptsSelection()) return;
                selectSource(source);
                dismiss();
            }), LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 0, 0, 16));

            LinearLayout actionGroup = new LinearLayout(context);
            actionGroup.setOrientation(LinearLayout.VERTICAL);
            actionGroup.setLayoutDirection(LocaleController.isRTL ? View.LAYOUT_DIRECTION_RTL : View.LAYOUT_DIRECTION_LTR);
            final float groupRadius = dpf2(16f);
            GradientDrawable groupBg = new GradientDrawable();
            groupBg.setCornerRadius(groupRadius);
            groupBg.setColor(groupFill);
            groupBg.setStroke(Math.max(1, dp(0.75f)),
                    ColorUtils.setAlphaComponent(dark ? Color.WHITE : Color.BLACK, oled ? 32 : dark ? 26 : 18));
            actionGroup.setBackground(groupBg);
            actionGroup.setOutlineProvider(new ViewOutlineProvider() {
                @Override
                public void getOutline(View view, Outline outline) {
                    outline.setRoundRect(0, 0, view.getWidth(), view.getHeight(), groupRadius);
                }
            });
            actionGroup.setClipToOutline(true);

            // 1. Choose Photo
            boolean photoActive = draft.source == MainScreenBackground.SOURCE_CUSTOM_PHOTO;
            actionGroup.addView(createActionRow(context, R.drawable.msg_gallery, iconColor, textPrimary, textSecondary,
                    false, photoActive, LocaleController.getString(R.string.MainBgChoosePhoto), null, () -> {
                        dismiss();
                        openGalleryPicker();
                    }));
            actionGroup.addView(createDivider(context, dividerColor));

            // 2. Import Video (MP4 / WebM)
            boolean videoActive = draft.source == MainScreenBackground.SOURCE_LIVE_VIDEO;
            actionGroup.addView(createActionRow(context, R.drawable.msg_video, iconColor, textPrimary, textSecondary,
                    false, videoActive, LocaleController.getString(R.string.MainBgImportLiveVideo), null, () -> {
                        dismiss();
                        openLiveVideoPicker();
                    }));
            actionGroup.addView(createDivider(context, dividerColor));

            // 3. System Live Wallpaper + Chooser button
            boolean sysActive = draft.source == MainScreenBackground.SOURCE_SYSTEM_LIVE;
            ImageView sysIcon = new ImageView(context);
            sysIcon.setImageResource(R.drawable.msg_theme);
            sysIcon.setColorFilter(new PorterDuffColorFilter(iconColor, PorterDuff.Mode.SRC_IN));

            LinearLayout sysTexts = new LinearLayout(context);
            sysTexts.setOrientation(LinearLayout.VERTICAL);
            TextView sysTitle = new TextView(context);
            sysTitle.setText(LocaleController.getString(R.string.MainBgSystemLiveTitle));
            sysTitle.setTextColor(sysActive ? accent : textPrimary);
            sysTitle.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f);
            LinearLayout sysTitleRow = new LinearLayout(context);
            sysTitleRow.setOrientation(LinearLayout.HORIZONTAL);
            sysTitleRow.setGravity(Gravity.CENTER_VERTICAL | Gravity.START);
            sysTitleRow.addView(sysTitle, new LinearLayout.LayoutParams(0, LayoutHelper.WRAP_CONTENT, 1f));
            if (sysActive) {
                int sysRowBase = ColorUtils.compositeColors(
                        ColorUtils.setAlphaComponent(accent, activeTintAlpha), surface);
                LinearLayout.LayoutParams dotLp = new LinearLayout.LayoutParams(dp(14), dp(14));
                dotLp.setMarginStart(dp(8));
                sysTitleRow.addView(createActiveSourceDot(context,
                        CustomUiDrawHelper.ensureContrast(rawAccent, sysRowBase, 3.0)), dotLp);
            }
            sysTexts.addView(sysTitleRow, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));

            TextView sysSub = new TextView(context);
            sysSub.setText(LocaleController.getString(R.string.MainBgSystemLiveSub));
            sysSub.setTextColor(textSecondary);
            sysSub.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
            sysTexts.addView(sysSub);

            BounceTextView pickSysBtn = new BounceTextView(context);
            pickSysBtn.setText(LocaleController.getString(R.string.MainBgSystemLiveChooseBtn));
            int chipFill = ColorUtils.blendARGB(groupFill, accent, dark ? 0.18f : 0.11f);
            pickSysBtn.setTextColor(CustomUiDrawHelper.readableText(accent, chipFill));
            pickSysBtn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f);
            pickSysBtn.setTypeface(AndroidUtilities.bold());
            pickSysBtn.setFocusable(true);
            pickSysBtn.setMinHeight(dp(48));
            pickSysBtn.setGravity(Gravity.CENTER);
            pickSysBtn.setPadding(dp(12), dp(6), dp(12), dp(6));
            pickSysBtn.setOnClickListener(v -> {
                if (!acceptsSelection()) return;
                CustomUiDrawHelper.performHaptic(v, false);
                selectSource(MainScreenBackground.SOURCE_SYSTEM_LIVE);
                dismiss();
                openSystemLiveWallpaperChooser(getParentActivity());
            });
            sysTitle.setGravity(LocaleController.isRTL ? Gravity.RIGHT : Gravity.LEFT);
            sysSub.setGravity(LocaleController.isRTL ? Gravity.RIGHT : Gravity.LEFT);
            LumaSourceActionRow sysRow = new LumaSourceActionRow(context, sysIcon, sysTexts, sysTitle, pickSysBtn);
            sysRow.setSelected(draft.source == MainScreenBackground.SOURCE_SYSTEM_LIVE);
            sysRow.setPadding(dp(14), dp(11), dp(14), dp(11));
            sysRow.setContentDescription(sysTitle.getText() + ". " + sysSub.getText());
            sysRow.setBackground(Theme.createSelectorDrawable(getThemedColor(Theme.key_listSelector), Theme.RIPPLE_MASK_ALL));

            sysRow.setOnClickListener(v -> {
                if (!acceptsSelection()) return;
                selectSource(MainScreenBackground.SOURCE_SYSTEM_LIVE);
                dismiss();
            });
            actionGroup.addView(sysRow, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));
            actionGroup.addView(createDivider(context, dividerColor));

            actionGroup.addView(createActionRow(context, R.drawable.msg_delete, redColor, redColor, textSecondary,
                    true, false, LocaleController.getString(R.string.MainBgReset), null, () -> {
                        selectSource(MainScreenBackground.SOURCE_NONE);
                        dismiss();
                    }));

            root.addView(actionGroup, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));
            scroll.addView(root, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));
            setCustomView(scroll);
        }

        private LinearLayout.LayoutParams iconBadgeLayout() {
            LinearLayout.LayoutParams icon = LayoutHelper.createLinear(38, 38);
            icon.setMarginEnd(dp(12));
            return icon;
        }

        private View createDivider(Context context, int color) {
            View v = new View(context);
            v.setBackgroundColor(color);
            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                    LayoutHelper.MATCH_PARENT, Math.max(1, dp(0.65f)));
            params.setMarginStart(dp(64));
            params.setMarginEnd(dp(14));
            v.setLayoutParams(params);
            return v;
        }

        private View createActiveSourceDot(Context context, int color) {
            View dot = new View(context);
            dot.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            GradientDrawable halo = new GradientDrawable();
            halo.setShape(GradientDrawable.OVAL);
            halo.setColor(ColorUtils.setAlphaComponent(color, dark ? 52 : 34));
            halo.setStroke(Math.max(1, dp(0.75f)), ColorUtils.setAlphaComponent(color, dark ? 96 : 68));
            GradientDrawable core = new GradientDrawable();
            core.setShape(GradientDrawable.OVAL);
            core.setColor(color);
            LayerDrawable layer = new LayerDrawable(new Drawable[]{halo, core});
            int inset = dp(3.5f);
            layer.setLayerInset(1, inset, inset, inset, inset);
            dot.setBackground(layer);
            return dot;
        }

        private View createActionRow(Context context, int iconRes, int iconColor, int titleColor, int subColor,
                                     boolean destructive, boolean active, String title, String sub, Runnable onClick) {
            LinearLayout row = new LinearLayout(context);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setFocusable(true);
            row.setSelected(active);
            row.setMinimumHeight(dp(60));
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(dp(14), dp(11), dp(14), dp(11));
            int rowBase = active
                    ? ColorUtils.compositeColors(ColorUtils.setAlphaComponent(rawAccent, activeTintAlpha), groupFill)
                    : groupFill;
            Drawable selector = Theme.createSelectorDrawable(getThemedColor(Theme.key_listSelector), Theme.RIPPLE_MASK_ALL);
            if (active) {
                GradientDrawable activeTint = new GradientDrawable();
                activeTint.setColor(ColorUtils.setAlphaComponent(rawAccent, activeTintAlpha));
                row.setBackground(new LayerDrawable(new Drawable[]{activeTint, selector}));
            } else {
                row.setBackground(selector);
            }

            ImageView iv = new ImageView(context);
            iv.setImageResource(iconRes);
            iv.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
            final int badgePad = dp(8);
            iv.setPadding(badgePad, badgePad, badgePad, badgePad);
            GradientDrawable badgeBg = new GradientDrawable();
            badgeBg.setCornerRadius(dpf2(11.5f));
            int badgeFill = destructive
                    ? ColorUtils.blendARGB(groupFill, iconColor, dark ? 0.18f : 0.10f)
                    : active
                            ? ColorUtils.blendARGB(groupFill, rawAccent, dark ? 0.22f : 0.14f)
                            : ColorUtils.blendARGB(groupFill, dark ? Color.WHITE : Color.BLACK, dark ? 0.08f : 0.045f);
            int badgeRim = destructive
                    ? ColorUtils.setAlphaComponent(iconColor, dark ? 96 : 64)
                    : active
                            ? ColorUtils.setAlphaComponent(rawAccent, dark ? 116 : 82)
                            : ColorUtils.setAlphaComponent(dark ? Color.WHITE : Color.BLACK, dark ? 38 : 20);
            badgeBg.setColor(badgeFill);
            badgeBg.setStroke(Math.max(1, dp(SettingsCardTransparency.CARD_RIM_DP)), badgeRim);
            iv.setBackground(badgeBg);
            iv.setColorFilter(new PorterDuffColorFilter(
                    CustomUiDrawHelper.readableText(active && !destructive ? rawAccent : iconColor, badgeFill),
                    PorterDuff.Mode.SRC_IN));
            row.addView(iv, iconBadgeLayout());

            LinearLayout col = new LinearLayout(context);
            col.setOrientation(LinearLayout.VERTICAL);
            TextView tv = new TextView(context);
            tv.setText(title);
            tv.setTextColor(active && !destructive ? CustomUiDrawHelper.readableText(rawAccent, rowBase) : titleColor);
            tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f);
            tv.setTypeface(AndroidUtilities.bold());
            tv.setGravity(LocaleController.isRTL ? Gravity.RIGHT : Gravity.LEFT);
            col.addView(tv);
            if (!TextUtils.isEmpty(sub)) {
                TextView stv = new TextView(context);
                stv.setText(sub);
                stv.setTextColor(subColor);
                stv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
                stv.setGravity(LocaleController.isRTL ? Gravity.RIGHT : Gravity.LEFT);
                // Long source names and Russian hints remain useful at larger font scales.
                stv.setMaxLines(3);
                stv.setEllipsize(TextUtils.TruncateAt.END);
                col.addView(stv);
            }
            row.addView(col, new LinearLayout.LayoutParams(0, LayoutHelper.WRAP_CONTENT, 1f));
            if (active && !destructive) {
                LinearLayout.LayoutParams dotLp = new LinearLayout.LayoutParams(dp(14), dp(14));
                dotLp.setMarginStart(dp(10));
                dotLp.setMarginEnd(dp(4));
                row.addView(createActiveSourceDot(context,
                        CustomUiDrawHelper.ensureContrast(rawAccent, rowBase, 3.0)), dotLp);
            }
            row.setOnClickListener(v -> {
                if (acceptsSelection()) onClick.run();
            });
            return row;
        }
    }

    private int readabilityLevel = -1;

    private void updateReadabilityHint() {
        if (readabilityHint == null) return;
        final int level = isExpanded() ? 0 : WallpaperReadability.warningLevel(draft.source, draft.transparency, draft.blur);
        if (level == readabilityLevel) return;
        readabilityLevel = level;
        readabilityHint.post(() -> {
            if (readabilityHint == null) return;
            if (readabilityLevel == 0) {
                readabilityHint.setVisibility(View.GONE);
                return;
            }
            int bg = readabilityLevel == 2 ? 0xE64A1D1D : 0xDE2C2416;
            int stroke = readabilityLevel == 2 ? 0x70FFB4B4 : 0x62FFDF9B;
            int fg = readabilityLevel == 2 ? 0xFFFFB4B4 : 0xFFFFDF9B;
            GradientDrawable pill = (GradientDrawable) readabilityHint.getBackground();
            pill.setColor(bg);
            pill.setStroke(Math.max(1, dp(0.75f)), stroke);
            readabilityHint.setTextColor(fg);
            readabilityHint.setText(LocaleController.getString(
                    readabilityLevel == 2 ? R.string.LumaReadabilitySevere : R.string.LumaReadabilityWarn));
            readabilityHint.setVisibility(View.VISIBLE);
        });
    }

    private class PreviewCardView extends FrameLayout {
        private Bitmap renderedBitmap;
        private final LiveWallpaperRenderer previewLiveRenderer = new LiveWallpaperRenderer();
        private final LiveVideoBackdropView liveVideoView;
        private final LiveProceduralBackdropView liveProceduralView;
        private boolean playbackActive;
        private final WinterPreviewSnow snowPreview = new WinterPreviewSnow(this);
        private boolean resumed = true;
        private final Paint bmpPaint = new Paint(Paint.FILTER_BITMAP_FLAG | Paint.ANTI_ALIAS_FLAG);
        private final Paint uiPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final TextPaint titlePaint = new TextPaint(Paint.ANTI_ALIAS_FLAG);
        private String title = "";
        private final Paint borderPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint bezelPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint notchPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private static final float PREVIEW_RADIUS_DP = 24f;
        private final float previewRadiusPx;
        private final Rect srcRect = new Rect();
        private final RectF dstRect = new RectF();
        private final RectF tmpRect = new RectF();
        private final int touchSlop;
        private VelocityTracker velocityTracker;
        private boolean dragged;

        private final int[] avatarColors = {0xFF5B9BD5, 0xFFE67E22, 0xFF2ECC71, 0xFF9B59B6, 0xFFE74C3C, 0xFF1ABC9C};

        PreviewCardView(Context context) {
            super(context);
            setWillNotDraw(false);
            previewRadiusPx = dpf2(PREVIEW_RADIUS_DP);
            titlePaint.setTextSize(dpf2(11.5f));
            titlePaint.setTypeface(AndroidUtilities.bold());
            touchSlop = ViewConfiguration.get(context).getScaledTouchSlop();
            setOutlineProvider(new ViewOutlineProvider() {
                @Override
                public void getOutline(View view, Outline outline) {
                    float r = Math.min(previewRadiusPx, Math.min(view.getWidth(), view.getHeight()) * 0.5f);
                    outline.setRoundRect(0, 0, view.getWidth(), view.getHeight(), r);
                }
            });
            setClipToOutline(true);
            setElevation(dpf2(8f));

            liveVideoView = new LiveVideoBackdropView(context);
            liveVideoView.setVisibility(GONE);
            addView(liveVideoView, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.MATCH_PARENT));

            liveProceduralView = new LiveProceduralBackdropView(context, previewLiveRenderer);
            liveProceduralView.setVisibility(GONE);
            addView(liveProceduralView, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.MATCH_PARENT));

            borderPaint.setStyle(Paint.Style.STROKE);
            borderPaint.setStrokeWidth(dpf2(1f));
            bezelPaint.setStyle(Paint.Style.STROKE);
            bezelPaint.setStrokeWidth(Math.max(1f, dpf2(0.75f)));
        }

        void syncLiveSource() {
            if (MainScreenBackground.isLiveVideo(draft.source)) {
                File f = draft.newMedia && MainScreenBackground.getDraftLiveVideoFile().exists()
                        ? MainScreenBackground.getDraftLiveVideoFile()
                        : MainScreenBackground.getLiveVideoFile();
                if (f != null && f.exists()) {
                    if (liveVideoView.getVisibility() != VISIBLE) {
                        liveVideoView.setVisibility(VISIBLE);
                    }
                    liveVideoView.setVideoConfig(f, draft.zoom, draft.blur);
                    liveVideoView.setPlaybackActive(playbackActive);
                } else {
                    liveVideoView.releasePlayer();
                    liveVideoView.setVisibility(GONE);
                }
            } else if (liveVideoView.getVisibility() == VISIBLE) {
                liveVideoView.setPlaybackActive(false);
                liveVideoView.setVideoConfig(null, false, 0);
                liveVideoView.setVisibility(GONE);
            }

            if (MainScreenBackground.isProceduralLive(draft.source)) {
                if (liveProceduralView.getVisibility() != VISIBLE) {
                    liveProceduralView.setVisibility(VISIBLE);
                }
                liveProceduralView.setConfig(draft.source, draft.blur, draft.style, draft.zoom, draft.newMedia);
                liveProceduralView.setAnimating(playbackActive);
            } else {
                liveProceduralView.setAnimating(false);
                liveProceduralView.setVisibility(GONE);
            }
            invalidate();
        }

        @Override
        protected void onVisibilityChanged(View changedView, int visibility) {
            super.onVisibilityChanged(changedView, visibility);
            if (liveVideoView != null && liveProceduralView != null) setPlaybackActive(resumed);
        }

        @Override
        protected void onAttachedToWindow() {
            super.onAttachedToWindow();
            setPlaybackActive(resumed);
        }

        @Override
        protected void onDetachedFromWindow() {
            snowPreview.stopPreview();
            finishSwipe(false);
            super.onDetachedFromWindow();
        }

        void setPlaybackActive(boolean active) {
            resumed = active;
            active = resumed && isShown();
            playbackActive = active;
            if (!active && snowPreview != null) snowPreview.stopPreview();
            liveVideoView.setPlaybackActive(active && MainScreenBackground.isLiveVideo(draft.source));
            liveProceduralView.setAnimating(active && MainScreenBackground.isProceduralLive(draft.source));
            if (active) {
                previewLiveRenderer.resetClock();
                invalidate();
            }
        }

        void releaseLiveVideo() {
            liveVideoView.releasePlayer();
        }

        void setRenderedBitmap(Bitmap bmp) {
            this.renderedBitmap = bmp;
            invalidate();
        }

        @Override
        protected void onSizeChanged(int w, int h, int oldw, int oldh) {
            super.onSizeChanged(w, h, oldw, oldh);
            if (draftBaseBitmap != null && !MainScreenBackground.isProceduralLive(draft.source)) {
                requestPreviewRender();
            }
            updateTitle();
        }

        void updateTitle() {
            title = TextUtils.ellipsize(MainScreenBackground.getClientTitle(), titlePaint,
                    getWidth() * 0.84f, TextUtils.TruncateAt.END).toString();
        }

        private float previewLastX;
        private float previewLastY;

        @Override
        public boolean onTouchEvent(MotionEvent event) {
            int action = event.getActionMasked();
            float w = Math.max(1f, getWidth());
            float h = Math.max(1f, getHeight());
            if (action == MotionEvent.ACTION_DOWN) {
                finishSwipe(false);
                velocityTracker = VelocityTracker.obtain();
                velocityTracker.addMovement(event);
                if (getParent() != null) getParent().requestDisallowInterceptTouchEvent(true);
                previewLastX = event.getX();
                previewLastY = event.getY();
                dragged = false;
                return true;
            }
            if (velocityTracker == null) return true;
            if (action == MotionEvent.ACTION_CANCEL || action == MotionEvent.ACTION_POINTER_DOWN) {
                finishSwipe(false);
                return true;
            }
            velocityTracker.addMovement(event);
            if (action == MotionEvent.ACTION_MOVE || action == MotionEvent.ACTION_UP) {
                float dxStep = event.getX() - previewLastX;
                float dyStep = event.getY() - previewLastY;
                if (dragged || Math.hypot(dxStep, dyStep) > touchSlop) {
                    dragged = true;
                    previewLastX = event.getX();
                    previewLastY = event.getY();
                    previewLiveRenderer.onTouchSwipe(event.getX() / w, event.getY() / h,
                            -dxStep / (w * 0.56f), -dyStep / (h * 0.72f));
                    invalidateMotion();
                }
            }
            if (action == MotionEvent.ACTION_UP) {
                finishSwipe(dragged);
                if (!dragged) {
                    previewLiveRenderer.onTap(event.getX() / w, event.getY() / h);
                    invalidateMotion();
                    performClick();
                }
            }
            return true;
        }

        private void invalidateMotion() {
            if (liveProceduralView.getVisibility() == VISIBLE) liveProceduralView.invalidate();
            else invalidate();
        }

        private void finishSwipe(boolean fling) {
            if (velocityTracker == null) return;
            float vx = 0f, vy = 0f;
            if (fling) {
                // Match the drag and fling response in DialogsActivity.
                velocityTracker.computeCurrentVelocity(1000);
                vx = -velocityTracker.getXVelocity() / (Math.max(1, getWidth()) * 1.15f);
                vy = -velocityTracker.getYVelocity() / (Math.max(1, getHeight()) * 1.35f);
            }
            velocityTracker.recycle();
            velocityTracker = null;
            if (getParent() != null) getParent().requestDisallowInterceptTouchEvent(false);
            if (dragged) {
                previewLiveRenderer.onTouchRelease(vx, vy);
                invalidateMotion();
            }
        }

        @Override
        protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
            if (isExpanded()) {
                super.onMeasure(widthMeasureSpec, heightMeasureSpec);
                return;
            }
            int availW = MeasureSpec.getSize(widthMeasureSpec);
            int availH = MeasureSpec.getSize(heightMeasureSpec);
            DisplayMetrics dm = getResources().getDisplayMetrics();
            float rawRatio = dm.heightPixels > 0 ? dm.widthPixels / (float) dm.heightPixels : (9f / 19f);
            float deviceRatio = Math.max(0.46f, Math.min(0.60f, Math.min(rawRatio, 1f / Math.max(1f, rawRatio))));
            float targetRatio = Math.min(0.82f, Math.max(deviceRatio, dp(146) / (float) Math.max(1, availH)));
            int w;
            int h;
            if (availH > 0 && availW > 0) {
                if (availW / (float) availH > targetRatio) {
                    h = availH;
                    w = Math.round(h * targetRatio);
                } else {
                    w = availW;
                    h = Math.round(w / targetRatio);
                }
            } else {
                w = availW;
                h = availH;
            }
            super.onMeasure(
                    MeasureSpec.makeMeasureSpec(w, MeasureSpec.EXACTLY),
                    MeasureSpec.makeMeasureSpec(h, MeasureSpec.EXACTLY)
            );
        }

        @Override
        protected void dispatchDraw(@NonNull Canvas canvas) {
            int w = getWidth();
            int h = getHeight();
            if (w <= 0 || h <= 0) {
                super.dispatchDraw(canvas);
                return;
            }

            int themeBg = skin.colors().surface();
            float px = 0f, py = 0f;

            if (draft.source != MainScreenBackground.SOURCE_NONE) {
                updateReadabilityHint();
                if (liveVideoView.getVisibility() == VISIBLE) liveVideoView.setPlaybackActive(playbackActive);
                boolean showProcedural = liveProceduralView.getVisibility() == VISIBLE;
                boolean drawVideo = liveVideoView.getVisibility() == VISIBLE && liveVideoView.canDrawVideo();
                boolean moving = !showProcedural && playbackActive && previewLiveRenderer.stepPhysics();
                if (!showProcedural && !liveVideoView.isShowingVideo()) {
                    if (renderedBitmap != null && !renderedBitmap.isRecycled()) {
                        srcRect.set(0, 0, renderedBitmap.getWidth(), renderedBitmap.getHeight());
                        boolean normal = draft.style == MainScreenBackground.STYLE_NORMAL;
                        px = normal ? previewLiveRenderer.getParallaxX() : previewLiveRenderer.cameraX();
                        py = normal ? previewLiveRenderer.getParallaxY() : previewLiveRenderer.cameraY();
                        MainScreenBackground.positionBackground(srcRect, dstRect, w, h, px, py);
                        canvas.drawBitmap(renderedBitmap, srcRect, dstRect, bmpPaint);
                    } else {
                        canvas.drawColor(themeBg);
                    }
                }
                if (drawVideo) {
                    liveVideoView.setSwipeState(previewLiveRenderer.getParallaxX(), previewLiveRenderer.getParallaxY(),
                            previewLiveRenderer.getVelocityX(), previewLiveRenderer.getVelocityY());
                    drawChild(canvas, liveVideoView, getDrawingTime());
                } else if (showProcedural) {
                    drawChild(canvas, liveProceduralView, getDrawingTime());
                }
                if (moving) postInvalidateOnAnimation();
                if (MainScreenBackground.isWinterPreset(draft.source)) snowPreview.draw(canvas, w, h);

                if (isExpanded() && draft.style == MainScreenBackground.STYLE_NORMAL) return;
                Theme.ResourcesProvider provider = getResourceProvider();
                boolean dark = draft.style == MainScreenBackground.STYLE_NORMAL ? ColorUtils.calculateLuminance(themeBg) < .45
                        : provider != null ? provider.isDark() : Theme.isCurrentThemeDark();
                MainScreenBackground.drawWallpaperFinish(canvas, getContext(), w, h, themeBg, dark,
                        draft.transparency, draft.blur, draft.source, draft.style, px, py);
                if (isExpanded()) return;
            } else {
                updateReadabilityHint();
                canvas.drawColor(themeBg);
            }

            int textPrimary = skin.colors().surfaceText();
            int textSecondary = skin.colors().surfaceSecondary();
            int accent = skin.colors().surfaceAccent();
            float uiAlpha = draft.source == MainScreenBackground.SOURCE_NONE
                    ? 1f
                    : MainScreenBackground.getUiAlpha(draft.transparency);
            int layer = uiAlpha >= 1f ? canvas.save()
                    : canvas.saveLayerAlpha(0, 0, w, h, Math.round(255f * uiAlpha), Canvas.ALL_SAVE_FLAG);

            float padX = w * 0.08f;
            float y = h * 0.06f;

            titlePaint.setColor(textPrimary);
            titlePaint.setTextAlign(LocaleController.isRTL ? Paint.Align.RIGHT : Paint.Align.LEFT);
            canvas.drawText(title, LocaleController.isRTL ? w - padX : padX, y + dp(10), titlePaint);
            if (LumaWinterLights.isEnabled()) {
                final float width = Math.min(dp(68), w * .42f);
                final int saved = canvas.save();
                canvas.translate((w - width) * .5f, y + dp(12));
                LumaWinterLights.draw(canvas, width, dp(5));
                canvas.restoreToCount(saved);
            }
            if (LocaleController.isRTL) canvas.scale(-1f, 1f, w * 0.5f, h * 0.5f);

            // Search bar
            y += dp(19);
            uiPaint.setColor(ColorUtils.setAlphaComponent(textPrimary, 22));
            tmpRect.set(padX, y, w - padX, y + dp(16));
            canvas.drawRoundRect(tmpRect, dp(8), dp(8), uiPaint);

            // Honest 1:1 3D folder carousel preview (left peek, elevated active card + badge, right peek, dots)
            if (draft.folderCarousel) {
                y += dp(21);
                float cardH = dp(38);
                float centerW = w * 0.42f;
                float sideW = w * 0.24f;
                float cLeft = (w - centerW) * 0.5f;
                int folderFill = ColorUtils.setAlphaComponent(themeBg,
                        Math.round(255f * (CustomUiConfig.getFolderOpacityPct() / 100f) * 0.88f));
                int rimColor = ColorUtils.setAlphaComponent(textPrimary, 54);
                // Side peeking cards
                float sideTop = y + dp(3);
                float sideH = cardH - dp(6);
                uiPaint.setColor(ColorUtils.setAlphaComponent(folderFill, Math.round(Color.alpha(folderFill) * 0.72f)));
                tmpRect.set(cLeft - sideW - dp(5), sideTop, cLeft - dp(5), sideTop + sideH);
                canvas.drawRoundRect(tmpRect, dp(8), dp(8), uiPaint);
                tmpRect.set(cLeft + centerW + dp(5), sideTop, cLeft + centerW + dp(5) + sideW, sideTop + sideH);
                canvas.drawRoundRect(tmpRect, dp(8), dp(8), uiPaint);
                // Active center card
                tmpRect.set(cLeft, y, cLeft + centerW, y + cardH);
                uiPaint.setColor(folderFill);
                canvas.drawRoundRect(tmpRect, dp(10), dp(10), uiPaint);
                float folderStroke = Math.max(1f, dpf2(0.8f));
                float folderHalf = folderStroke * 0.5f;
                uiPaint.setStyle(Paint.Style.STROKE);
                uiPaint.setStrokeWidth(folderStroke);
                uiPaint.setColor(rimColor);
                tmpRect.inset(folderHalf, folderHalf);
                float folderR = Math.max(0f, dp(10) - folderHalf);
                canvas.drawRoundRect(tmpRect, folderR, folderR, uiPaint);
                uiPaint.setStyle(Paint.Style.FILL);
                uiPaint.setColor(accent);
                canvas.drawCircle(cLeft + dp(11), y + dp(11), dp(3.8f), uiPaint);
                // Folder unread badge pill
                tmpRect.set(cLeft + centerW - dp(19), y + dp(6), cLeft + centerW - dp(6), y + dp(14));
                uiPaint.setColor(accent);
                canvas.drawRoundRect(tmpRect, dp(4), dp(4), uiPaint);
                // Folder label bar
                uiPaint.setColor(ColorUtils.setAlphaComponent(textPrimary, 195));
                tmpRect.set(cLeft + dp(8), y + cardH - dp(9), cLeft + centerW * 0.62f, y + cardH - dp(6));
                canvas.drawRoundRect(tmpRect, dp(2), dp(2), uiPaint);
                // Carousel page dots
                for (int d = 0; d < 3; d++) {
                    float dx = w * 0.5f + (d - 1) * dp(6);
                    uiPaint.setColor(d == 1 ? accent : ColorUtils.setAlphaComponent(textSecondary, 110));
                    canvas.drawCircle(dx, y + cardH + dp(5), dp(1.6f), uiPaint);
                }
                y += cardH - dp(4);
            }

            // Miniature chat rows with unread badge pills & subtle hairline dividers
            y += dp(20);
            float rowH = dp(31);
            for (int i = 0; y + rowH <= h - dp(36); i++) {
                float avR = dp(10);
                float avCx = padX + avR;
                float avCy = y + rowH * 0.5f;
                uiPaint.setColor(avatarColors[i % avatarColors.length]);
                canvas.drawCircle(avCx, avCy, avR, uiPaint);

                float tx = avCx + avR + dp(8);
                float rightLimit = w - padX - dp(18);
                float lineW1 = w * (0.32f + (i % 3) * 0.08f);
                float lineW2 = w * (0.40f - (i % 2) * 0.07f);
                uiPaint.setColor(ColorUtils.setAlphaComponent(textPrimary, 215));
                tmpRect.set(tx, avCy - dp(5), Math.min(rightLimit, tx + lineW1), avCy - dp(1.5f));
                canvas.drawRoundRect(tmpRect, dp(2), dp(2), uiPaint);

                uiPaint.setColor(ColorUtils.setAlphaComponent(textSecondary, 165));
                tmpRect.set(tx, avCy + dp(2), Math.min(rightLimit, tx + lineW2), avCy + dp(5));
                canvas.drawRoundRect(tmpRect, dp(1.5f), dp(1.5f), uiPaint);
                // Unread pill badge on first 3 rows
                if (i < 3) {
                    uiPaint.setColor(i == 0 ? accent : ColorUtils.setAlphaComponent(textSecondary, 110));
                    tmpRect.set(w - padX - dp(12), avCy - dp(3.5f), w - padX, avCy + dp(4.5f));
                    canvas.drawRoundRect(tmpRect, dp(4), dp(4), uiPaint);
                }
                if (y + rowH * 2 <= h - dp(36)) {
                    uiPaint.setColor(ColorUtils.setAlphaComponent(textPrimary, 16));
                    canvas.drawRect(tx, y + rowH - 1, w - padX, y + rowH, uiPaint);
                }
                y += rowH;
            }

            // Miniature floating dock pill matching dock opacity + rim + active underline
            float pillW = w * 0.80f;
            float pillH = dp(22);
            float pillLeft = (w - pillW) * 0.5f;
            float pillTop = h - pillH - dp(10);
            tmpRect.set(pillLeft, pillTop, pillLeft + pillW, pillTop + pillH);
            int dockAlpha = Math.round(255f * (CustomUiConfig.getDockOpacityPct() / 100f) * 0.92f);
            uiPaint.setColor(ColorUtils.setAlphaComponent(themeBg, dockAlpha));
            canvas.drawRoundRect(tmpRect, pillH * 0.5f, pillH * 0.5f, uiPaint);
            float dockStroke = Math.max(1f, dpf2(0.7f));
            float dockHalf = dockStroke * 0.5f;
            uiPaint.setStyle(Paint.Style.STROKE);
            uiPaint.setStrokeWidth(dockStroke);
            uiPaint.setColor(ColorUtils.setAlphaComponent(textPrimary, 46));
            tmpRect.inset(dockHalf, dockHalf);
            float dockR = Math.max(0f, pillH * 0.5f - dockHalf);
            canvas.drawRoundRect(tmpRect, dockR, dockR, uiPaint);
            uiPaint.setStyle(Paint.Style.FILL);

            for (int i = 0; i < 4; i++) {
                float dotCx = pillLeft + pillW * (0.14f + i * 0.24f);
                uiPaint.setColor(i == 0 ? accent : ColorUtils.setAlphaComponent(textSecondary, 130));
                canvas.drawCircle(dotCx, pillTop + pillH * 0.5f - (i == 0 ? dp(1) : 0), dp(3.1f), uiPaint);
                if (i == 0) {
                    tmpRect.set(dotCx - dp(4.5f), pillTop + pillH - dp(4), dotCx + dp(4.5f), pillTop + pillH - dp(2.2f));
                    canvas.drawRoundRect(tmpRect, dp(1), dp(1), uiPaint);
                }
            }

            canvas.restoreToCount(layer);

            double stageLum = ColorUtils.calculateLuminance(skin.colors().surface());
            boolean darkStage = stageLum <= 0.45;
            boolean oledStage = stageLum <= 0.012;
            float outerRadius = Math.min(previewRadiusPx, Math.min(w, h) * 0.5f);
            float outerStroke = Math.max(1f, dpf2(1.05f));
            float outerHalf = outerStroke * 0.5f;
            float bezelStroke = Math.max(1f, dpf2(0.75f));
            float innerInset = outerStroke + bezelStroke * 0.5f;

            if (h >= dp(210)) {
                float notchW = w * 0.24f;
                float notchH = dpf2(2.8f);
                float notchL = (w - notchW) * 0.5f;
                float notchT = outerStroke + bezelStroke + dpf2(4.2f);
                notchPaint.setColor(ColorUtils.setAlphaComponent(textPrimary, darkStage ? 58 : 48));
                tmpRect.set(notchL, notchT, notchL + notchW, notchT + notchH);
                canvas.drawRoundRect(tmpRect, notchH * 0.5f, notchH * 0.5f, notchPaint);
            }

            // Inner specular glass bevel keeps corners concentric against pitch-black or snowy art.
            bezelPaint.setStrokeWidth(bezelStroke);
            bezelPaint.setColor(ColorUtils.setAlphaComponent(Color.WHITE, oledStage ? 28 : darkStage ? 36 : 108));
            tmpRect.set(innerInset, innerInset, w - innerInset, h - innerInset);
            float innerRadius = Math.max(0f, outerRadius - innerInset);
            canvas.drawRoundRect(tmpRect, innerRadius, innerRadius, bezelPaint);

            // Outer device frame hairline rim.
            borderPaint.setStrokeWidth(outerStroke);
            borderPaint.setColor(ColorUtils.setAlphaComponent(darkStage ? Color.WHITE : Color.BLACK,
                    oledStage ? 46 : darkStage ? 54 : 38));
            tmpRect.set(outerHalf, outerHalf, w - outerHalf, h - outerHalf);
            float rimRadius = Math.max(0f, outerRadius - outerHalf);
            canvas.drawRoundRect(tmpRect, rimRadius, rimRadius, borderPaint);
        }
    }
}
