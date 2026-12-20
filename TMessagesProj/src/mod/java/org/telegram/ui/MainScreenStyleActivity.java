package org.telegram.ui;

import static org.telegram.messenger.AndroidUtilities.dp;
import static org.telegram.messenger.AndroidUtilities.dpf2;

import android.app.Activity;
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
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Build;
import android.text.TextPaint;
import android.text.TextUtils;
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
import org.telegram.messenger.forkgram.LiveWallpaperApkImporter;
import org.telegram.messenger.forkgram.MainScreenBackground;
import org.telegram.ui.ActionBar.ActionBar;
import org.telegram.ui.ActionBar.ActionBarMenuItem;
import org.telegram.ui.ActionBar.AlertDialog;
import org.telegram.ui.ActionBar.BaseFragment;
import org.telegram.ui.ActionBar.BottomSheet;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.ActionBar.ThemeBind;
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

import java.io.File;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Native Telegram themed Main Screen background, blur, transparency, and live wallpaper editor.
 */
public class MainScreenStyleActivity extends BaseFragment implements NotificationCenter.NotificationCenterDelegate {

    private static final int REQUEST_PICK_BACKGROUND = 7415;
    private static final int REQUEST_PICK_LIVE_VIDEO = 7416;
    private static final int REQUEST_PICK_LIVE_APK = 7417;
    private static final int MENU_APPLY = 1;
    private static final int MENU_PREVIEW = 2;

