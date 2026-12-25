package org.telegram.ui.Components;

import static org.telegram.messenger.AndroidUtilities.dp;
import static org.telegram.messenger.AndroidUtilities.dpf2;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.drawable.GradientDrawable;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.RadioButton;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.core.graphics.ColorUtils;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.SharedConfig;
import org.telegram.messenger.Utilities;
import org.telegram.ui.ActionBar.Theme;

/** Keyboard-accessible choices shared by the mod sections, studio and profile gallery. */
public class OptionSelector extends HorizontalScrollView {
    private static final float TRACK_RADIUS_DP = 17f;
    private static final float PILL_RADIUS_DP = 13f;

    private final LinearLayout row;
    private final TextView[] choices;
    private final GradientDrawable trackBg = new GradientDrawable();
    private final Paint pillShadowPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint pillFillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint pillSheenPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint pillRimPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint dividerPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF pillRect = new RectF();
    private final RectF rimRect = new RectF();
    private final Matrix shaderMatrix = new Matrix();
    private final LinearGradient sheenShader = new LinearGradient(
            0f, 0f, 0f, 0.56f,
            new int[]{0x42FFFFFF, 0x16FFFFFF, 0x00FFFFFF},
            new float[]{0f, 0.44f, 1f},
            Shader.TileMode.CLAMP);

    private LinearGradient rimShader;
    private int rimShaderAccent;
    private boolean rimShaderDark;
    private boolean rimShaderPrism;
    private boolean hasRimShader;

    private int widestLabel;
    private int selectedIndex = -1;
    private int pillFillColor;
    private int pillTextColor;
    private int idleTextColor;
    private int accentColor;
    private int dividerBaseAlpha;
    private boolean darkSurface;
    private boolean styled;

    private float indicatorLeft;
    private float indicatorRight;
    private float indicatorStartLeft;
    private float indicatorStartRight;
    private float indicatorTargetLeft;
    private float indicatorTargetRight;
    private boolean indicatorReady;
    private boolean indicatorCanceled;
    private ValueAnimator indicatorAnim;

    public OptionSelector(Context context, Utilities.Callback<Integer> onSelect, int... titles) {
        super(context);
        setClipChildren(false);
        setClipToPadding(false);
        setHorizontalScrollBarEnabled(true);
        setScrollbarFadingEnabled(true);
        setScrollBarSize(dp(2));
        setHorizontalFadingEdgeEnabled(true);
        setFadingEdgeLength(dp(8));
        setFillViewport(true);
        setFocusable(false);
        setPadding(dp(4), dp(4), dp(4), dp(4));
        trackBg.setCornerRadius(dpf2(TRACK_RADIUS_DP));
        pillRimPaint.setStyle(Paint.Style.STROKE);
        dividerPaint.setStyle(Paint.Style.FILL);
        // Telegram opts out of system RTL. Keep the platform row LTR and mirror insertion once.
        setLayoutDirection(LAYOUT_DIRECTION_LTR);
        row = new LinearLayout(context) {
            @Override
            protected void onMeasure(int widthSpec, int heightSpec) {
                // Equal segments when they fit; otherwise keep full labels, scrolling only if needed.
                boolean even = MeasureSpec.getMode(widthSpec) == MeasureSpec.EXACTLY
                        && MeasureSpec.getSize(widthSpec) >= getChildCount() * widestLabel;
                for (int i = 0; i < getChildCount(); i++) {
                    LayoutParams params = (LayoutParams) getChildAt(i).getLayoutParams();
                    params.width = even ? 0 : LayoutHelper.WRAP_CONTENT;
                }
                super.onMeasure(widthSpec, heightSpec);
            }

            @Override
            protected void onLayout(boolean changed, int left, int top, int right, int bottom) {
                super.onLayout(changed, left, top, right, bottom);
                if (indicatorAnim == null || !indicatorAnim.isRunning()) {
                    snapIndicatorToSelection();
                } else if (selectedIndex >= 0 && selectedIndex < choices.length) {
                    View target = choices[selectedIndex];
                    indicatorTargetLeft = target.getLeft();
                    indicatorTargetRight = target.getRight();
                }
            }

            @Override
            protected void dispatchDraw(@NonNull Canvas canvas) {
                drawSegmentDividers(canvas);
                drawActivePill(canvas);
                super.dispatchDraw(canvas);
            }
        };
        row.setLayoutDirection(LAYOUT_DIRECTION_LTR);
        row.setBaselineAligned(false);
        choices = new TextView[titles.length];
        for (int i = 0; i < titles.length; i++) addChoice(titles[i], i, onSelect);
        addView(row);
    }

    /** Subclasses can enable a prism specular edge on specific active options. */
    protected boolean usePrismActiveRim(int selection) {
        return false;
    }

