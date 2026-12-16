package org.telegram.ui;

import static org.telegram.messenger.AndroidUtilities.dp;
import static org.telegram.ui.Components.LayoutHelper.MATCH_PARENT;
import static org.telegram.ui.Components.LayoutHelper.WRAP_CONTENT;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.PorterDuff;
import android.graphics.drawable.GradientDrawable;
import android.text.TextUtils;
import android.util.SparseArray;
import android.util.TypedValue;
import android.view.Gravity;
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

/** The editor and Studio use the same four previews and selection feedback. */
final class WallpaperGallery extends LinearLayout {
    private static final String CREDIT = "© swisstopo";
    // Both screens can reuse a displayed image immediately, even when globalQueue is busy.
    private static final ConcurrentHashMap<Integer, WeakReference<Bitmap>> thumbnails = new ConcurrentHashMap<>();
    private final SparseArray<Tile> tiles = new SparseArray<>();
    private final Utilities.Callback<Integer> onSelect;
    private final int accent;

    WallpaperGallery(Context context, int selected, int accent, Utilities.Callback<Integer> onSelect) {
        super(context);
        this.accent = CustomUiDrawHelper.ensureContrast(accent, 0xff111625, 3.0);
        this.onSelect = onSelect;
        setOrientation(VERTICAL);
        setLayoutDirection(LocaleController.isRTL ? LAYOUT_DIRECTION_RTL : LAYOUT_DIRECTION_LTR);
        LinearLayout row = new LinearLayout(context);
        for (WallpaperPreset preset : WallpaperPreset.LIVE) {
            LayoutParams params = new LayoutParams(0, dp(138), 1f);
            if (row.getChildCount() != 0) params.setMarginStart(dp(6));
            row.addView(new Tile(context, preset, true), params);
        }
        addView(row, new LayoutParams(MATCH_PARENT, WRAP_CONTENT));
        addView(new Tile(context, WallpaperPreset.MOUNTAINS, false),
                LayoutHelper.createLinear(MATCH_PARENT, 100, 0, 7, 0, 0));
        select(selected);
    }

    void select(int source) {
        for (int i = 0; i < tiles.size(); i++) {
            tiles.valueAt(i).setSelected(tiles.keyAt(i) == source);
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
        private final GradientDrawable outline = new GradientDrawable();

        Tile(Context context, WallpaperPreset preset, boolean live) {
            super(context);
            tiles.put(preset.source, this);
            setFocusable(true);
            String name = preset.name();
            setContentDescription(name + ", " + (live ? LocaleController.getString(R.string.MainBgLiveSection) : CREDIT));
            setBackground(Theme.createRoundRectDrawable(dp(15), 0xff111625));
            setClipToOutline(true);

            addView(new Thumbnail(context, preset.source, live), LayoutHelper.createFrame(MATCH_PARENT, MATCH_PARENT));

            TextView title = new TextView(context);
            title.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
            title.setText(name);
            title.setTextColor(Color.WHITE);
            title.setTypeface(AndroidUtilities.bold());
            title.setGravity(Gravity.BOTTOM | (live ? Gravity.CENTER_HORIZONTAL : Gravity.START));
            title.setMaxLines(2);
            title.setEllipsize(TextUtils.TruncateAt.END);
            title.setTextSize(TypedValue.COMPLEX_UNIT_DIP, live ? 12 : 14);
            title.setPadding(dp(live ? 3 : 14), 0, dp(live ? 3 : 14), dp(10));
            title.setBackground(new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                    new int[]{0x00040a13, 0xc0040a13, 0xf0040a13}));
            addView(title, LayoutHelper.createFrame(MATCH_PARENT, 56, Gravity.BOTTOM));

            if (live) {
                ImageView play = new ImageView(context);
                play.setImageResource(R.drawable.ic_play);
                play.setColorFilter(Color.WHITE, PorterDuff.Mode.SRC_IN);
                play.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
                play.setScaleType(ImageView.ScaleType.FIT_CENTER);
                addView(play, LayoutHelper.createFrame(14, 14, Gravity.START | Gravity.TOP, 10, 10, 10, 0));
            } else {
                TextView credit = new TextView(context);
                credit.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
                credit.setText(CREDIT);
                credit.setTextColor(0xe6ffffff);
                credit.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 11);
                title.setPaddingRelative(dp(14), 0, dp(22) + (int) Math.ceil(credit.getPaint().measureText(CREDIT)), dp(10));
                addView(credit, LayoutHelper.createFrame(WRAP_CONTENT, WRAP_CONTENT,
                        Gravity.BOTTOM | Gravity.END, 14, 0, 14, 11));
            }
            check = new ImageView(context);
            check.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
            check.setImageResource(R.drawable.msg_check_s);
            check.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
            check.setColorFilter(CustomUiDrawHelper.contrastText(accent), PorterDuff.Mode.SRC_IN);
            check.setBackground(Theme.createRoundRectDrawable(dp(11), accent));
            check.setVisibility(INVISIBLE);
            addView(check, LayoutHelper.createFrame(21, 21, Gravity.END | Gravity.TOP, 7, 7, 7, 0));
            outline.setCornerRadius(dp(15));
            setForeground(outline);
            updateOutline();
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

        private void updateOutline() {
            boolean highlighted = isFocused() || isPressed();
            outline.setStroke(dp(highlighted || isSelected() ? 2 : 1),
                    highlighted ? Color.WHITE : isSelected() ? accent : 0x24ffffff);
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
