package org.telegram.ui;

import static org.telegram.messenger.AndroidUtilities.dp;
import static org.telegram.messenger.LocaleController.getString;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.graphics.Paint;
import android.graphics.RectF;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.ViewConfiguration;
import android.view.accessibility.AccessibilityNodeInfo;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.TextView;

import androidx.core.graphics.ColorUtils;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.R;
import org.telegram.messenger.Utilities;
import org.telegram.messenger.forkgram.MainScreenBackground;
import org.telegram.ui.ActionBar.ActionBar;
import org.telegram.ui.ActionBar.BaseFragment;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Components.LayoutHelper;

import java.lang.ref.WeakReference;

/** Local, read-only comparison. Never spins up a video player or reads chat contents. */
final class WallpaperComparisonActivity extends BaseFragment {
    private static final int MAX_BITMAP_EDGE = 720;
    private static final int SPLIT_STOPS = 100;
    private static final int DARK_SURFACE = 0xff172332;
    private static final int LIGHT_SURFACE = 0xfff0f3f8;
    private static final int DARK_INK = 0xffe7effc;
    private static final int LIGHT_INK = 0xff172332;

    private final int source;
    private final int transparency;
    private final int blur;
    private final boolean zoom;
    private final boolean canLoadLiveStill;
    private boolean liveFallback;
    private Bitmap wallpaper;
    private boolean loading;
    private boolean failed;
    private boolean dark = Theme.isCurrentThemeDark();
    private boolean settingsSample;
    private int before = 50;
    private int generation;

    private ComparisonView comparison;
    private LinearLayout samples;
    private TextView lightButton, darkButton, chatButton, settingsButton, footnote, sliderLabel, beforeLabel, afterLabel;
    private SeekBar slider;

    WallpaperComparisonActivity(int source, int transparency, int blur, boolean zoom, Bitmap cachedOriginal) {
        this.source = source;
        this.transparency = transparency;
        this.blur = blur;
        this.zoom = zoom;
        canLoadLiveStill = MainScreenBackground.isLiveVideo(source) || source == MainScreenBackground.SOURCE_LIVE_APK_ART;
        // The editor's cached bitmap for these sources may already be a substituted preset.
        wallpaper = !canLoadLiveStill && cachedOriginal != null && !cachedOriginal.isRecycled() ? cachedOriginal : null;
    }

    @Override public View createView(Context context) {
        setHasOwnBackground(true);
        actionBar.setBackButtonImage(R.drawable.ic_ab_back);
        actionBar.setAllowOverlayTitle(true);
        actionBar.setTitle(getString(R.string.ModWallpaperCompareTitle));
        actionBar.setActionBarMenuOnItemClick(new ActionBar.ActionBarMenuOnItemClick() {
            @Override public void onItemClick(int id) {
                if (id == -1) finishFragment();
            }
        });

        ScrollView root = new ScrollView(context);
        root.setLayoutDirection(LocaleController.isRTL ? View.LAYOUT_DIRECTION_RTL : View.LAYOUT_DIRECTION_LTR);
        root.setFillViewport(true);
        root.setClipToPadding(false);

        LinearLayout content = new LinearLayout(context);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(dp(16), dp(12), dp(16), dp(24));
        root.addView(content, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));

        LinearLayout themeRow = row(context, content, 0, 8);
        lightButton = choice(context, themeRow, R.string.ModWallpaperCompareLight, () -> setDark(false), false);
        darkButton = choice(context, themeRow, R.string.ModWallpaperCompareDark, () -> setDark(true), true);
        LinearLayout sampleRow = row(context, content, 0, 12);
        chatButton = choice(context, sampleRow, R.string.ModWallpaperCompareChat, () -> setSample(false), false);
        settingsButton = choice(context, sampleRow, R.string.ModWallpaperCompareSettings, () -> setSample(true), true);

        LinearLayout labels = row(context, content, 0, 5);
        beforeLabel = label(context, R.string.ModWallpaperCompareBefore, 14, true);
        afterLabel = label(context, R.string.ModWallpaperCompareAfter, 14, true);
        afterLabel.setGravity(Gravity.END | Gravity.CENTER_VERTICAL);
        labels.addView(beforeLabel, new LinearLayout.LayoutParams(0, LayoutHelper.WRAP_CONTENT, 1));
        labels.addView(afterLabel, new LinearLayout.LayoutParams(0, LayoutHelper.WRAP_CONTENT, 1));