    private void addChoice(int title, int mode, Utilities.Callback<Integer> onSelect) {
        TextView choice = new TextView(getContext()) {
            private final Paint ring = new Paint(Paint.ANTI_ALIAS_FLAG);

            {
                ring.setStyle(Paint.Style.STROKE);
                ring.setStrokeWidth(dpf2(1.8f));
            }

            @Override
            public void setPressed(boolean pressed) {
                super.setPressed(pressed);
                CustomUiDrawHelper.applyPressBounce(this, pressed);
            }

            @Override
            protected void onDraw(Canvas canvas) {
                super.onDraw(canvas);
                if (!isFocused() || isInTouchMode()) return;
                float inset = dpf2(2.5f);
                ring.setColor(getCurrentTextColor());
                canvas.drawRoundRect(inset, inset, getWidth() - inset, getHeight() - inset,
                        dpf2(10.5f), dpf2(10.5f), ring);
            }

            @Override
            public void onInitializeAccessibilityNodeInfo(AccessibilityNodeInfo info) {
                super.onInitializeAccessibilityNodeInfo(info);
                info.setClassName(RadioButton.class.getName());
                info.setCheckable(true);
                info.setChecked(isSelected());
            }
        };
        choice.setGravity(Gravity.CENTER);
        choice.setMaxLines(1);
        choice.setMinWidth(dp(48));
        choice.setText(LocaleController.getString(title));
        choice.setTypeface(AndroidUtilities.bold());
        choice.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        choice.setPadding(dp(8), dp(6), dp(8), dp(6));
        choice.setMinHeight(dp(48));
        choice.setFocusable(true);
        choice.setId(View.generateViewId());
        // Settings search resolves the logical mode even when its visual order is reversed.
        choice.setTag(mode);
        choices[mode] = choice;
        if (mode > 0) {
            View previous = choices[mode - 1];
            previous.setNextFocusForwardId(choice.getId());
            choice.setAccessibilityTraversalAfter(previous.getId());
        }
        choice.setOnClickListener(v -> {
            if (v.isSelected()) return;
            CustomUiDrawHelper.performHaptic(v, false);
            onSelect.run(mode);
        });
        int labelWidth = (int) Math.ceil(choice.getPaint().measureText(choice.getText().toString()));
        widestLabel = Math.max(widestLabel, labelWidth + choice.getPaddingLeft() + choice.getPaddingRight());
        row.addView(choice, LocaleController.isRTL ? 0 : row.getChildCount(),
                new LinearLayout.LayoutParams(LayoutHelper.WRAP_CONTENT, LayoutHelper.MATCH_PARENT, 1f));
    }

    private void drawSegmentDividers(Canvas canvas) {
        int count = row.getChildCount();
        int h = row.getHeight();
        if (count < 2 || h <= dp(20) || dividerBaseAlpha <= 0) return;
        float width = Math.max(1f, dpf2(0.75f));
        float top = h * 0.27f;
        float bottom = h * 0.73f;
        float fadeMargin = dp(8);
        for (int i = 0; i < count - 1; i++) {
            View a = row.getChildAt(i);
            View b = row.getChildAt(i + 1);
            float x = (a.getRight() + b.getLeft()) * 0.5f;
            float factor = 1f;
            if (indicatorReady) {
                float dist = x < indicatorLeft ? indicatorLeft - x
                        : (x > indicatorRight ? x - indicatorRight : 0f);
                factor = Math.max(0f, Math.min(1f, dist / fadeMargin));
            }
            if (factor <= 0.02f) continue;
            dividerPaint.setAlpha(Math.round(dividerBaseAlpha * factor));
            canvas.drawRect(x - width * 0.5f, top, x + width * 0.5f, bottom, dividerPaint);
        }
    }

    private void drawActivePill(Canvas canvas) {
        if (!styled || !indicatorReady || indicatorRight - indicatorLeft <= dpf2(4f) || row.getHeight() <= dpf2(4f)) {
            return;
        }
        float radius = dpf2(PILL_RADIUS_DP);
        pillRect.set(indicatorLeft, 0f, indicatorRight, row.getHeight());
        float shadowDy = dpf2(1.1f);
        canvas.drawRoundRect(pillRect.left, pillRect.top + shadowDy, pillRect.right, pillRect.bottom + shadowDy,
                radius, radius, pillShadowPaint);
        canvas.drawRoundRect(pillRect, radius, radius, pillFillPaint);

        shaderMatrix.setScale(pillRect.width(), pillRect.height());
        shaderMatrix.postTranslate(pillRect.left, pillRect.top);
        sheenShader.setLocalMatrix(shaderMatrix);
        pillSheenPaint.setShader(sheenShader);
        pillSheenPaint.setAlpha(darkSurface ? 160 : 185);
        canvas.drawRoundRect(pillRect, radius, radius, pillSheenPaint);

        if (rimShader == null) return;
        float stroke = Math.max(1f, dpf2(0.85f));
        float half = stroke * 0.5f;
        rimRect.set(pillRect.left + half, pillRect.top + half, pillRect.right - half, pillRect.bottom - half);
        rimShader.setLocalMatrix(shaderMatrix);
        pillRimPaint.setStrokeWidth(stroke);
        pillRimPaint.setShader(rimShader);
        pillRimPaint.setColor(Color.WHITE);
        pillRimPaint.setAlpha(255);
        float innerR = Math.max(0f, radius - half);
        canvas.drawRoundRect(rimRect, innerR, innerR, pillRimPaint);
    }