    private WallpaperLayout wallpaperLayout;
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
            MainScreenBackground.discardDraftApkArt();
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
            MainScreenBackground.discardDraftApkArt();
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
                || draft.source == MainScreenBackground.SOURCE_LIVE_VIDEO
                || draft.source == MainScreenBackground.SOURCE_LIVE_APK_ART);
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

        // Phone preview area
        FrameLayout previewHost = new FrameLayout(context);
        previewHost.setPadding(dp(20), dp(12), dp(20), dp(12));
        previewCard = new PreviewCardView(context);
        previewCard.setFocusable(true);
        previewCard.setContentDescription(LocaleController.getString(R.string.MainBgChooseTitle));
        previewCard.setOnClickListener(v -> {
            if (isExpanded()) setExpanded(false);
            else showBackgroundSourcePicker();
        });
        previewHost.addView(previewCard, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.MATCH_PARENT, Gravity.CENTER));
        root.addView(previewHost);

        // Scrollable native settings panel
        ScrollView controlsScroll = new ScrollView(context);
        controlsScroll.setVerticalScrollBarEnabled(false);
        controlsScroll.setPadding(0, dp(8), 0, 0);
        controlsScroll.setClipToPadding(true);
        GradientDrawable panelBg = new GradientDrawable();
        panelBg.setCornerRadii(new float[]{dp(18), dp(18), dp(18), dp(18), 0, 0, 0, 0});
        controlsScroll.setBackground(panelBg);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
            controlsScroll.setOutlineProvider(new ViewOutlineProvider() {
                @Override
                public void getOutline(View view, Outline outline) {
                    outline.setRoundRect(0, 0, view.getWidth(), view.getHeight() + dp(18), dp(18));
                }
            });
            controlsScroll.setClipToOutline(true);
        }
        skin.bind(controlsScroll, (v, p) -> ((GradientDrawable) v.getBackground()).setColor(p.surface()));

        LinearLayout panel = new LinearLayout(context);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setPadding(dp(18), dp(6), dp(18), dp(18));
        if (winterEntry) {
            addWinterControls(context, panel);
            addWinterPreviewControls(context, panel);
        }

        TextView choose = new TextView(context);
        choose.setFocusable(true);
        choose.setText(LocaleController.getString(R.string.MainBgChooseTitle));
        choose.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        choose.setTypeface(AndroidUtilities.bold());
        choose.setGravity(Gravity.CENTER);
        choose.setMinHeight(dp(48));
        choose.setPadding(dp(12), dp(8), dp(12), dp(8));
        skin.bind(choose, (v, p) -> {
            int fill = ColorUtils.blendARGB(p.surface(), p.rawAccent(), .13f);
            v.setTextColor(CustomUiDrawHelper.readableText(p.rawAccent(), fill));
            v.setBackground(Theme.createSimpleSelectorRoundRectDrawable(dp(14), fill, p.selector(), Color.WHITE));
        });
        choose.setOnClickListener(v -> showBackgroundSourcePicker());
        panel.addView(choose, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 0, 0, 14));

        TextView compare = new TextView(context);
        compare.setFocusable(true);
        compare.setText(LocaleController.getString(R.string.ModWallpaperCompareEntry));
        compare.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        compare.setTypeface(AndroidUtilities.bold());
        compare.setGravity(Gravity.CENTER);
        compare.setMinHeight(dp(48));
        compare.setPadding(dp(12), dp(8), dp(12), dp(8));
        skin.bind(compare, (v, p) -> {
            v.setTextColor(p.surfaceAccent());
            v.setBackground(Theme.createSimpleSelectorRoundRectDrawable(dp(14), p.page(), p.selector(), Color.WHITE));
        });
        compare.setOnClickListener(v -> {
            final int source = MainScreenBackground.getSource();
            final Bitmap cachedOriginal = draft != null && draft.source == source && !draft.newMedia
                    && observedWallpaperVersion == MainScreenBackground.getVersion()
                    && source != MainScreenBackground.SOURCE_NONE ? draftBaseBitmap : null;
            presentFragment(new WallpaperComparisonActivity(source, MainScreenBackground.getTransparencyStep(),
                    MainScreenBackground.getBlurStep(), MainScreenBackground.isZoom(), cachedOriginal));
        });
        panel.addView(compare, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 0, 0, 14));

        // Blur slider row
        LinearLayout blurHeader = new LinearLayout(context);
        blurHeader.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
        blurHeader.setOrientation(LinearLayout.HORIZONTAL);
        TextView blurLabel = new TextView(context);
        blurLabel.setText(LocaleController.getString(R.string.MainBgBlur));
        skin.bind(blurLabel, (v, p) -> v.setTextColor(p.surfaceText()));
        blurLabel.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14.5f);
        blurHeader.addView(blurLabel, new LinearLayout.LayoutParams(0, LayoutHelper.WRAP_CONTENT, 1f));

        blurPercentText = new TextView(context);
        blurPercentText.setText(percent(draft.blur));
        skin.bind(blurPercentText, (v, p) -> v.setTextColor(p.surfaceAccent()));
        blurPercentText.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f);
        blurPercentText.setTypeface(AndroidUtilities.bold());
        blurHeader.addView(blurPercentText);
        panel.addView(blurHeader, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 0, 0, 6));

        blurSlider = new GlassBlurHelper.GlassSteppedSlider(context, MainScreenBackground.MAX_STEP, draft.blur, step -> {
            draft.blur = step;
            blurPercentText.setText(percent(step));
            if (MainScreenBackground.isLiveVideo(draft.source)) {
                previewCard.liveVideoView.applyBlurStep(step);
            } else {
                requestPreviewRender();
            }
        });
        blurSlider.setContentDescription(blurLabel.getText());
        skin.bind(blurSlider, MainScreenStyleActivity::styleSlider);
        blurSlider.setOnTouchStateListener(this::setSliderInteracting);
        panel.addView(blurSlider, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, 48, 0, 0, 0, 4));

        blurNoteText = new TextView(context);
        blurNoteText.setText(LocaleController.getString(R.string.MainBgSystemBlurFallbackHint));
        skin.bind(blurNoteText, (v, p) -> v.setTextColor(p.surfaceSecondary()));
        blurNoteText.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f);
        blurNoteText.setVisibility(View.GONE);
        panel.addView(blurNoteText, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 0, 0, 8));

        // Transparency slider row
        LinearLayout transHeader = new LinearLayout(context);
        transHeader.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
        transHeader.setOrientation(LinearLayout.HORIZONTAL);
        TextView transLabel = new TextView(context);
        transLabel.setText(LocaleController.getString(R.string.MainBgTransparency));
        skin.bind(transLabel, (v, p) -> v.setTextColor(p.surfaceText()));
        transLabel.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14.5f);
        transHeader.addView(transLabel, new LinearLayout.LayoutParams(0, LayoutHelper.WRAP_CONTENT, 1f));

        transparencyPercentText = new TextView(context);
        transparencyPercentText.setText(percent(draft.transparency));
        skin.bind(transparencyPercentText, (v, p) -> v.setTextColor(p.surfaceAccent()));
        transparencyPercentText.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f);
        transparencyPercentText.setTypeface(AndroidUtilities.bold());
        transHeader.addView(transparencyPercentText);
        panel.addView(transHeader, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 6, 0, 6));

        transparencySlider = new GlassBlurHelper.GlassSteppedSlider(context, MainScreenBackground.MAX_STEP, draft.transparency, step -> {
            draft.transparency = step;
            transparencyPercentText.setText(percent(step));
            if (previewCard != null) {
                previewCard.invalidate();
            }
        });
        transparencySlider.setContentDescription(transLabel.getText());
        skin.bind(transparencySlider, MainScreenStyleActivity::styleSlider);
        transparencySlider.setOnTouchStateListener(this::setSliderInteracting);
        panel.addView(transparencySlider, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, 48, 0, 0, 0, 8));

        // A separate control: the home backdrop's transparency remains unchanged.
        final int cardTransparency = SettingsBackdrop.getCardTransparency();
        LinearLayout cardTransparencyHeader = new LinearLayout(context);
        cardTransparencyHeader.setOrientation(LinearLayout.HORIZONTAL);
        cardTransparencyHeader.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
        TextView cardTransparencyLabel = new TextView(context);
        cardTransparencyLabel.setText(LocaleController.getString(R.string.LumaSettingsTransparencyLabel));
        cardTransparencyLabel.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14.5f);
        skin.bind(cardTransparencyLabel, (v, p) -> v.setTextColor(p.surfaceText()));
        cardTransparencyHeader.addView(cardTransparencyLabel, new LinearLayout.LayoutParams(0, LayoutHelper.WRAP_CONTENT, 1f));
        TextView cardTransparencyValue = new TextView(context);
        cardTransparencyValue.setText(LocaleController.formatString(R.string.LumaSettingsTransparencyValue, cardTransparency));
        cardTransparencyValue.setTypeface(AndroidUtilities.bold());
        cardTransparencyValue.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f);
        skin.bind(cardTransparencyValue, (v, p) -> v.setTextColor(p.surfaceAccent()));
        cardTransparencyHeader.addView(cardTransparencyValue);
        panel.addView(cardTransparencyHeader, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 6, 0, 0));

        GlassBlurHelper.GlassSteppedSlider cardTransparencySlider = new GlassBlurHelper.GlassSteppedSlider(context,
                0, SettingsCardTransparency.MAX_PERCENT, SettingsCardTransparency.STEP_PERCENT, cardTransparency, value -> {
                    cardTransparencyValue.setText(LocaleController.formatString(R.string.LumaSettingsTransparencyValue, value));
                    SettingsBackdrop.setCardTransparency(value);
                });
        cardTransparencySlider.setContentDescription(cardTransparencyLabel.getText());
        skin.bind(cardTransparencySlider, MainScreenStyleActivity::styleSlider);
        cardTransparencySlider.setOnTouchStateListener(this::setSliderInteracting);
        panel.addView(cardTransparencySlider, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, 48, 0, 0, 0, 0));
        TextView cardTransparencyHint = new TextView(context);
        cardTransparencyHint.setText(LocaleController.getString(R.string.LumaSettingsTransparencyHint));
        cardTransparencyHint.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f);
        skin.bind(cardTransparencyHint, (v, p) -> v.setTextColor(p.surfaceSecondary()));
        panel.addView(cardTransparencyHint, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 0, 0, 10));

        TextView styleLabel = new TextView(context);
        styleLabel.setText(LocaleController.getString(R.string.MainBgStyleHeader));
        skin.bind(styleLabel, (v, p) -> v.setTextColor(p.surfaceText()));
        styleLabel.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14.5f);
        panel.addView(styleLabel, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 0, 0, 6));
        stylePicker = new GlassStylePicker(context, draft.style, skin.colors().rawAccent(), skin.colors().surface(), style -> {
            draft.style = style;
            requestPreviewRender();
        });
        skin.bind(stylePicker, (v, p) -> v.updateColors(p.rawAccent(), p.surface(), p.surfaceText(),
                p.surfaceSecondary(), p.page()));
        panel.addView(stylePicker, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 0, 0, 10));

        View div = new View(context);
        ThemeBind.backgroundColor(div, Theme.key_divider, getResourceProvider());
        panel.addView(div, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, 1, 0, 2, 0, 4));

        // Native Switches
        zoomSwitch = new Switch(context);
        zoomSwitch.setChecked(draft.zoom, false);
        panel.addView(createSwitchRow(context, LocaleController.getString(R.string.MainBgZoomWallpaper), zoomSwitch, () -> {
            draft.zoom = !draft.zoom;
            zoomSwitch.setChecked(draft.zoom, true);
            requestPreviewRender();
        }), LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));

        carouselSwitch = new Switch(context);
        carouselSwitch.setChecked(draft.folderCarousel, false);
        panel.addView(createSwitchRow(context, LocaleController.getString(R.string.MainBgFolderCarousel), carouselSwitch, () -> {
            draft.folderCarousel = !draft.folderCarousel;
            carouselSwitch.setChecked(draft.folderCarousel, true);
            if (previewCard != null) {
                previewCard.invalidate();
            }
        }), LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));

        autoHideSwitch = new Switch(context);
        autoHideSwitch.setChecked(draft.autoHideBars, false);
        panel.addView(createSwitchRow(context, LocaleController.getString(R.string.MainBgAutoHideBars), autoHideSwitch, () -> {
            draft.autoHideBars = !draft.autoHideBars;
            autoHideSwitch.setChecked(draft.autoHideBars, true);
        }), LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));

        addWallpaperScopeControls(context, panel);

        if (!winterEntry) addWinterControls(context, panel);
        controlsScroll.addView(panel, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));
        root.addView(controlsScroll);

        if (restoreExpanded) setExpanded(true);
        root.restoreScroll = restoreScroll;
        loadDraftBaseAndRefresh();

        fragmentView = root;
        return fragmentView;
    }

    private boolean isExpanded() {
        return wallpaperLayout != null && wallpaperLayout.expanded;
    }

    private void setExpanded(boolean expanded) {
        wallpaperLayout.expanded = expanded;
        int x = expanded ? 0 : dp(20), y = expanded ? 0 : dp(12);
        wallpaperLayout.getChildAt(0).setPadding(x, y, x, y);
        wallpaperLayout.getChildAt(1).setVisibility(expanded ? View.GONE : View.VISIBLE);
        previewToggle.setIcon(expanded ? R.drawable.ic_outfullscreen : R.drawable.ic_gofullscreen);
        previewToggle.setContentDescription(LocaleController.getString(
                expanded ? R.string.MainBgCollapsePreview : R.string.MainBgExpandPreview));
        previewCard.setContentDescription(LocaleController.getString(
                expanded ? R.string.MainBgCollapsePreview : R.string.MainBgChooseTitle));
        previewCard.setClipToOutline(!expanded);
        previewCard.requestLayout();
        previewCard.invalidate();
    }

    /** Keep the picker reachable even when a short window has no room for a phone preview. */
    private static final class WallpaperLayout extends ViewGroup {
        private boolean split;
        private boolean expanded;
        private int restoreScroll;

        int controlsScrollY() {
            return restoreScroll > 0 ? restoreScroll : getChildAt(1).getScrollY();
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
            int ph = split ? h : Math.min(dp(420), Math.min(h - dp(180), Math.round(h * 0.46f)));
            if (ph < dp(174) || pw < dp(160)) {
                split = false;
                ph = 0;
            }
            View preview = getChildAt(0);
            preview.setVisibility(ph == 0 ? GONE : VISIBLE);
            if (ph > 0) preview.measure(exact(pw), exact(ph));
            getChildAt(1).measure(exact(split ? w - pw : w), exact(split ? h : h - ph));
            setMeasuredDimension(w, h);
        }

        private static int exact(int size) {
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
            if (restoreScroll > 0) {
                controls.scrollTo(0, restoreScroll);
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
        View scopeDiv = new View(context);
        ThemeBind.backgroundColor(scopeDiv, Theme.key_divider, getResourceProvider());
        panel.addView(scopeDiv, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, 1, 0, 8, 0, 10));

        TextView scopeTitle = new TextView(context);
        scopeTitle.setText(LocaleController.getString(R.string.MainBgScopeHeader));
        scopeTitle.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14.5f);
        scopeTitle.setTypeface(AndroidUtilities.bold());
        skin.bind(scopeTitle, (v, p) -> v.setTextColor(p.surfaceText()));
        panel.addView(scopeTitle, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 0, 0, 2));

        TextView scopeHint = new TextView(context);
        scopeHint.setText(LocaleController.getString(R.string.MainBgScopeHint));
        scopeHint.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f);
        skin.bind(scopeHint, (v, p) -> v.setTextColor(p.surfaceSecondary()));
        panel.addView(scopeHint, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 0, 0, 4));

        scopeHomeSwitch = new Switch(context);
        scopeSettingsSwitch = new Switch(context);
        scopeProfileSwitch = new Switch(context);
        scopeModSwitch = new Switch(context);
        scopeContactsSwitch = new Switch(context);
        scopeChatsSwitch = new Switch(context);
        refreshScopeSwitches();

        panel.addView(createSwitchRow(context, LocaleController.getString(R.string.MainBgScopeHome),
                scopeHomeSwitch, () -> toggleScope(MainScreenBackground.SCOPE_HOME, scopeHomeSwitch)),
                LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));
        panel.addView(createSwitchRow(context, LocaleController.getString(R.string.MainBgScopeSettings),
                scopeSettingsSwitch, () -> toggleScope(MainScreenBackground.SCOPE_SETTINGS, scopeSettingsSwitch)),
                LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));
        panel.addView(createSwitchRow(context, LocaleController.getString(R.string.MainBgScopeProfile),
                scopeProfileSwitch, () -> toggleScope(MainScreenBackground.SCOPE_PROFILE, scopeProfileSwitch)),
                LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));
        panel.addView(createSwitchRow(context, LocaleController.getString(R.string.MainBgScopeMod),
                scopeModSwitch, () -> toggleScope(MainScreenBackground.SCOPE_MOD, scopeModSwitch)),
                LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));
        panel.addView(createSwitchRow(context, LocaleController.getString(R.string.MainBgScopeContacts),
                scopeContactsSwitch, () -> toggleScope(MainScreenBackground.SCOPE_CONTACTS, scopeContactsSwitch)),
                LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));
        panel.addView(createSwitchRow(context, LocaleController.getString(R.string.MainBgScopeChats),
                scopeChatsSwitch, () -> {
                    boolean next = !CustomUiConfig.isWallpaperSyncToChats();
                    CustomUiConfig.setWallpaperSyncToChats(next);
                    scopeChatsSwitch.setChecked(next, true);
                }), LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 0, 0, 4));

        View endDiv = new View(context);
        ThemeBind.backgroundColor(endDiv, Theme.key_divider, getResourceProvider());
        panel.addView(endDiv, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, 1, 0, 4, 0, 4));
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
        explanation.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        explanation.setGravity(Gravity.START);
        skin.bind(explanation, (v, p) -> v.setTextColor(p.surfaceSecondary()));
        panel.addView(explanation, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));
        panel.addView(createSwitchRow(context, LocaleController.getString(R.string.LumaWinterLightsIce),
                iceLightsSwitch, () -> {
                    if (isWallpaperEditorActive()) LumaWinterLights.setIcy(!LumaWinterLights.isIcy());
                }), LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 0, 0, 8));
    }

    private void addWinterPreviewControls(Context context, LinearLayout panel) {
        winterGallery = new WallpaperGallery(context, draft.source, skin.colors().rawAccent(), source -> {
            if (isWallpaperEditorActive() && !applying && getVisibleDialog() == null) selectSource(source);
            winterGallery.select(draft.source);
        }, true);
        panel.addView(winterGallery, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT,
                LayoutHelper.WRAP_CONTENT, 0, 6, 0, 8));

        winterSnowButton = new TextView(context);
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
            android.graphics.drawable.Drawable base = Theme.createSimpleSelectorRoundRectDrawable(dp(14), fill, p.selector(), Color.WHITE);
            GradientDrawable rim = new GradientDrawable();
            rim.setColor(Color.TRANSPARENT);
            rim.setCornerRadius(dp(14));
            rim.setStroke(Math.max(1, dp(0.6f)), ColorUtils.setAlphaComponent(p.rawAccent(), 58));
            view.setBackground(new android.graphics.drawable.LayerDrawable(new android.graphics.drawable.Drawable[]{base, rim}));
        });
        winterSnowButton.setOnClickListener(v -> {
            if (!applying && isWallpaperEditorActive() && MainScreenBackground.isWinterPreset(draft.source)
                    && previewCard != null && getVisibleDialog() == null) {
                previewCard.snowPreview.startPreview();
            }
        });
        winterSnowButton.setVisibility(MainScreenBackground.isWinterPreset(draft.source) ? View.VISIBLE : View.GONE);
        panel.addView(winterSnowButton, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT,
                LayoutHelper.WRAP_CONTENT, 0, 0, 0, 10));
    }

    private LinearLayout createSwitchRow(Context context, String label, Switch sw, Runnable onToggle) {
        LinearLayout row = new LinearLayout(context);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(2), dp(10), dp(2), dp(10));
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
            winterGallery.updateAccent(skin.colors().rawAccent());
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

    private void openApkLiveWallpaperPicker() {
        try {
            Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
            intent.addCategory(Intent.CATEGORY_OPENABLE);
            intent.setType("*/*");
            intent.putExtra(Intent.EXTRA_MIME_TYPES, new String[]{
                    "application/vnd.android.package-archive",
                    "application/octet-stream",
                    "*/*"
            });
            startActivityForResult(intent, REQUEST_PICK_LIVE_APK);
        } catch (Exception e) {
            try {
                Intent fallback = new Intent(Intent.ACTION_GET_CONTENT);
                fallback.addCategory(Intent.CATEGORY_OPENABLE);
                fallback.setType("*/*");
                startActivityForResult(fallback, REQUEST_PICK_LIVE_APK);
            } catch (Exception e2) {
                FileLog.e(e2);
            }
        }
    }

    @Override
    public void onActivityResultFragment(int requestCode, int resultCode, Intent data) {
        if (resultCode != Activity.RESULT_OK || data == null || data.getData() == null) {
            return;
        }
        if (requestCode != REQUEST_PICK_LIVE_APK && requestCode != REQUEST_PICK_LIVE_VIDEO
                && requestCode != REQUEST_PICK_BACKGROUND) return;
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
        if (requestCode == REQUEST_PICK_LIVE_APK) {
            Activity act = getParentActivity();
            if (act != null) {
                Toast.makeText(act, LocaleController.getString(R.string.MainBgApkImporting), Toast.LENGTH_SHORT).show();
            }
            LiveWallpaperApkImporter.importApkFromUri(act, uri, owner, res -> {
                if (res != null && res.success) {
                    if (res.hasEmbeddedVideo) {
                        previewMedia(MainScreenBackground.SOURCE_LIVE_VIDEO, res.previewBitmap);
                        if (getParentActivity() != null) {
                            Toast.makeText(getParentActivity(), LocaleController.getString(R.string.MainBgApkVideoExtracted), Toast.LENGTH_SHORT).show();
                        }
                    } else if (getParentActivity() != null) {
                        showApkInstallDialog(getParentActivity(), res);
                    } else {
                        LiveWallpaperApkImporter.discardPendingApk(res);
                    }
                } else if (getParentActivity() != null) {
                    Toast.makeText(getParentActivity(), LocaleController.getString(R.string.MainBgApkImportError), Toast.LENGTH_SHORT).show();
                }
            });
        } else if (requestCode == REQUEST_PICK_LIVE_VIDEO || (requestCode == REQUEST_PICK_BACKGROUND && MainScreenBackground.isVideoUri(getParentActivity(), uri))) {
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

    private void showApkInstallDialog(Activity activity, LiveWallpaperApkImporter.ImportResult res) {
        AlertDialog.Builder b = new AlertDialog.Builder(activity, Theme.getWindowsProvider(getResourceProvider()));
        b.setTitle(res.appLabel);
        String msg = !TextUtils.isEmpty(res.packageName)
                ? LocaleController.formatString(R.string.MainBgApkInstallDialogMsg, res.packageName)
                : LocaleController.getString(R.string.MainBgApkInstallDialogMsgGeneric);
        b.setMessage(msg);
        b.setNegativeButton(LocaleController.getString(R.string.Cancel), null);
        b.setNeutralButton(LocaleController.getString(R.string.MainBgSystemLiveTitle), (d, w) -> {
            selectSource(MainScreenBackground.SOURCE_SYSTEM_LIVE);
            LiveWallpaperApkImporter.openSystemLiveWallpaperChooser(activity);
        });
        b.setPositiveButton(LocaleController.getString(R.string.MainBgApkInstallBtn), (d, w) -> {
            if (isWallpaperEditorActive() && LiveWallpaperApkImporter.installPendingApk(activity, res)) {
                selectSource(MainScreenBackground.SOURCE_SYSTEM_LIVE);
            }
        });
        if (showDialog(b.create(), dialog -> LiveWallpaperApkImporter.discardPendingApk(res)) == null) {
            LiveWallpaperApkImporter.discardPendingApk(res);
        }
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

        private boolean acceptsSelection() {
            return !isDismissed() && isShowing() && !applying && isWallpaperEditorActive()
                    && getParentActivity() == AndroidUtilities.findActivity(getContext());
        }

        BackgroundSourcePickerSheet(Context context) {
            super(context, false, Theme.getWindowsProvider(MainScreenStyleActivity.this.getResourceProvider()));
            fixNavigationBar();
            DialogCapturePolicy.inherit(this, context);

            int textPrimary = getThemedColor(Theme.key_dialogTextBlack);
            int surface = getThemedColor(Theme.key_dialogBackground);
            int textSecondary = CustomUiDrawHelper.readableText(getThemedColor(Theme.key_dialogTextGray3), surface);
            int accent = CustomUiDrawHelper.readableText(CustomUiConfig.getEffectiveAccent(
                    getThemedColor(Theme.key_featuredStickers_addButton)), surface);
            int iconColor = getThemedColor(Theme.key_dialogIcon);
            int dividerColor = getThemedColor(Theme.key_divider);

            setCanDismissWithSwipe(false);
            NestedScrollView scroll = new NestedScrollView(context);
            scroll.setVerticalScrollBarEnabled(false);

            LinearLayout root = new LinearLayout(context);
            root.setOrientation(LinearLayout.VERTICAL);
            root.setLayoutDirection(LocaleController.isRTL ? View.LAYOUT_DIRECTION_RTL : View.LAYOUT_DIRECTION_LTR);
            root.setPadding(dp(18), dp(12), dp(18), dp(18));

            TextView title = new TextView(context);
            title.setText(LocaleController.getString(R.string.MainBgChooseTitle));
            title.setTextColor(textPrimary);
            title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 19);
            title.setTypeface(AndroidUtilities.bold());
            root.addView(title, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 0, 0, 10));

            root.addView(new WallpaperGallery(context, draft.source, accent, source -> {
                if (!acceptsSelection()) return;
                selectSource(source);
                dismiss();
            }), LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 2, 0, 12));

            // 1. Choose Photo
            root.addView(createActionRow(context, R.drawable.msg_gallery, iconColor, textPrimary, textSecondary,
                    LocaleController.getString(R.string.MainBgChoosePhoto), null, () -> {
                        dismiss();
                        openGalleryPicker();
                    }));
            root.addView(createDivider(context, dividerColor));

            // 2. Import Video (MP4 / WebM)
            root.addView(createActionRow(context, R.drawable.msg_video, iconColor, textPrimary, textSecondary,
                    LocaleController.getString(R.string.MainBgImportLiveVideo), null, () -> {
                        dismiss();
                        openLiveVideoPicker();
                    }));
            root.addView(createDivider(context, dividerColor));

            // 3. Import Live Wallpaper APK
            String savedApk = MainScreenBackground.getApkLabel();
            root.addView(createActionRow(context, R.drawable.msg_download, iconColor, textPrimary, textSecondary,
                    LocaleController.getString(R.string.MainBgImportApkTitle),
                    !TextUtils.isEmpty(savedApk) ? LocaleController.formatString(R.string.MainBgImportApkLoadedSub, savedApk) : null,
                    () -> {
                        dismiss();
                        openApkLiveWallpaperPicker();
                    }));
            root.addView(createDivider(context, dividerColor));

            // 4. System Live Wallpaper + Chooser button
            ImageView sysIcon = new ImageView(context);
            sysIcon.setImageResource(R.drawable.msg_theme);
            sysIcon.setColorFilter(new PorterDuffColorFilter(iconColor, PorterDuff.Mode.MULTIPLY));

            LinearLayout sysTexts = new LinearLayout(context);
            sysTexts.setOrientation(LinearLayout.VERTICAL);
            TextView sysTitle = new TextView(context);
            sysTitle.setText(LocaleController.getString(R.string.MainBgSystemLiveTitle));
            sysTitle.setTextColor(draft.source == MainScreenBackground.SOURCE_SYSTEM_LIVE ? accent : textPrimary);
            sysTitle.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15.5f);
            sysTexts.addView(sysTitle);

            TextView sysSub = new TextView(context);
            sysSub.setText(LocaleController.getString(R.string.MainBgSystemLiveSub));
            sysSub.setTextColor(textSecondary);
            sysSub.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
            sysTexts.addView(sysSub);

            TextView pickSysBtn = new TextView(context);
            pickSysBtn.setText(LocaleController.getString(R.string.MainBgSystemLiveChooseBtn));
            pickSysBtn.setTextColor(accent);
            pickSysBtn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f);
            pickSysBtn.setTypeface(AndroidUtilities.bold());
            pickSysBtn.setFocusable(true);
            pickSysBtn.setMinHeight(dp(48));
            pickSysBtn.setGravity(Gravity.CENTER);
            pickSysBtn.setPadding(dp(10), dp(6), dp(10), dp(6));
            pickSysBtn.setBackground(Theme.createSelectorDrawable(getThemedColor(Theme.key_listSelector), Theme.RIPPLE_MASK_ROUNDRECT_6DP));
            pickSysBtn.setOnClickListener(v -> {
                if (!acceptsSelection()) return;
                selectSource(MainScreenBackground.SOURCE_SYSTEM_LIVE);
                dismiss();
                LiveWallpaperApkImporter.openSystemLiveWallpaperChooser(getParentActivity());
            });
            sysTitle.setGravity(LocaleController.isRTL ? Gravity.RIGHT : Gravity.LEFT);
            sysSub.setGravity(LocaleController.isRTL ? Gravity.RIGHT : Gravity.LEFT);
            LumaSourceActionRow sysRow = new LumaSourceActionRow(context, sysIcon, sysTexts, sysTitle, pickSysBtn);
            sysRow.setSelected(draft.source == MainScreenBackground.SOURCE_SYSTEM_LIVE);
            sysRow.setPadding(dp(2), dp(11), dp(2), dp(11));
            sysRow.setContentDescription(sysTitle.getText() + ". " + sysSub.getText());
            sysRow.setBackground(Theme.createSelectorDrawable(getThemedColor(Theme.key_listSelector), Theme.RIPPLE_MASK_ALL));

            sysRow.setOnClickListener(v -> {
                if (!acceptsSelection()) return;
                selectSource(MainScreenBackground.SOURCE_SYSTEM_LIVE);
                dismiss();
            });
            root.addView(sysRow, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));
            root.addView(createDivider(context, dividerColor));

            root.addView(createActionRow(context, R.drawable.msg_delete, getThemedColor(Theme.key_text_RedRegular),
                    getThemedColor(Theme.key_text_RedRegular), textSecondary,
                    LocaleController.getString(R.string.MainBgReset), null, () -> {
                        selectSource(MainScreenBackground.SOURCE_NONE);
                        dismiss();
                    }));

            scroll.addView(root, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));
            setCustomView(scroll);
        }

        private LinearLayout.LayoutParams iconLayout() {
            LinearLayout.LayoutParams icon = LayoutHelper.createLinear(24, 24);
            icon.setMarginEnd(dp(16));
            return icon;
        }

        private View createDivider(Context context, int color) {
            View v = new View(context);
            v.setBackgroundColor(color);
            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(LayoutHelper.MATCH_PARENT, 1);
            params.setMarginStart(dp(42));
            v.setLayoutParams(params);
            return v;
        }

        private View createActionRow(Context context, int iconRes, int iconColor, int titleColor, int subColor,
                                     String title, String sub, Runnable onClick) {
            LinearLayout row = new LinearLayout(context);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setFocusable(true);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(dp(2), dp(12), dp(2), dp(12));
            row.setBackground(Theme.createSelectorDrawable(getThemedColor(Theme.key_listSelector), Theme.RIPPLE_MASK_ALL));

            ImageView iv = new ImageView(context);
            iv.setImageResource(iconRes);
            iv.setColorFilter(new PorterDuffColorFilter(iconColor, PorterDuff.Mode.MULTIPLY));
            row.addView(iv, iconLayout());

            LinearLayout col = new LinearLayout(context);
            col.setOrientation(LinearLayout.VERTICAL);
            TextView tv = new TextView(context);
            tv.setText(title);
            tv.setTextColor(titleColor);
            tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15.5f);
            col.addView(tv);
            if (!TextUtils.isEmpty(sub)) {
                TextView stv = new TextView(context);
                stv.setText(sub);
                stv.setTextColor(subColor);
                stv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
                // Long source names and Russian hints remain useful at larger font scales.
                stv.setMaxLines(3);
                stv.setEllipsize(TextUtils.TruncateAt.END);
                col.addView(stv);
            }
            row.addView(col, new LinearLayout.LayoutParams(0, LayoutHelper.WRAP_CONTENT, 1f));
            row.setOnClickListener(v -> {
                if (acceptsSelection()) onClick.run();
            });
            return row;
        }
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
            titlePaint.setTextSize(dpf2(11.5f));
            titlePaint.setTypeface(AndroidUtilities.bold());
            touchSlop = ViewConfiguration.get(context).getScaledTouchSlop();
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
                setOutlineProvider(new ViewOutlineProvider() {
                    @Override
                    public void getOutline(View view, Outline outline) {
                        outline.setRoundRect(0, 0, view.getWidth(), view.getHeight(), dp(22));
                    }
                });
                setClipToOutline(true);
            }

            liveVideoView = new LiveVideoBackdropView(context);
            liveVideoView.setVisibility(GONE);
            addView(liveVideoView, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.MATCH_PARENT));

            liveProceduralView = new LiveProceduralBackdropView(context, previewLiveRenderer);
            liveProceduralView.setVisibility(GONE);
            addView(liveProceduralView, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.MATCH_PARENT));

            borderPaint.setStyle(Paint.Style.STROKE);
            borderPaint.setStrokeWidth(dpf2(1f));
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
            float targetRatio = Math.min(0.82f, Math.max(9f / 17.5f, dp(146) / (float) Math.max(1, availH)));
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

            // Optional 3D folder carousel preview
            if (draft.folderCarousel) {
                y += dp(22);
                float cardH = dp(38);
                float centerW = w * 0.40f;
                float cLeft = (w - centerW) * 0.5f;
                tmpRect.set(cLeft, y, cLeft + centerW, y + cardH);
                uiPaint.setColor(ColorUtils.setAlphaComponent(themeBg, 190));
                canvas.drawRoundRect(tmpRect, dp(10), dp(10), uiPaint);
                uiPaint.setStyle(Paint.Style.STROKE);
                uiPaint.setStrokeWidth(dpf2(0.8f));
                uiPaint.setColor(ColorUtils.setAlphaComponent(textPrimary, 48));
                canvas.drawRoundRect(tmpRect, dp(10), dp(10), uiPaint);
                uiPaint.setStyle(Paint.Style.FILL);
                uiPaint.setColor(accent);
                canvas.drawCircle(cLeft + dp(11), y + dp(11), dp(3.8f), uiPaint);
                uiPaint.setColor(ColorUtils.setAlphaComponent(textPrimary, 185));
                tmpRect.set(cLeft + dp(8), y + cardH - dp(9), cLeft + centerW * 0.62f, y + cardH - dp(6));
                canvas.drawRoundRect(tmpRect, dp(2), dp(2), uiPaint);
                y += cardH - dp(10);
            }

            // Miniature chat rows
            y += dp(22);
            float rowH = dp(32);
            for (int i = 0; y + rowH <= h - dp(36); i++) {
                float avR = dp(10);
                float avCx = padX + avR;
                float avCy = y + rowH * 0.5f;
                uiPaint.setColor(avatarColors[i % avatarColors.length]);
                canvas.drawCircle(avCx, avCy, avR, uiPaint);

                float tx = avCx + avR + dp(8);
                float lineW1 = w * (0.34f + (i % 3) * 0.08f);
                float lineW2 = w * (0.44f - (i % 2) * 0.07f);
                uiPaint.setColor(ColorUtils.setAlphaComponent(textPrimary, 210));
                tmpRect.set(tx, avCy - dp(5), Math.min(w - padX - dp(14), tx + lineW1), avCy - dp(1.5f));
                canvas.drawRoundRect(tmpRect, dp(2), dp(2), uiPaint);

                uiPaint.setColor(ColorUtils.setAlphaComponent(textSecondary, 160));
                tmpRect.set(tx, avCy + dp(2), Math.min(w - padX - dp(14), tx + lineW2), avCy + dp(5));
                canvas.drawRoundRect(tmpRect, dp(1.5f), dp(1.5f), uiPaint);
                y += rowH;
            }

            // Miniature bottom tabs pill
            float pillW = w * 0.80f;
            float pillH = dp(22);
            float pillLeft = (w - pillW) * 0.5f;
            float pillTop = h - pillH - dp(10);
            tmpRect.set(pillLeft, pillTop, pillLeft + pillW, pillTop + pillH);
            uiPaint.setColor(ColorUtils.setAlphaComponent(themeBg, 215));
            canvas.drawRoundRect(tmpRect, pillH * 0.5f, pillH * 0.5f, uiPaint);

            for (int i = 0; i < 4; i++) {
                float dotCx = pillLeft + pillW * (0.14f + i * 0.24f);
                uiPaint.setColor(i == 0 ? accent : ColorUtils.setAlphaComponent(textSecondary, 130));
                canvas.drawCircle(dotCx, pillTop + pillH * 0.5f, dp(3.2f), uiPaint);
            }

            canvas.restoreToCount(layer);

            borderPaint.setColor(getThemedColor(Theme.key_divider));
            float hs = borderPaint.getStrokeWidth() * 0.5f;
            tmpRect.set(hs, hs, w - hs, h - hs);
            canvas.drawRoundRect(tmpRect, dp(22) - hs, dp(22) - hs, borderPaint);
        }
    }
}
