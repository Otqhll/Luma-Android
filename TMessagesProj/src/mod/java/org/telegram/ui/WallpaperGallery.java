package org.telegram.ui;

import static org.telegram.messenger.AndroidUtilities.dp;
import static org.telegram.ui.Components.LayoutHelper.MATCH_PARENT;
import static org.telegram.ui.Components.LayoutHelper.WRAP_CONTENT;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.PorterDuff;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.LayerDrawable;
import android.text.TextUtils;
import android.util.SparseArray;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.RadioButton;
import android.widget.TextView;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.R;
import org.telegram.messenger.Utilities;
import org.telegram.messenger.forkgram.MainScreenBackground;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Components.CustomUiDrawHelper;
import org.telegram.ui.Components.LayoutHelper;

import java.lang.ref.WeakReference;
import java.util.concurrent.ConcurrentHashMap;

/** The editor and Studio share the same previews and selection feedback. */
final class WallpaperGallery extends LinearLayout {
    private static final String CREDIT = "© swisstopo";
    // Both screens can reuse a displayed image immediately, even when globalQueue is busy.
    private static final ConcurrentHashMap<Integer, WeakReference<Bitmap>> thumbnails = new ConcurrentHashMap<>();
    private final SparseArray<Tile> tiles = new SparseArray<>();
    private final Utilities.Callback<Integer> onSelect;
    private int accent;

    WallpaperGallery(Context context, int selected, int accent, Utilities.Callback<Integer> onSelect) {
        this(context, selected, accent, onSelect, false);
    }