    private void ensureRimShader(int selection) {
        boolean prism = usePrismActiveRim(selection);
        if (hasRimShader && rimShaderAccent == accentColor && rimShaderDark == darkSurface && rimShaderPrism == prism) {
            return;
        }
        hasRimShader = true;
        rimShaderAccent = accentColor;
        rimShaderDark = darkSurface;
        rimShaderPrism = prism;
        if (prism) {
            int spec = ColorUtils.setAlphaComponent(Color.WHITE, darkSurface ? 148 : 172);
            int mid = ColorUtils.setAlphaComponent(accentColor, darkSurface ? 110 : 132);
            int tail = ColorUtils.setAlphaComponent(CustomUiDrawHelper.shiftHue(accentColor, 44f), darkSurface ? 180 : 196);
            rimShader = new LinearGradient(0f, 0f, 1f, 1f,
                    new int[]{spec, mid, tail}, new float[]{0f, 0.5f, 1f}, Shader.TileMode.CLAMP);
        } else {
            int top = ColorUtils.setAlphaComponent(Color.WHITE, darkSurface ? 94 : 122);
            int mid = ColorUtils.setAlphaComponent(Color.WHITE, darkSurface ? 32 : 42);
            int bot = ColorUtils.setAlphaComponent(Color.WHITE, darkSurface ? 18 : 16);
            rimShader = new LinearGradient(0f, 0f, 0f, 1f,
                    new int[]{top, mid, bot}, new float[]{0f, 0.45f, 1f}, Shader.TileMode.CLAMP);
        }
    }

    private void snapIndicatorToSelection() {
        if (selectedIndex < 0 || selectedIndex >= choices.length) {
            indicatorReady = false;
            return;
        }
        View target = choices[selectedIndex];
        if (target.getWidth() <= 0) {
            indicatorReady = false;
            return;
        }
        indicatorLeft = indicatorTargetLeft = indicatorStartLeft = target.getLeft();
        indicatorRight = indicatorTargetRight = indicatorStartRight = target.getRight();
        indicatorReady = true;
        updateChoiceTextColors();
        row.invalidate();
    }

    private void animateIndicatorToSelection(boolean animate) {
        if (selectedIndex < 0 || selectedIndex >= choices.length) {
            cancelIndicatorAnim();
            indicatorReady = false;
            updateChoiceTextColors();
            row.invalidate();
            return;
        }
        View target = choices[selectedIndex];
        if (target.getWidth() <= 0) {
            cancelIndicatorAnim();
            indicatorReady = false;
            updateChoiceTextColors();
            row.invalidate();
            return;
        }
        if (!animate || !indicatorReady || !SharedConfig.animationsEnabled()) {
            cancelIndicatorAnim();
            snapIndicatorToSelection();
            return;
        }
        indicatorStartLeft = indicatorLeft;
        indicatorStartRight = indicatorRight;
        indicatorTargetLeft = target.getLeft();
        indicatorTargetRight = target.getRight();
        if (Math.abs(indicatorTargetLeft - indicatorStartLeft) < 0.5f
                && Math.abs(indicatorTargetRight - indicatorStartRight) < 0.5f) {
            snapIndicatorToSelection();
            return;
        }
        if (indicatorAnim == null) {
            indicatorAnim = ValueAnimator.ofFloat(0f, 1f);
            indicatorAnim.setDuration(220);
            indicatorAnim.setInterpolator(CubicBezierInterpolator.EASE_OUT_QUINT);
            indicatorAnim.addUpdateListener(a -> {
                float t = (float) a.getAnimatedValue();
                indicatorLeft = indicatorStartLeft + (indicatorTargetLeft - indicatorStartLeft) * t;
                indicatorRight = indicatorStartRight + (indicatorTargetRight - indicatorStartRight) * t;
                updateChoiceTextColors();
                row.invalidate();
            });
            indicatorAnim.addListener(new AnimatorListenerAdapter() {
                @Override
                public void onAnimationEnd(Animator animation) {
                    if (indicatorCanceled) return;
                    indicatorLeft = indicatorTargetLeft;
                    indicatorRight = indicatorTargetRight;
                    updateChoiceTextColors();
                    row.invalidate();
                }
            });
        } else {
            indicatorCanceled = true;
            indicatorAnim.cancel();
        }
        indicatorCanceled = false;
        indicatorAnim.start();
    }