        FrameLayout preview = new FrameLayout(context);
        preview.setClipToOutline(true);
        GradientDrawable previewFrame = new GradientDrawable();
        previewFrame.setCornerRadius(dp(18));
        previewFrame.setColor(Color.TRANSPARENT);
        previewFrame.setStroke(Math.max(1, dp(0.6f)), 0x24ffffff);
        preview.setBackground(previewFrame);
        comparison = new ComparisonView(context);
        preview.addView(comparison, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.MATCH_PARENT));
        samples = new LinearLayout(context);
        samples.setOrientation(LinearLayout.VERTICAL);
        samples.setPadding(dp(16), dp(12), dp(16), dp(12));
        samples.setGravity(Gravity.CENTER_VERTICAL);
        samples.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
        preview.addView(samples, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.MATCH_PARENT));
        // A sample represents shape and contrast only; it is not a real chat or setting.
        preview.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
        content.addView(preview, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, 280));

        sliderLabel = label(context, R.string.ModWallpaperCompareSplit, 14, true);
        content.addView(sliderLabel, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 8, 0, 0));
        slider = new SeekBar(context);
        slider.setMax(SPLIT_STOPS);
        slider.setKeyProgressIncrement(5);
        slider.setProgress(before);
        slider.setContentDescription(getString(R.string.ModWallpaperCompareSplit));
        slider.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar bar, int value, boolean fromUser) {
                before = value;
                if (comparison != null) comparison.invalidate();
            }

            @Override public void onStartTrackingTouch(SeekBar bar) {}
            @Override public void onStopTrackingTouch(SeekBar bar) {}
        });
        content.addView(slider, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, 48));
        footnote = label(context, R.string.ModWallpaperCompareExplanation, 13, false);
        content.addView(footnote, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 5, 0, 0));

        fragmentView = root;
        applyColors();
        rebuildSamples();
        if (wallpaper == null && !loading && !failed) loadOriginal();
        updateFootnote();
        return fragmentView;
    }

    @Override public void onThemeColorsChanged() {
        super.onThemeColorsChanged();
        if (fragmentView != null) applyColors();
    }

    @Override public void onFragmentDestroy() {
        generation++;
        loading = false;
        wallpaper = null;
        super.onFragmentDestroy();
    }

    private void setDark(boolean value) {
        if (dark == value) return;
        dark = value;
        applyColors();
        rebuildSamples();
        comparison.invalidate();
    }

    private void setSample(boolean value) {
        if (settingsSample == value) return;
        settingsSample = value;
        applyColors();
        rebuildSamples();
    }

    private void applyColors() {
        LumaScreenPalette p = LumaScreenPalette.from(getResourceProvider());
        fragmentView.setBackgroundColor(p.page());
        setChoice(lightButton, !dark, p);
        setChoice(darkButton, dark, p);
        setChoice(chatButton, !settingsSample, p);
        setChoice(settingsButton, settingsSample, p);
        sliderLabel.setTextColor(p.text());
        beforeLabel.setTextColor(p.text());
        afterLabel.setTextColor(p.text());
        footnote.setTextColor(p.secondary());
        slider.setProgressTintList(ColorStateList.valueOf(p.accentFill()));
        slider.setThumbTintList(ColorStateList.valueOf(p.accentFill()));
    }

    private void setChoice(TextView choice, boolean selected, LumaScreenPalette p) {
        choice.setSelected(selected);
        choice.setTextColor(selected ? p.onAccent() : p.surfaceText());
        choice.setBackground(Theme.createSimpleSelectorRoundRectDrawable(dp(12),
                selected ? p.accentFill() : p.surface(), p.selector(), Color.WHITE));
    }

    private static LinearLayout row(Context context, LinearLayout parent, int top, int bottom) {
        LinearLayout row = new LinearLayout(context);
        row.setOrientation(LinearLayout.HORIZONTAL);
        parent.addView(row, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT,
                0, top, 0, bottom));
        return row;
    }

    private static TextView label(Context context, int label, int size, boolean bold) {
        TextView text = new TextView(context);
        text.setText(getString(label));
        text.setTextSize(TypedValue.COMPLEX_UNIT_SP, size);
        text.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
        if (bold) text.setTypeface(AndroidUtilities.bold());
        return text;
    }

    private static TextView choice(Context context, LinearLayout parent, int label, Runnable onClick, boolean second) {
        TextView chip = new TextView(context) {
            @Override public void onInitializeAccessibilityNodeInfo(AccessibilityNodeInfo info) {
                super.onInitializeAccessibilityNodeInfo(info);
                info.setClassName(android.widget.Button.class.getName());
            }
        };
        chip.setText(getString(label));
        chip.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        chip.setTypeface(AndroidUtilities.bold());
        chip.setGravity(Gravity.CENTER);
        chip.setFocusable(true);
        chip.setMinHeight(dp(48));
        chip.setPadding(dp(8), dp(6), dp(8), dp(6));
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(0, LayoutHelper.WRAP_CONTENT, 1f);
        if (second) params.setMarginStart(dp(8));
        parent.addView(chip, params);
        chip.setOnClickListener(v -> onClick.run());
        return chip;
    }

    private void rebuildSamples() {
        samples.removeAllViews();
        final Context context = samples.getContext();
        addSample(context, settingsSample ? R.string.ModWallpaperCompareSettings : R.string.ModWallpaperCompareChatSampleTitle,
                true, Gravity.START, false);
        if (settingsSample) {
            addSample(context, R.string.ModWallpaperCompareSettingsSampleTop, false, Gravity.FILL_HORIZONTAL, false);
            addSample(context, R.string.ModWallpaperCompareSettingsSampleBottom, false, Gravity.FILL_HORIZONTAL, false);
        } else {
            addSample(context, R.string.ModWallpaperCompareChatSampleTop, false, Gravity.START, false);
            addSample(context, R.string.ModWallpaperCompareChatSampleBottom, false, Gravity.END, true);
        }
    }

    private void addSample(Context context, int title, boolean heading, int gravity, boolean outgoing) {
        final TextView label = label(context, title, heading ? 15 : 14, heading);
        label.setMaxWidth(dp(270));
        label.setTextColor(dark ? DARK_INK : LIGHT_INK);
        label.setPadding(dp(13), dp(9), dp(13), dp(9));
        final int card = outgoing ? (dark ? 0xff274968 : 0xffd9ecff) : (dark ? DARK_SURFACE : LIGHT_SURFACE);
        label.setBackground(Theme.createRoundRectDrawable(dp(14), card));
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                gravity == Gravity.FILL_HORIZONTAL ? LayoutHelper.MATCH_PARENT : LayoutHelper.WRAP_CONTENT,
                LayoutHelper.WRAP_CONTENT);
        params.gravity = gravity;
        params.bottomMargin = dp(8);
        samples.addView(label, params);
    }

    private void loadOriginal() {
        loading = true;
        final int token = ++generation;
        final int selected = source == MainScreenBackground.SOURCE_NONE
                ? MainScreenBackground.SOURCE_PRESET_MOUNTAINS : source;
        final boolean realStill = canLoadLiveStill;
        final WeakReference<WallpaperComparisonActivity> owner = new WeakReference<>(this);
        Utilities.globalQueue.postRunnable(() -> {
            Bitmap result = null;
            boolean usedFallback = false;
            try {
                Bitmap original = realStill
                        ? MainScreenBackground.loadLiveWallpaperStill(selected, false, 360, 640)
                        : MainScreenBackground.loadBaseBitmap(selected, false, 360, 640);
                if (realStill && original == null) {
                    usedFallback = true;
                    original = MainScreenBackground.loadBaseBitmap(MainScreenBackground.SOURCE_PRESET_MOUNTAINS, false, 360, 640);
                }
                if (original != null) {
                    int longest = Math.max(original.getWidth(), original.getHeight());
                    if (longest > MAX_BITMAP_EDGE) {
                        float scale = MAX_BITMAP_EDGE / (float) longest;
                        result = Bitmap.createScaledBitmap(original,
                                Math.max(1, Math.round(original.getWidth() * scale)),
                                Math.max(1, Math.round(original.getHeight() * scale)), true);
                        if (result != original) original.recycle();
                    } else {
                        result = original;
                    }
                }
            } catch (RuntimeException unsupportedImage) {
                // Stay on the local color fallback rather than logging selected media metadata.
            }
            final Bitmap image = result;
            final boolean fallback = usedFallback;
            AndroidUtilities.runOnUIThread(() -> {
                WallpaperComparisonActivity activity = owner.get();
                if (activity == null || activity.generation != token) {
                    if (image != null) image.recycle();
                    return;
                }
                activity.loading = false;
                activity.liveFallback = fallback;
                activity.failed = image == null;
                activity.wallpaper = image;
                if (activity.comparison != null) activity.comparison.invalidate();
                activity.updateFootnote();
            });
        });
    }

    private void updateFootnote() {
        if (footnote == null) return;
        int detail = loading ? R.string.ModWallpaperCompareLoading
                : failed ? R.string.ModWallpaperCompareUnavailable
                : source == MainScreenBackground.SOURCE_NONE ? R.string.ModWallpaperCompareDefaultSample
                : liveFallback ? R.string.ModWallpaperCompareLiveFallback
                : MainScreenBackground.isSystemLiveWallpaper(source) ? R.string.ModWallpaperCompareSystemSample
                : MainScreenBackground.isLiveWallpaper(source) ? R.string.ModWallpaperCompareLiveStill
                : 0;
        footnote.setText(detail == 0 ? getString(R.string.ModWallpaperCompareExplanation)
                : getString(R.string.ModWallpaperCompareExplanation) + "\n" + getString(detail));
    }

    private final class ComparisonView extends View {
        private final Paint imagePaint = new Paint(Paint.FILTER_BITMAP_FLAG);
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF target = new RectF();
        private final int touchSlop;
        private boolean trackingDivider;
        private boolean dragging;
        private float downX, downY;

        ComparisonView(Context context) {
            super(context);
            setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
            touchSlop = ViewConfiguration.get(context).getScaledTouchSlop();
        }

        @Override public boolean onTouchEvent(MotionEvent event) {
            switch (event.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    downX = event.getX();
                    downY = event.getY();
                    final float divider = WallpaperCompareGeometry.divider(getWidth(), before,
                            getLayoutDirection() == LAYOUT_DIRECTION_RTL);
                    trackingDivider = Math.abs(downX - divider) <= dp(24);
                    dragging = false;
                    return trackingDivider;
                case MotionEvent.ACTION_MOVE:
                    if (!trackingDivider) return false;
                    float dx = Math.abs(event.getX() - downX), dy = Math.abs(event.getY() - downY);
                    if (!dragging && dx > touchSlop && dx > dy) {
                        dragging = true;
                        getParent().requestDisallowInterceptTouchEvent(true);
                    }
                    if (dragging && slider != null) slider.setProgress(
                            WallpaperCompareGeometry.beforePercent(getWidth(), event.getX(),
                                    getLayoutDirection() == LAYOUT_DIRECTION_RTL));
                    return true;
                case MotionEvent.ACTION_POINTER_DOWN:
                case MotionEvent.ACTION_CANCEL:
                case MotionEvent.ACTION_UP:
                    boolean handled = trackingDivider;
                    trackingDivider = dragging = false;
                    getParent().requestDisallowInterceptTouchEvent(false);
                    return handled;
                default:
                    return trackingDivider;
            }
        }

        @Override protected void onDraw(Canvas canvas) {
            int w = getWidth(), h = getHeight();
            if (w <= 0 || h <= 0) return;
            final int surface = dark ? DARK_SURFACE : LIGHT_SURFACE;
            canvas.drawColor(surface);
            final Bitmap image = wallpaper;
            if (image != null && !image.isRecycled() && (canvas.isHardwareAccelerated()
                    || android.os.Build.VERSION.SDK_INT < 26 || image.getConfig() != Bitmap.Config.HARDWARE)) {
                final float scale = Math.max(w / (float) image.getWidth(), h / (float) image.getHeight()) * (zoom ? 1.14f : 1f);
                final float dw = image.getWidth() * scale, dh = image.getHeight() * scale;
                target.set((w - dw) * .5f, (h - dh) * .5f, (w + dw) * .5f, (h + dh) * .5f);
                canvas.drawBitmap(image, null, target, imagePaint);
            }
            final boolean rtl = getLayoutDirection() == LAYOUT_DIRECTION_RTL;
            final float x = WallpaperCompareGeometry.divider(w, before, rtl);
            final int alpha = MainScreenBackground.getAdaptiveScrimAlpha(getContext(), dark, transparency, blur, false);
            paint.setColor(ColorUtils.setAlphaComponent(surface, alpha));
            canvas.drawRect(rtl ? 0 : x, 0, rtl ? x : w, h, paint);
            if (before > 0 && before < SPLIT_STOPS) {
                paint.setColor(0x9a000000);
                canvas.drawRect(x - dp(2), 0, x + dp(2), h, paint);
                paint.setColor(Color.WHITE);
                canvas.drawRect(x - dp(1), 0, x + dp(1), h, paint);
            }
        }
    }
}
