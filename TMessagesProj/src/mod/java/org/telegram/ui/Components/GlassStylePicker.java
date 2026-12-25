package org.telegram.ui.Components;

import static org.telegram.messenger.AndroidUtilities.dp;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.PorterDuff;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.InsetDrawable;
import android.graphics.drawable.StateListDrawable;
import android.text.Layout;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.RadioButton;
import android.widget.TextView;

import org.telegram.lumamotion.LumaMotion;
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
    private static final int[] FOCUSED_STATE = {android.R.attr.state_focused};
    // Indexed by MainScreenBackground.STYLE_*.
    private static final int[] LABELS = {
            R.string.MainBgStyleNormal, R.string.MainBgStyleNarrowStripes,
            R.string.MainBgStyleWideStripes, R.string.MainBgStyleLight,
            R.string.MainBgStyleGrid, R.string.MainBgStyleLiquid
    };

    private final ImageView[] thumbnails = new ImageView[LABELS.length];
    private final AtomicInteger generation = new AtomicInteger();
    private final LinearLayout row;
    private final LinearLayout[] tiles = new LinearLayout[LABELS.length];
    private final int[] widths = new int[LABELS.length];
    private final ImageView[] marks = new ImageView[LABELS.length];
    private final GradientDrawable[] sampleFills = new GradientDrawable[LABELS.length];
    private final GradientDrawable[] markFills = new GradientDrawable[LABELS.length];
    private final GradientDrawable[] focusRings = new GradientDrawable[LABELS.length];
    private ValueAnimator sampleFadeAnim;
    private int ring, active, idle, focus, placeholder;
    private boolean colored;
    private int selected;

    public static String styleName(int style) {
        int safe = style >= 0 && style < LABELS.length ? style : 0;
        return LocaleController.getString(LABELS[safe]);
    }

    public GlassStylePicker(Context context, int initial, int accent, int surface, Utilities.Callback<Integer> onSelect) {
        super(context);
        setHorizontalScrollBarEnabled(false);
        setFocusable(false);
        setFillViewport(true);
        // Keep logical style IDs separate from the visual order, including on Telegram's RTL opt-out.
        setLayoutDirection(LAYOUT_DIRECTION_LTR);
        row = new LinearLayout(context);
        row.setGravity(Gravity.CENTER_HORIZONTAL);
        row.setClipChildren(false);
        addView(row);
        selected = Math.max(0, Math.min(initial, LABELS.length - 1));
        for (int i = 0; i < LABELS.length; i++) {
            final int index = i;
            FrameLayout frame = new FrameLayout(context);
            GradientDrawable border = new GradientDrawable();
            border.setCornerRadius(dp(15));
            frame.setBackground(border);
            frame.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
            frame.setPadding(dp(4), dp(4), dp(4), dp(4));
            ImageView image = thumbnails[i] = new ImageView(context);
            image.setBackground(sampleFills[i] = roundFill(11));
            image.setClipToOutline(true);
            image.setScaleType(ImageView.ScaleType.CENTER_CROP);
            frame.addView(image, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.MATCH_PARENT));
            ImageView check = marks[i] = new ImageView(context);
            check.setBackground(markFills[i] = roundFill(10));
            check.setImageResource(R.drawable.msg_check_s);
            check.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
            frame.addView(check, LayoutHelper.createFrame(20, 20, Gravity.TOP | LayoutHelper.getAbsoluteGravityEnd(), 3, 3, 3, 0));

            TextView label = new TextView(context);
            label.setText(styleName(i));
            label.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
            label.setTypeface(AndroidUtilities.bold());
            label.setGravity(Gravity.CENTER_HORIZONTAL);
            int width = (int) Math.ceil(Layout.getDesiredWidth(label.getText(), label.getPaint()));
            widths[i] = Math.max(dp(76) + 2 * dp(4), width + 2 * dp(6));
            label.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
            LinearLayout tile = tiles[i] = new LinearLayout(context) {
                @Override
                public CharSequence getAccessibilityClassName() {
                    return RadioButton.class.getName();
                }

                @Override
                public void onInitializeAccessibilityNodeInfo(AccessibilityNodeInfo info) {
                    super.onInitializeAccessibilityNodeInfo(info);
                    info.setCheckable(true);
                    info.setChecked(isSelected());
                }

                @Override
                public void setPressed(boolean pressed) {
                    super.setPressed(pressed);
                    if (isEnabled() || !pressed) {
                        CustomUiDrawHelper.applyPressBounce(this, pressed);
                    }
                }

                @Override
                public void setSelected(boolean value) {
                    super.setSelected(value);
                    check.setVisibility(value ? VISIBLE : INVISIBLE);
                    label.setTextColor(value ? active : idle);
                    border.setStroke(value ? dp(2) : Math.max(1, dp(.75f)),
                            value ? ring : (idle & 0x00FFFFFF) | 0x26000000);
                }
            };
            tile.setOrientation(LinearLayout.VERTICAL);
            tile.setGravity(Gravity.CENTER_HORIZONTAL);
            tile.setContentDescription(label.getText());
            tile.setFocusable(true);
            tile.setId(View.generateViewId());
            if (i > 0) {
                tiles[i - 1].setNextFocusForwardId(tile.getId());
                tile.setAccessibilityTraversalAfter(tiles[i - 1].getId());
            }
            tile.setPadding(dp(4), dp(4), dp(4), dp(4));
            GradientDrawable outline = focusRings[i] = new GradientDrawable();
            outline.setCornerRadius(dp(17));
            StateListDrawable states = new StateListDrawable();
            states.addState(FOCUSED_STATE, new InsetDrawable(outline, dp(1)));
            tile.setForeground(states);
            tile.setOnFocusChangeListener((v, focused) -> {
                if (focused) center(v, false);
            });
            tile.setOnKeyListener((v, key, event) -> moveFocus(index, key, event));
            tile.addView(frame, LayoutHelper.createLinear(76, 76));
            tile.addView(label, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 3, 0, 0));
            tile.setSelected(i == selected);
            tile.setOnClickListener(v -> {
                if (selected == index) return;
                setSelectedStyle(index, SharedConfig.animationsEnabled());
                CustomUiDrawHelper.performHaptic(v, false);
                if (onSelect != null) onSelect.run(index);
            });
            row.addView(tile, LocaleController.isRTL ? 0 : row.getChildCount(),
                    LayoutHelper.createLinear(LayoutHelper.WRAP_CONTENT, LayoutHelper.WRAP_CONTENT));
        }
        updateColors(accent, surface, Theme.getColor(Theme.key_windowBackgroundWhiteBlackText),
                Theme.getColor(Theme.key_windowBackgroundWhiteGrayText), Theme.getColor(Theme.key_windowBackgroundGray));
    }

    private static GradientDrawable roundFill(int radius) {
        GradientDrawable fill = new GradientDrawable();
        fill.setCornerRadius(dp(radius));
        return fill;
    }

    /** In-place theme switch: retain the selected texture, focus, scroll and pending thumbnail render. */
    public void updateColors(int accent, int surface, int primary, int secondary, int sampleBackground) {
        int stroke = CustomUiDrawHelper.ensureContrast(accent, surface, 3);
        int selectedText = CustomUiDrawHelper.readableText(accent, surface);
        int plainText = CustomUiDrawHelper.readableText(secondary, surface);
        int outline = CustomUiDrawHelper.readableText(primary, surface);
        if (colored && stroke == ring && selectedText == active && plainText == idle
                && outline == focus && sampleBackground == placeholder) return;
        ring = stroke;
        active = selectedText;
        idle = plainText;
        focus = outline;
        placeholder = sampleBackground;
        colored = true;
        int markInk = CustomUiDrawHelper.contrastText(ring);
        int markBorder = Math.max(1, dp(1f));
        for (int i = 0; i < tiles.length; i++) {
            marks[i].setColorFilter(markInk, PorterDuff.Mode.SRC_IN);
            markFills[i].setColor(ring);
            markFills[i].setStroke(markBorder, surface);
            sampleFills[i].setColor(placeholder);
            focusRings[i].setStroke(dp(2), focus);
            tiles[i].setSelected(i == selected);
        }
    }

    private boolean moveFocus(int index, int key, KeyEvent event) {
        if (event.getAction() != KeyEvent.ACTION_DOWN || event.isCanceled() || !event.hasNoModifiers()) return false;
        int direction = LocaleController.isRTL ? -1 : 1;
        int target;
        if (key == KeyEvent.KEYCODE_DPAD_LEFT) target = index - direction;
        else if (key == KeyEvent.KEYCODE_DPAD_RIGHT) target = index + direction;
        else if (key == KeyEvent.KEYCODE_MOVE_HOME) target = 0;
        else if (key == KeyEvent.KEYCODE_MOVE_END) target = tiles.length - 1;
        else return false;
        return target >= 0 && target < tiles.length && tiles[target].requestFocus();
    }

    @Override
    protected void onMeasure(int widthSpec, int heightSpec) {
        // Long localized labels should not force all six thumbnails to occupy the same extra space.
        int limit = MeasureSpec.getMode(widthSpec) == MeasureSpec.UNSPECIFIED
                ? Integer.MAX_VALUE : MeasureSpec.getSize(widthSpec);
        for (int i = 0; i < tiles.length; i++) {
            tiles[i].getLayoutParams().width = Math.min(widths[i], limit);
        }
        super.onMeasure(widthSpec, heightSpec);
    }

    @Override
    protected void onLayout(boolean changed, int l, int t, int r, int b) {
        super.onLayout(changed, l, t, r, b);
        if (changed) revealCurrent();
    }

    @Override
    protected void onVisibilityChanged(View changedView, int visibility) {
        super.onVisibilityChanged(changedView, visibility);
        if (visibility == VISIBLE && row != null && row.getChildCount() == LABELS.length) revealCurrent();
    }

    private void revealCurrent() {
        View focus = row.findFocus();
        center(focus == null ? tiles[selected] : focus, false);
    }

    /** Reflect a programmatic update without firing the user's selection callback. */
    public void setSelectedStyle(int style, boolean animated) {
        if (style == selected || style < 0 || style >= tiles.length) return;
        tiles[selected].setSelected(false);
        selected = style;
        tiles[selected].setSelected(true);
        center(tiles[selected], animated);
    }

    private void center(View tile, boolean animated) {
        if (tile.getWidth() == 0 || getWidth() == 0) return;
        int x = tile.getLeft() - (getWidth() - tile.getWidth()) / 2;
        if (animated) smoothScrollTo(x, 0);
        else scrollTo(x, 0);
    }

    private void cancelSampleFade(boolean resetAlpha) {
        if (sampleFadeAnim != null) {
            sampleFadeAnim.cancel();
            sampleFadeAnim = null;
        }
        if (resetAlpha) {
            for (int i = 0; i < thumbnails.length; i++) {
                thumbnails[i].setImageAlpha(255);
            }
        }
    }

    @Override
    protected void onDetachedFromWindow() {
        generation.incrementAndGet();
        cancelSampleFade(true);
        super.onDetachedFromWindow();
    }

    public void renderSamples(Bitmap wallpaper) {
        int token = generation.incrementAndGet();
        Utilities.globalQueue.postRunnable(() -> {
            boolean neutral = wallpaper == null || wallpaper.isRecycled();
            Bitmap sample = neutral ? MainScreenBackground.createNeutralStyleSampleBitmap(136, 136) : wallpaper;
            Bitmap[] results = new Bitmap[LABELS.length];
            boolean completed = false;
            try {
                for (int i = 0; i < results.length; i++) {
                    if (generation.get() != token) return;
                    results[i] = MainScreenBackground.renderStyleSample(sample, i);
                }
                completed = true;
            } finally {
                if (neutral) sample.recycle();
                if (!completed) recycleBitmaps(results);
            }
            AndroidUtilities.runOnUIThread(() -> {
                if (generation.get() != token) {
                    recycleBitmaps(results);
                    return;
                }
                cancelSampleFade(false);
                boolean hadSamples = thumbnails[0].getDrawable() != null;
                boolean animate = SharedConfig.animationsEnabled() && LumaMotion.canAnimateInteraction();
                int startAlpha = hadSamples ? 115 : 0;
                for (int i = 0; i < results.length; i++) {
                    thumbnails[i].setImageBitmap(results[i]);
                    thumbnails[i].setImageAlpha(animate ? startAlpha : 255);
                }
                if (animate) {
                    ValueAnimator anim = ValueAnimator.ofInt(startAlpha, 255);
                    anim.setDuration(180);
                    anim.setInterpolator(CubicBezierInterpolator.EASE_OUT_QUINT);
                    anim.addUpdateListener(a -> {
                        int alpha = (int) a.getAnimatedValue();
                        for (int i = 0; i < thumbnails.length; i++) {
                            thumbnails[i].setImageAlpha(alpha);
                        }
                    });
                    anim.addListener(new AnimatorListenerAdapter() {
                        @Override
                        public void onAnimationEnd(Animator animation) {
                            if (sampleFadeAnim == anim) {
                                sampleFadeAnim = null;
                            }
                        }
                    });
                    sampleFadeAnim = anim;
                    anim.start();
                }
            });
        });
    }

    private static void recycleBitmaps(Bitmap[] bitmaps) {
        for (Bitmap bitmap : bitmaps) {
            if (bitmap != null && !bitmap.isRecycled()) bitmap.recycle();
        }
    }
}
