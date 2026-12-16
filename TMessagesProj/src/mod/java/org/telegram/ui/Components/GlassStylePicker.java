package org.telegram.ui.Components;

import static org.telegram.messenger.AndroidUtilities.dp;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.PorterDuff;
import android.graphics.drawable.GradientDrawable;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.R;
import org.telegram.messenger.SharedConfig;
import org.telegram.messenger.Utilities;
import org.telegram.messenger.forkgram.MainScreenBackground;
import org.telegram.ui.ActionBar.Theme;

import java.util.concurrent.atomic.AtomicInteger;

/** The caller decides whether a texture is applied immediately or kept in a draft. */
public final class GlassStylePicker extends HorizontalScrollView {
    // Indexed by MainScreenBackground.STYLE_*.
    private static final int[] LABELS = {
            R.string.MainBgStyleNormal, R.string.MainBgStyleNarrowStripes,
            R.string.MainBgStyleWideStripes, R.string.MainBgStyleLight,
            R.string.MainBgStyleGrid, R.string.MainBgStyleLiquid
    };

    private final ImageView[] thumbnails = new ImageView[LABELS.length];
    private final AtomicInteger generation = new AtomicInteger();
    private final LinearLayout row;
    private int selected;

    public static String styleName(int style) {
        return LocaleController.getString(LABELS[style]);
    }

    public GlassStylePicker(Context context, int initial, int accent, int surface, Utilities.Callback<Integer> onSelect) {
        super(context);
        setHorizontalScrollBarEnabled(false);
        setLayoutDirection(LocaleController.isRTL ? LAYOUT_DIRECTION_RTL : LAYOUT_DIRECTION_LTR);
        row = new LinearLayout(context);
        addView(row);
        selected = Math.max(0, Math.min(initial, LABELS.length - 1));
        int ring = CustomUiDrawHelper.ensureContrast(accent, surface, 3);
        int active = CustomUiDrawHelper.readableText(accent, surface);
        int idle = CustomUiDrawHelper.readableText(Theme.getColor(Theme.key_windowBackgroundWhiteGrayText), surface);
        for (int i = 0; i < LABELS.length; i++) {
            final int index = i;
            FrameLayout frame = new FrameLayout(context);
            GradientDrawable border = new GradientDrawable();
            border.setCornerRadius(dp(15));
            frame.setBackground(border);
            frame.setPadding(dp(4), dp(4), dp(4), dp(4));
            ImageView image = thumbnails[i] = new ImageView(context);
            image.setBackground(Theme.createRoundRectDrawable(dp(11), Theme.getColor(Theme.key_windowBackgroundGray)));
            image.setClipToOutline(true);
            image.setScaleType(ImageView.ScaleType.CENTER_CROP);
            frame.addView(image, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.MATCH_PARENT));
            ImageView check = new ImageView(context);
            check.setImageResource(R.drawable.msg_check_s);
            check.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
            check.setColorFilter(CustomUiDrawHelper.contrastText(ring), PorterDuff.Mode.SRC_IN);
            check.setBackground(Theme.createRoundRectDrawable(dp(10), ring));
            frame.addView(check, LayoutHelper.createFrame(20, 20, Gravity.TOP | Gravity.END, 3, 3, 3, 0));

            TextView label = new TextView(context);
            label.setText(styleName(i));
            label.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 12.5f);
            label.setTypeface(AndroidUtilities.bold());
            label.setGravity(Gravity.CENTER_HORIZONTAL);
            label.setMaxLines(2);
            label.setEllipsize(TextUtils.TruncateAt.END);
            label.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
            LinearLayout tile = new LinearLayout(context) {
                @Override
                public void setSelected(boolean value) {
                    super.setSelected(value);
                    check.setVisibility(value ? VISIBLE : INVISIBLE);
                    label.setTextColor(value ? active : idle);
                    border.setStroke(dp(2), value ? ring : Color.TRANSPARENT);
                }
            };
            tile.setOrientation(LinearLayout.VERTICAL);
            tile.setGravity(Gravity.CENTER_HORIZONTAL);
            tile.setContentDescription(label.getText());
            tile.setFocusable(true);
            tile.addView(frame, LayoutHelper.createLinear(76, 76));
            tile.addView(label, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 3, 0, 0));
            tile.setSelected(i == selected);
            tile.setOnClickListener(v -> {
                if (selected == index) return;
                setSelectedStyle(index, SharedConfig.animationsEnabled());
                CustomUiDrawHelper.performHaptic(v, false);
                onSelect.run(index);
            });
            row.addView(tile, LayoutHelper.createLinear(82, LayoutHelper.WRAP_CONTENT));
        }
    }

    @Override
    protected void onLayout(boolean changed, int l, int t, int r, int b) {
        super.onLayout(changed, l, t, r, b);
        if (changed) centerSelection(false);
    }

    /** Reflect a programmatic update without firing the user's selection callback. */
    public void setSelectedStyle(int style, boolean animated) {
        if (style == selected || style < 0 || style >= row.getChildCount()) return;
        row.getChildAt(selected).setSelected(false);
        selected = style;
        row.getChildAt(selected).setSelected(true);
        centerSelection(animated);
    }

    private void centerSelection(boolean animated) {
        View tile = row.getChildAt(selected);
        int x = tile.getLeft() - (getWidth() - tile.getWidth()) / 2;
        if (animated) smoothScrollTo(x, 0);
        else scrollTo(x, 0);
    }

    public void renderSamples(Bitmap wallpaper) {
        int token = generation.incrementAndGet();
        Utilities.globalQueue.postRunnable(() -> {
            boolean neutral = wallpaper == null || wallpaper.isRecycled();
            Bitmap sample = neutral ? MainScreenBackground.createNeutralStyleSampleBitmap(136, 136) : wallpaper;
            Bitmap[] results = new Bitmap[LABELS.length];
            try {
                for (int i = 0; i < results.length; i++) {
                    if (generation.get() != token) return;
                    results[i] = MainScreenBackground.renderStyledBitmap(sample, 128, 128, 0, i, false);
                }
            } finally {
                if (neutral) sample.recycle();
            }
            AndroidUtilities.runOnUIThread(() -> {
                if (generation.get() != token) return;
                for (int i = 0; i < results.length; i++) thumbnails[i].setImageBitmap(results[i]);
            });
        });
    }
}