    /** The winter shortcut has the same draft callback and selected semantics as the main gallery. */
    WallpaperGallery(Context context, int selected, int accent, Utilities.Callback<Integer> onSelect, boolean winterOnly) {
        super(context);
        this.accent = CustomUiDrawHelper.ensureContrast(accent, 0xff111625, 3.0);
        this.onSelect = onSelect;
        setOrientation(VERTICAL);
        setLayoutDirection(LocaleController.isRTL ? LAYOUT_DIRECTION_RTL : LAYOUT_DIRECTION_LTR);
        if (!winterOnly) {
            PreviewGrid row = new PreviewGrid(context);
            for (WallpaperPreset preset : WallpaperPreset.LIVE) {
                row.addView(new Tile(context, preset, true));
            }
            addView(row, new LayoutParams(MATCH_PARENT, WRAP_CONTENT));
            addView(new Tile(context, WallpaperPreset.MOUNTAINS, false),
                    LayoutHelper.createLinear(MATCH_PARENT, WRAP_CONTENT, 0, 7, 0, 0));
        }
        TextView winterTitle = new TextView(context);
        winterTitle.setText(LocaleController.getString(R.string.LumaWallpaperWinterSection));
        winterTitle.setTextColor(Theme.getColor(Theme.key_dialogTextBlack));
        winterTitle.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        winterTitle.setTypeface(AndroidUtilities.bold());
        winterTitle.setGravity(LocaleController.isRTL ? Gravity.RIGHT : Gravity.LEFT);
        if (android.os.Build.VERSION.SDK_INT >= 28) winterTitle.setAccessibilityHeading(true);
        addView(winterTitle, LayoutHelper.createLinear(MATCH_PARENT, WRAP_CONTENT, 0, winterOnly ? 0 : 14, 0, 6));
        PreviewGrid winterLive = new PreviewGrid(context);
        for (WallpaperPreset preset : WallpaperPreset.LIVE_WINTER) {
            winterLive.addView(new Tile(context, preset, true));
        }
        addView(winterLive, LayoutHelper.createLinear(MATCH_PARENT, WRAP_CONTENT, 0, 0, 0, 7));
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

    /** Chrome only: never replace an ImageView, schedule a thumbnail, or select a source. */
    void updateAccent(int requested) {
        final int resolved = CustomUiDrawHelper.ensureContrast(requested, 0xff111625, 3.0);
        if (accent == resolved) return;
        accent = resolved;
        for (int i = 0; i < tiles.size(); i++) tiles.valueAt(i).updateAccent();
    }

    /** Keep the native three-across arrangement when there is room. At a large font or
     * narrow width wrap the existing views instead of clipping labels or adding a nested scroller. */
    private static final class PreviewGrid extends ViewGroup {
        private int columns, tileHeight;

        PreviewGrid(Context context) { super(context); }

        @Override protected void onMeasure(int widthSpec, int heightSpec) {
            final int gap = dp(6);
            final float textPx = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, 12, getResources().getDisplayMetrics());
            final int minimum = Math.max(dp(94), Math.round(textPx * 6.8f));
            final int count = getChildCount();
            final int width = MeasureSpec.getMode(widthSpec) == MeasureSpec.UNSPECIFIED
                ? count * minimum + Math.max(0, count - 1) * gap : MeasureSpec.getSize(widthSpec);
            columns = Math.max(1, Math.min(count, (width + gap) / (minimum + gap)));
            tileHeight = Math.max(dp(138), dp(66) + Math.round(2.7f * textPx));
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
            final int gap = dp(6);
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
                sample.prepareToDraw();
                thumbnails.put(source, new WeakReference<>(sample));
            }
            Bitmap result = sample;
            AndroidUtilities.runOnUIThread(() -> {
                if (isAttachedToWindow() && getDrawable() == null) setImageBitmap(result);
            });
        }
    }

    private final class Tile extends FrameLayout {
        private final ImageView check;
        private final GradientDrawable fill = new GradientDrawable();
        private final GradientDrawable halo = new GradientDrawable(), outline = new GradientDrawable();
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
            setBackground(Theme.createRoundRectDrawable(dp(15), 0xff111625));
            setClipToOutline(true);

            addView(new Thumbnail(context, preset.source, live), LayoutHelper.createFrame(MATCH_PARENT, MATCH_PARENT));

            captionScrim = new View(context);
            captionScrim.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
            captionScrim.setBackground(new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                    new int[]{0x00060c18, 0x82060c18, 0xd8060c18}));
            addView(captionScrim, LayoutHelper.createFrame(MATCH_PARENT, 56, Gravity.BOTTOM));

            title = new TextView(context);
            title.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
            title.setText(name);
            title.setTextColor(Color.WHITE);
            title.setTypeface(AndroidUtilities.bold());
            title.setGravity(Gravity.BOTTOM | (live ? Gravity.CENTER_HORIZONTAL : (LocaleController.isRTL ? Gravity.RIGHT : Gravity.LEFT)));
            title.setMaxLines(2);
            title.setEllipsize(TextUtils.TruncateAt.END);
            title.setTextSize(TypedValue.COMPLEX_UNIT_SP, live ? 12 : 14);
            title.setPadding(dp(live ? 3 : 14), 0, dp(live ? 3 : 14), dp(10));
            addView(title, LayoutHelper.createFrame(MATCH_PARENT, 56, Gravity.BOTTOM));

            if (live) {
                ImageView play = new ImageView(context);
                play.setImageResource(R.drawable.ic_play);
                play.setColorFilter(Color.WHITE, PorterDuff.Mode.SRC_IN);
                play.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
                play.setScaleType(ImageView.ScaleType.FIT_CENTER);
                addView(play, LayoutHelper.createFrame(14, 14, (LocaleController.isRTL ? Gravity.RIGHT : Gravity.LEFT) | Gravity.TOP, 10, 10, 10, 0));
            } else if (mountain) {
                credit = new TextView(context);
                credit.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
                credit.setText(CREDIT);
                credit.setTextColor(0xe6ffffff);
                credit.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
                credit.setTextDirection(View.TEXT_DIRECTION_LTR);
                addView(credit, LayoutHelper.createFrame(WRAP_CONTENT, WRAP_CONTENT,
                        Gravity.BOTTOM | (LocaleController.isRTL ? Gravity.LEFT : Gravity.RIGHT), 14, 0, 14, 11));
            }
            check = new ImageView(context);
            check.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
            check.setImageResource(R.drawable.msg_check_s);
            check.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
            fill.setCornerRadius(dp(11));
            check.setBackground(fill);
            check.setVisibility(INVISIBLE);
            addView(check, LayoutHelper.createFrame(21, 21, (LocaleController.isRTL ? Gravity.LEFT : Gravity.RIGHT) | Gravity.TOP, 7, 7, 7, 0));
            halo.setColor(Color.TRANSPARENT);
            outline.setColor(Color.TRANSPARENT);
            halo.setCornerRadius(dp(15));
            outline.setCornerRadius(dp(15));
            setForeground(new LayerDrawable(new Drawable[]{halo, outline}));
            updateAccent();
            setOnFocusChangeListener((v, focused) -> updateOutline());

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
            final int titleHeight = Math.max(dp(56), title.getLineHeight() * 2 + title.getPaddingBottom() + dp(3));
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
            captionScrim.getLayoutParams().height = titleHeight + creditRow;
            if (credit != null && MeasureSpec.getMode(heightSpec) != MeasureSpec.EXACTLY) {
                int height = resolveSize(Math.max(dp(100), dp(30) + titleHeight + creditRow), heightSpec);
                heightSpec = MeasureSpec.makeMeasureSpec(height, MeasureSpec.EXACTLY);
            }
            super.onMeasure(widthSpec, heightSpec);
        }

        private void updateAccent() {
            check.setColorFilter(CustomUiDrawHelper.contrastText(accent), PorterDuff.Mode.SRC_IN);
            fill.setColor(accent);
            updateOutline();
        }

        private void updateOutline() {
            boolean highlighted = isFocused() || isPressed();
            // The neighboring image may be bright, dark or the exact same hue as the user's
            // accent. A second edge leaves the selection/focus visible on either extreme.
            halo.setStroke(isSelected() || highlighted ? dp(3) : 0,
                    highlighted ? Color.BLACK : CustomUiDrawHelper.contrastText(accent));
            outline.setStroke(dp(highlighted || isSelected() ? 1.8f : 0.7f),
                    highlighted ? Color.WHITE : isSelected() ? accent : 0x26ffffff);
        }

        @Override
        public void setPressed(boolean pressed) {
            if (isPressed() == pressed) return;
            super.setPressed(pressed);
            updateOutline();
            CustomUiDrawHelper.applyPressBounce(this, pressed);
        }

        @Override
        public void setSelected(boolean selected) {
            if (isSelected() == selected) return;
            super.setSelected(selected);
            check.setVisibility(selected ? VISIBLE : INVISIBLE);
            updateOutline();
        }
    }
}
