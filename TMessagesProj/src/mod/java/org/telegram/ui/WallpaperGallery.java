package org.telegram.ui;

import static org.telegram.messenger.AndroidUtilities.dp;
import static org.telegram.ui.Components.LayoutHelper.MATCH_PARENT;
import static org.telegram.ui.Components.LayoutHelper.WRAP_CONTENT;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Outline;
import android.graphics.Paint;
import android.graphics.PorterDuff;
import android.graphics.RectF;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.InsetDrawable;
import android.os.Build;
import android.text.TextUtils;
import android.util.SparseArray;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewOutlineProvider;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.RadioButton;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.core.graphics.ColorUtils;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.R;
import org.telegram.messenger.SharedConfig;
import org.telegram.messenger.Utilities;
import org.telegram.messenger.forkgram.MainScreenBackground;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Components.CubicBezierInterpolator;
import org.telegram.ui.Components.CustomUiDrawHelper;
import org.telegram.ui.Components.LayoutHelper;

import java.lang.ref.WeakReference;
import java.util.concurrent.ConcurrentHashMap;

/** The editor and Studio share the same previews and selection feedback. */
final class WallpaperGallery extends LinearLayout {
    private static final String CREDIT = "© swisstopo";
    private static final float TILE_RADIUS_DP = 16f;
    private static final float BADGE_SIZE_DP = 22f;
    // Both screens can reuse a displayed image immediately, even when globalQueue is busy.
    private static final ConcurrentHashMap<Integer, WeakReference<Bitmap>> thumbnails = new ConcurrentHashMap<>();
    private final SparseArray<Tile> tiles = new SparseArray<>();
    private final Utilities.Callback<Integer> onSelect;
    private final TextView winterTitle;
    private int accent;
    private int surface;
    private int sectionTextColor;
    private boolean darkSurface;

    WallpaperGallery(Context context, int selected, int accent, Utilities.Callback<Integer> onSelect) {
        this(context, selected, accent, onSelect, false);
    }