    private void cancelIndicatorAnim() {
        if (indicatorAnim != null) {
            indicatorCanceled = true;
            indicatorAnim.cancel();
            indicatorCanceled = false;
        }
    }

    private void updateChoiceTextColors() {
        for (int i = 0; i < choices.length; i++) {
            TextView c = choices[i];
            if (!indicatorReady || c.getWidth() <= 0) {
                c.setTextColor(i == selectedIndex ? pillTextColor : idleTextColor);
                continue;
            }
            float overlap = Math.min(indicatorRight, c.getRight()) - Math.max(indicatorLeft, c.getLeft());
            float frac = Math.max(0f, Math.min(1f, overlap / c.getWidth()));
            c.setTextColor(ColorUtils.blendARGB(idleTextColor, pillTextColor, frac));
        }
    }

    @Override
    protected void onLayout(boolean changed, int left, int top, int right, int bottom) {
        super.onLayout(changed, left, top, right, bottom);
        if (changed) revealCurrent();
    }

    @Override
    protected void onVisibilityChanged(View changedView, int visibility) {
        super.onVisibilityChanged(changedView, visibility);
        if (visibility == VISIBLE && row != null) revealCurrent();
    }

    @Override
    protected void onDetachedFromWindow() {
        cancelIndicatorAnim();
        snapIndicatorToSelection();
        super.onDetachedFromWindow();
    }

    private void revealCurrent() {
        View focused = row.findFocus();
        if (focused != null) reveal(focused);
        else if (selectedIndex >= 0 && selectedIndex < choices.length) reveal(choices[selectedIndex]);
    }

    private void reveal(View target) {
        int visible = getWidth() - getPaddingLeft() - getPaddingRight();
        if (visible <= 0 || target.getWidth() == 0) return;
        if (target.getLeft() < getScrollX()) scrollTo(target.getLeft(), 0);
        else if (target.getRight() > getScrollX() + visible) scrollTo(target.getRight() - visible, 0);
    }

    public void refresh(int selection, int accent, int surface) {
        int solidSurface = surface | 0xFF000000;
        boolean dark = ColorUtils.calculateLuminance(solidSurface) <= 0.18;
        int trackFill = ColorUtils.blendARGB(solidSurface, dark ? Color.WHITE : Color.BLACK, dark ? 0.065f : 0.048f);
        int fill = CustomUiDrawHelper.actionColor(accent, trackFill);
        int ink = CustomUiDrawHelper.contrastText(fill);
        int idle = CustomUiDrawHelper.readableText(Theme.getColor(Theme.key_windowBackgroundWhiteGrayText), trackFill);

        boolean changedSelection = selection != selectedIndex;
        boolean wasUnset = selectedIndex < 0;

        darkSurface = dark;
        accentColor = ColorUtils.setAlphaComponent(accent, 255);
        pillFillColor = fill;
        pillTextColor = ink;
        idleTextColor = idle;
        styled = true;

        trackBg.setCornerRadius(dpf2(TRACK_RADIUS_DP));
        trackBg.setColor(trackFill);
        trackBg.setStroke(Math.max(1, dp(0.75f)),
                ColorUtils.setAlphaComponent(dark ? Color.WHITE : Color.BLACK, dark ? 34 : 24));
        setBackground(trackBg);

        pillFillPaint.setColor(pillFillColor);
        pillShadowPaint.setColor(dark ? 0x38000000 : 0x20000000);
        dividerPaint.setColor(dark ? Color.WHITE : Color.BLACK);
        dividerBaseAlpha = dark ? 28 : 22;
        ensureRimShader(selection);

        int rippleColor = ColorUtils.setAlphaComponent(dark ? Color.WHITE : Color.BLACK, dark ? 36 : 26);
        int pillRadius = dp(PILL_RADIUS_DP);
        for (int i = 0; i < choices.length; i++) {
            boolean selected = i == selection;
            TextView choice = choices[i];
            choice.setSelected(selected);
            choice.setBackground(Theme.getRoundRectSelectorDrawable(pillRadius,
                    selected ? ColorUtils.setAlphaComponent(ink, 44) : rippleColor));
        }

        selectedIndex = selection;
        if (changedSelection && selection >= 0 && selection < choices.length) {
            reveal(choices[selection]);
        }
        animateIndicatorToSelection(changedSelection && !wasUnset);
        if (!changedSelection) {
            updateChoiceTextColors();
            row.invalidate();
        }
    }
}