    /** The winter shortcut has the same draft callback and selected semantics as the main gallery. */
    WallpaperGallery(Context context, int selected, int accent, Utilities.Callback<Integer> onSelect, boolean winterOnly) {
        super(context);
        this.surface = resolveSolidSurface(Theme.getColor(Theme.key_dialogBackground));
        this.darkSurface = ColorUtils.calculateLuminance(surface) <= 0.45;
        this.sectionTextColor = CustomUiDrawHelper.readableText(Theme.getColor(Theme.key_dialogTextBlack), surface);
        this.accent = CustomUiDrawHelper.ensureContrast(accent, surface, 3.0);
        this.onSelect = onSelect;
        setOrientation(VERTICAL);
        setClipChildren(false);
        setClipToPadding(false);
        setLayoutDirection(LocaleController.isRTL ? LAYOUT_DIRECTION_RTL : LAYOUT_DIRECTION_LTR);
        if (!winterOnly) {
            PreviewGrid row = new PreviewGrid(context);
            for (WallpaperPreset preset : WallpaperPreset.LIVE) {
                row.addView(new Tile(context, preset, true));
            }
            addView(row, new LayoutParams(MATCH_PARENT, WRAP_CONTENT));
            addView(new Tile(context, WallpaperPreset.MOUNTAINS, false),
                    LayoutHelper.createLinear(MATCH_PARENT, WRAP_CONTENT, 0, 8, 0, 0));
        }
        winterTitle = new TextView(context);
        winterTitle.setText(LocaleController.getString(R.string.LumaWallpaperWinterSection));
        winterTitle.setTextColor(sectionTextColor);
        winterTitle.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f);
        winterTitle.setTypeface(AndroidUtilities.bold());
        winterTitle.setGravity(LocaleController.isRTL ? Gravity.RIGHT : Gravity.LEFT);
        if (Build.VERSION.SDK_INT >= 28) winterTitle.setAccessibilityHeading(true);
        addView(winterTitle, LayoutHelper.createLinear(MATCH_PARENT, WRAP_CONTENT, 0, winterOnly ? 0 : 14, 0, 7));
        PreviewGrid winter = new PreviewGrid(context);
        for (WallpaperPreset preset : WallpaperPreset.WINTER) {
            winter.addView(new Tile(context, preset, false));
        }
        addView(winter, new LayoutParams(MATCH_PARENT, WRAP_CONTENT));
        select(selected);
    }

    void select(int source) {
        for (int i = 0; i < tiles.size(); i++) {
            tiles.valueAt(i).setSelected(tiles.keyAt(i) == source);
        }
    }

    private static int resolveSolidSurface(int rawSurface) {
        if (Color.alpha(rawSurface) == 255) return rawSurface;
        int fallback = ColorUtils.setAlphaComponent(Theme.getColor(Theme.key_windowBackgroundWhite), 255);
        return Color.alpha(rawSurface) > 0 ? ColorUtils.compositeColors(rawSurface, fallback) : fallback;
    }

    /** Chrome only: never replace an ImageView, schedule a thumbnail, or select a source. */
    void updateAccent(int requested) {
        int nextSurface = resolveSolidSurface(Theme.getColor(Theme.key_dialogBackground));
        int nextText = Theme.getColor(Theme.key_dialogTextBlack);
        updateChrome(requested, nextSurface, nextText);
    }

    /** Theme-aware chrome update for hosts using a local resource palette. */
    void updateChrome(int requested, int nextSurface, int nextText) {
        final int solidSurface = ColorUtils.setAlphaComponent(nextSurface, 255);
        final int resolvedAccent = CustomUiDrawHelper.ensureContrast(requested, solidSurface, 3.0);
        final int resolvedText = CustomUiDrawHelper.readableText(nextText, solidSurface);
        if (accent == resolvedAccent && surface == solidSurface && sectionTextColor == resolvedText) return;
        accent = resolvedAccent;
        surface = solidSurface;
        darkSurface = ColorUtils.calculateLuminance(solidSurface) <= 0.45;
        sectionTextColor = resolvedText;
        winterTitle.setTextColor(sectionTextColor);
        for (int i = 0; i < tiles.size(); i++) tiles.valueAt(i).updateAccent();
    }

    /** Keep the native three-across arrangement when there is room. At a large font or
     * narrow width wrap the existing views instead of clipping labels or adding a nested scroller. */
    private static final class PreviewGrid extends ViewGroup {
        private int columns, tileHeight;

        PreviewGrid(Context context) {
            super(context);
            setClipChildren(false);
            setClipToPadding(false);
        }

        @Override protected void onMeasure(int widthSpec, int heightSpec) {
            final int gap = dp(8);
            final float textPx = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, 12, getResources().getDisplayMetrics());
            final int minimum = Math.max(dp(92), Math.round(textPx * 6.8f));
            final int count = getChildCount();
            final int width = MeasureSpec.getMode(widthSpec) == MeasureSpec.UNSPECIFIED
                ? count * minimum + Math.max(0, count - 1) * gap : MeasureSpec.getSize(widthSpec);
            columns = Math.max(1, Math.min(count, (width + gap) / (minimum + gap)));
            tileHeight = Math.max(dp(140), dp(68) + Math.round(2.7f * textPx));
            final int rows = (count + columns - 1) / columns;
            for (int i = 0; i < count; i++) {
                int n = Math.min(columns, count - i / columns * columns);
                int free = Math.max(0, width - gap * (n - 1));
                int column = i % columns;
                int tileWidth = free * (column + 1) / n - free * column / n;
                getChildAt(i).measure(MeasureSpec.makeMeasureSpec(tileWidth, MeasureSpec.EXACTLY),
                    MeasureSpec.makeMeasureSpec(tileHeight, MeasureSpec.EXACTLY));
            }
            setMeasuredDimension(resolveSize(width, widthSpec), resolveSize(rows * tileHeight + Math.max(0, rows - 1) * gap, heightSpec));
        }

        @Override protected void onLayout(boolean changed, int l, int t, int r, int b) {
            int offset = 0;
            final int gap = dp(8);
            for (int i = 0; i < getChildCount(); i++) {
                if (i % columns == 0) offset = 0;
                View child = getChildAt(i);
                int top = i / columns * (tileHeight + gap);
                int left = LocaleController.isRTL ? getWidth() - offset - child.getMeasuredWidth() : offset;
                child.layout(left, top, left + child.getMeasuredWidth(), top + tileHeight);
                offset += child.getMeasuredWidth() + gap;
            }
        }

        @Override protected LayoutParams generateDefaultLayoutParams() {
            return new LayoutParams(WRAP_CONTENT, WRAP_CONTENT);
        }
    }

    private static final class Thumbnail extends ImageView {
        private final int source;
        private final boolean live;
        private final Runnable load = this::loadThumbnail;

        Thumbnail(Context context, int source, boolean live) {
            super(context);
            this.source = source;
            this.live = live;
            setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
            setScaleType(ScaleType.CENTER_CROP);
        }

        private Bitmap cachedThumbnail() {
            WeakReference<Bitmap> ref = thumbnails.get(source);
            return ref == null ? null : ref.get();
        }

        @Override
        protected void onAttachedToWindow() {
            super.onAttachedToWindow();
            if (getDrawable() != null) return;
            Bitmap cached = cachedThumbnail();
            if (cached != null) setImageBitmap(cached);
            else Utilities.globalQueue.postRunnable(load);
        }

        @Override
        protected void onDetachedFromWindow() {
            if (getDrawable() == null) Utilities.globalQueue.cancelRunnable(load);
            animate().cancel();
            setAlpha(1f);
            super.onDetachedFromWindow();
        }

        private void loadThumbnail() {
            // A second gallery may have queued the same source while this one was waiting.
            Bitmap sample = cachedThumbnail();
            if (sample == null) {
                // Keep the 1792px mountain asset at 2x decoder subsampling for the wide tile.
                sample = live ? MainScreenBackground.createPresetBitmap(source, 234, 360)
                        : MainScreenBackground.isWinterPreset(source) ? MainScreenBackground.createPresetBitmap(source, 414, 294)
                        : MainScreenBackground.createPresetBitmap(source, 888, 296);
                if (sample == null) return;
                sample.prepareToDraw();
                thumbnails.put(source, new WeakReference<>(sample));
            }
            Bitmap result = sample;
            AndroidUtilities.runOnUIThread(() -> {
                if (!isAttachedToWindow() || getDrawable() != null) return;
                if (SharedConfig.animationsEnabled()) {
                    setAlpha(0f);
                    setImageBitmap(result);
                    animate().alpha(1f).setDuration(180).setInterpolator(CubicBezierInterpolator.EASE_OUT).start();
                } else {
                    setImageBitmap(result);
                }
            });
        }
    }

    private final class Tile extends FrameLayout {
        private final ImageView check;
        private FrameLayout playBadge;
        private final GradientDrawable fill = new GradientDrawable();
        private final Paint cutoutPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint rimPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint badgeShadowPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint badgeRingPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF rimRect = new RectF();
        private final float tileRadiusPx;
        private final ValueAnimator.AnimatorUpdateListener checkAnimListener = a -> invalidate();
        private final TextView title;
        private final View captionScrim;
        private TextView credit;

        Tile(Context context, WallpaperPreset preset, boolean live) {
            super(context);
            tiles.put(preset.source, this);
            setFocusable(true);
            String name = preset.name();
            boolean mountain = preset == WallpaperPreset.MOUNTAINS;
            setContentDescription(name + (live ? ", " + LocaleController.getString(R.string.MainBgLiveSection)
                    : mountain ? ", " + CREDIT : ""));
            tileRadiusPx = AndroidUtilities.dpf2(TILE_RADIUS_DP);
            GradientDrawable tileBg = new GradientDrawable();
            tileBg.setColor(0xff111625);
            tileBg.setCornerRadius(tileRadiusPx);
            setBackground(tileBg);
            setOutlineProvider(new ViewOutlineProvider() {
                @Override
                public void getOutline(View view, Outline outline) {
                    outline.setRoundRect(0, 0, view.getWidth(), view.getHeight(), tileRadiusPx);
                }
            });
            setClipToOutline(true);
            setElevation(AndroidUtilities.dpf2(1.5f));

            cutoutPaint.setStyle(Paint.Style.STROKE);
            rimPaint.setStyle(Paint.Style.STROKE);
            badgeRingPaint.setStyle(Paint.Style.STROKE);

            addView(new Thumbnail(context, preset.source, live), LayoutHelper.createFrame(MATCH_PARENT, MATCH_PARENT));

            captionScrim = new View(context);
            captionScrim.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
            captionScrim.setBackground(new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                    new int[]{0x00050a14, 0x36050a14, 0x94050a14, 0xe6050a14}));
            addView(captionScrim, LayoutHelper.createFrame(MATCH_PARENT, 64, Gravity.BOTTOM));

            title = new TextView(context);
            title.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
            title.setText(name);
            title.setTextColor(Color.WHITE);
            title.setTypeface(AndroidUtilities.bold());
            title.setShadowLayer(AndroidUtilities.dpf2(2.2f), 0f, AndroidUtilities.dpf2(0.8f), 0x94000000);
            title.setGravity(Gravity.BOTTOM | (live ? Gravity.CENTER_HORIZONTAL : (LocaleController.isRTL ? Gravity.RIGHT : Gravity.LEFT)));
            title.setMaxLines(2);
            title.setEllipsize(TextUtils.TruncateAt.END);
            title.setTextSize(TypedValue.COMPLEX_UNIT_SP, live ? 12 : 14);
            title.setPadding(dp(live ? 4 : 14), 0, dp(live ? 4 : 14), dp(10));
            addView(title, LayoutHelper.createFrame(MATCH_PARENT, 64, Gravity.BOTTOM));

            if (live) {
                playBadge = new FrameLayout(context);
                playBadge.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
                GradientDrawable playBg = new GradientDrawable();
                playBg.setShape(GradientDrawable.OVAL);
                playBg.setColor(0xbe080e1c);
                playBadge.setBackground(playBg);
                ImageView play = new ImageView(context);
                play.setImageResource(R.drawable.ic_play);
                play.setColorFilter(Color.WHITE, PorterDuff.Mode.SRC_IN);
                play.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
                play.setScaleType(ImageView.ScaleType.FIT_CENTER);
                FrameLayout.LayoutParams iconLp = LayoutHelper.createFrame(10, 10, Gravity.CENTER);
                iconLp.leftMargin = dp(0.8f);
                playBadge.addView(play, iconLp);
                addView(playBadge, LayoutHelper.createFrame(22, 22,
                        (LocaleController.isRTL ? Gravity.RIGHT : Gravity.LEFT) | Gravity.TOP, 7, 7, 7, 0));
            } else if (mountain) {
                credit = new TextView(context);
                credit.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
                credit.setText(CREDIT);
                credit.setTextColor(0xebffffff);
                credit.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
                credit.setShadowLayer(AndroidUtilities.dpf2(2f), 0f, AndroidUtilities.dpf2(0.8f), 0xb8000000);
                credit.setTextDirection(View.TEXT_DIRECTION_LTR);
                addView(credit, LayoutHelper.createFrame(WRAP_CONTENT, WRAP_CONTENT,
                        Gravity.BOTTOM | (LocaleController.isRTL ? Gravity.LEFT : Gravity.RIGHT), 14, 0, 14, 11));
            }

            check = new ImageView(context);
            check.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
            check.setImageResource(R.drawable.msg_check_s);
            check.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
            fill.setShape(GradientDrawable.OVAL);
            check.setBackground(new InsetDrawable(fill, dp(1.8f)));
            check.setPadding(dp(4), dp(4), dp(4), dp(4));
            check.setVisibility(INVISIBLE);
            addView(check, LayoutHelper.createFrame((int) BADGE_SIZE_DP, (int) BADGE_SIZE_DP,
                    (LocaleController.isRTL ? Gravity.LEFT : Gravity.RIGHT) | Gravity.TOP, 6, 6, 6, 0));
            updateAccent();
            setOnFocusChangeListener((v, focused) -> invalidate());

            setOnClickListener(v -> {
                CustomUiDrawHelper.performHaptic(v, false);
                select(preset.source);
                onSelect.run(preset.source);
            });
        }

        @Override
        public void onInitializeAccessibilityNodeInfo(AccessibilityNodeInfo info) {
            super.onInitializeAccessibilityNodeInfo(info);
            info.setClassName(RadioButton.class.getName());
            info.setCheckable(true);
            info.setChecked(isSelected());
            info.setSelected(false);
        }

        @Override protected void onMeasure(int widthSpec, int heightSpec) {
            final int width = MeasureSpec.getSize(widthSpec);
            final int titleHeight = Math.max(dp(60), title.getLineHeight() * 2 + title.getPaddingBottom() + dp(4));
            int creditRow = 0;
            if (credit != null) {
                final int space = dp(22) + (int) Math.ceil(credit.getPaint().measureText(CREDIT));
                final boolean stack = width - space - dp(14) < Math.max(dp(104), Math.round(title.getTextSize() * 7f));
                if (stack) {
                    credit.measure(MeasureSpec.makeMeasureSpec(Math.max(0, width - dp(28)), MeasureSpec.AT_MOST),
                        MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED));
                    creditRow = credit.getMeasuredHeight() + dp(11);
                }
                int end = stack ? dp(14) : space;
                title.setPadding(LocaleController.isRTL ? end : dp(14), 0, LocaleController.isRTL ? dp(14) : end, dp(10));
            }
            FrameLayout.LayoutParams textParams = (FrameLayout.LayoutParams) title.getLayoutParams();
            textParams.height = titleHeight;
            textParams.bottomMargin = creditRow;
            captionScrim.getLayoutParams().height = titleHeight + creditRow + dp(6);
            if (credit != null && MeasureSpec.getMode(heightSpec) != MeasureSpec.EXACTLY) {
                int height = resolveSize(Math.max(dp(104), dp(34) + titleHeight + creditRow), heightSpec);
                heightSpec = MeasureSpec.makeMeasureSpec(height, MeasureSpec.EXACTLY);
            }
            super.onMeasure(widthSpec, heightSpec);
        }

        @Override
        protected boolean drawChild(@NonNull Canvas canvas, View child, long drawingTime) {
            if (child == playBadge && child.getVisibility() == VISIBLE) {
                final float a = child.getAlpha();
                if (a > 0.005f) {
                    final float cx = (child.getLeft() + child.getRight()) * 0.5f;
                    final float cy = (child.getTop() + child.getBottom()) * 0.5f;
                    final float r = Math.min(child.getWidth(), child.getHeight()) * 0.5f;
                    // Multi-layer ambient drop shadow keeps the live badge crisp over snowy tiles.
                    drawBadgeShadow(canvas, cx, cy, r, 1f, a, 46, 54, 62);
                    final boolean drawn = super.drawChild(canvas, child, drawingTime);
                    final float stroke = Math.max(1f, AndroidUtilities.dpf2(0.65f));
                    badgeRingPaint.setStrokeWidth(stroke);
                    badgeRingPaint.setColor(ColorUtils.setAlphaComponent(Color.WHITE, Math.round(92 * a)));
                    canvas.drawCircle(cx, cy, Math.max(0f, r - stroke * 0.5f), badgeRingPaint);
                    return drawn;
                }
            } else if (child == check && child.getVisibility() == VISIBLE) {
                final float a = child.getAlpha();
                if (a > 0.005f) {
                    final float s = child.getScaleX();
                    final float cx = (child.getLeft() + child.getRight()) * 0.5f;
                    final float cy = (child.getTop() + child.getBottom()) * 0.5f;
                    final float r = Math.min(child.getWidth(), child.getHeight()) * 0.5f * s;
                    // Soft ambient lift + outer hairline keeps the white cutout legible on white snow.
                    drawBadgeShadow(canvas, cx, cy, r, s, a,
                            darkSurface ? 54 : 42,
                            darkSurface ? 62 : 48,
                            56);
                    final float hairline = Math.max(1f, AndroidUtilities.dpf2(0.65f));
                    badgeRingPaint.setStrokeWidth(hairline);
                    badgeRingPaint.setColor(ColorUtils.setAlphaComponent(Color.BLACK,
                            Math.round((darkSurface ? 58 : 42) * a)));
                    canvas.drawCircle(cx, cy, r + hairline * 0.5f, badgeRingPaint);
                    badgeShadowPaint.setColor(ColorUtils.setAlphaComponent(surface, Math.round(248 * a)));
                    canvas.drawCircle(cx, cy, r, badgeShadowPaint);
                }
            }
            return super.drawChild(canvas, child, drawingTime);
        }

        private void drawBadgeShadow(Canvas canvas, float cx, float cy, float r, float scale, float alpha,
                                     int outerA, int midA, int tightA) {
            badgeShadowPaint.setColor(ColorUtils.setAlphaComponent(Color.BLACK, Math.round(outerA * alpha)));
            canvas.drawCircle(cx, cy + AndroidUtilities.dpf2(1.5f) * scale, r + AndroidUtilities.dpf2(2.4f) * scale, badgeShadowPaint);
            badgeShadowPaint.setColor(ColorUtils.setAlphaComponent(Color.BLACK, Math.round(midA * alpha)));
            canvas.drawCircle(cx, cy + AndroidUtilities.dpf2(0.95f) * scale, r + AndroidUtilities.dpf2(1.3f) * scale, badgeShadowPaint);
            badgeShadowPaint.setColor(ColorUtils.setAlphaComponent(Color.BLACK, Math.round(tightA * alpha)));
            canvas.drawCircle(cx, cy + AndroidUtilities.dpf2(0.45f) * scale, r + AndroidUtilities.dpf2(0.5f) * scale, badgeShadowPaint);
        }

        @Override
        protected void dispatchDraw(@NonNull Canvas canvas) {
            super.dispatchDraw(canvas);
            final int w = getWidth();
            final int h = getHeight();
            if (w <= 0 || h <= 0) return;

            final float radius = Math.min(tileRadiusPx, Math.min(w, h) * 0.5f);
            final boolean selected = isSelected();
            final boolean highlighted = isFocused() || isPressed();

            if (highlighted || selected) {
                final float outerStroke = AndroidUtilities.dpf2(2.2f);
                final float cutoutStroke = AndroidUtilities.dpf2(1.8f);
                final float overlap = AndroidUtilities.dpf2(0.4f);
                final float cutoutDrawW = cutoutStroke + overlap;
                final float innerInset = outerStroke - overlap + cutoutDrawW * 0.5f;
                final float innerRadius = Math.max(0f, radius - innerInset);
                cutoutPaint.setStrokeWidth(cutoutDrawW);
                cutoutPaint.setColor(highlighted ? 0xd0050a14 : ColorUtils.setAlphaComponent(surface, 236));
                rimRect.set(innerInset, innerInset, w - innerInset, h - innerInset);
                canvas.drawRoundRect(rimRect, innerRadius, innerRadius, cutoutPaint);

                final float outerHalf = outerStroke * 0.5f;
                final float outerRadius = Math.max(0f, radius - outerHalf);
                rimPaint.setStrokeWidth(outerStroke);
                rimPaint.setColor(highlighted ? Color.WHITE : accent);
                rimRect.set(outerHalf, outerHalf, w - outerHalf, h - outerHalf);
                canvas.drawRoundRect(rimRect, outerRadius, outerRadius, rimPaint);
            } else {
                // Crisp 0.75dp hairline rim prevents bright wallpapers from bleeding into light surfaces.
                final float stroke = Math.max(1f, AndroidUtilities.dpf2(0.75f));
                final float half = stroke * 0.5f;
                final float rimRadius = Math.max(0f, radius - half);
                rimPaint.setStrokeWidth(stroke);
                rimPaint.setColor(ColorUtils.setAlphaComponent(darkSurface ? Color.WHITE : Color.BLACK,
                        darkSurface ? 46 : 36));
                rimRect.set(half, half, w - half, h - half);
                canvas.drawRoundRect(rimRect, rimRadius, rimRadius, rimPaint);
            }
        }

        private void updateAccent() {
            check.setColorFilter(CustomUiDrawHelper.contrastText(accent), PorterDuff.Mode.SRC_IN);
            fill.setColor(accent);
            invalidate();
        }

        @Override
        public void setPressed(boolean pressed) {
            if (isPressed() == pressed) return;
            super.setPressed(pressed);
            setElevation(AndroidUtilities.dpf2(pressed ? 0.5f : (isSelected() ? 3.5f : 1.5f)));
            invalidate();
            CustomUiDrawHelper.applyPressBounce(this, pressed);
        }

        @Override
        public void setSelected(boolean selected) {
            if (isSelected() == selected) return;
            super.setSelected(selected);
            if (!isPressed()) {
                setElevation(AndroidUtilities.dpf2(selected ? 3.5f : 1.5f));
            }
            check.animate().setUpdateListener(null).cancel();
            if (selected) {
                check.setVisibility(VISIBLE);
                if (isAttachedToWindow() && SharedConfig.animationsEnabled()) {
                    check.setScaleX(0.55f);
                    check.setScaleY(0.55f);
                    check.setAlpha(0f);
                    check.animate().scaleX(1f).scaleY(1f).alpha(1f)
                            .setDuration(200)
                            .setInterpolator(CubicBezierInterpolator.EASE_OUT_QUINT)
                            .setUpdateListener(checkAnimListener)
                            .start();
                } else {
                    check.setScaleX(1f);
                    check.setScaleY(1f);
                    check.setAlpha(1f);
                }
            } else {
                check.setVisibility(INVISIBLE);
            }
            invalidate();
        }

        @Override
        protected void onDetachedFromWindow() {
            check.animate().setUpdateListener(null).cancel();
            check.setScaleX(1f);
            check.setScaleY(1f);
            check.setAlpha(1f);
            super.onDetachedFromWindow();
        }
    }
}
