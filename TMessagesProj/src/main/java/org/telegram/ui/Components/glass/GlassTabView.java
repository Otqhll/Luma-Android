package org.telegram.ui.Components.glass;

import static org.telegram.messenger.AndroidUtilities.dp;
import static org.telegram.messenger.AndroidUtilities.dpf2;
import static org.telegram.messenger.AndroidUtilities.lerp;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffColorFilter;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;
import android.text.TextPaint;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.FrameLayout;
import android.widget.TextView;

import androidx.annotation.DrawableRes;
import androidx.annotation.NonNull;
import androidx.annotation.RawRes;
import androidx.annotation.StringRes;
import androidx.core.graphics.ColorUtils;
import androidx.core.math.MathUtils;

import org.telegram.lumamotion.LumaMotion;
import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.ContactsController;
import org.telegram.messenger.DocumentObject;
import org.telegram.messenger.ImageLocation;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.MediaDataController;
import org.telegram.messenger.MessagesController;
import org.telegram.messenger.R;
import org.telegram.messenger.UserConfig;
import org.telegram.messenger.forkgram.CustomUiConfig;
import org.telegram.tgnet.TLRPC;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Components.AnimatedTextView;
import org.telegram.ui.Components.AvatarDrawable;
import org.telegram.ui.Components.BackupImageView;
import org.telegram.ui.Components.CubicBezierInterpolator;
import org.telegram.ui.Components.CustomUiDrawHelper;
import org.telegram.ui.Components.LayoutHelper;
import org.telegram.ui.Components.LiveWallpaperRenderer;
import org.telegram.ui.Components.LumaWinterLights;
import org.telegram.ui.Components.Premium.PremiumGradient;
import org.telegram.ui.Components.RLottieDrawable;
import org.telegram.ui.Components.RLottieImageView;
import org.telegram.ui.Components.ScaleStateListAnimator;
import org.telegram.ui.MainTabsLayout;

import me.vkryl.android.AnimatorUtils;
import me.vkryl.android.animator.BoolAnimator;
import me.vkryl.android.animator.FactorAnimator;

public class GlassTabView extends FrameLayout implements MainTabsLayout.Tab, FactorAnimator.Target, Theme.Colorable {
    private final TextView textView;
    private final RLottieImageView imageView;
    private BackupImageView backupImageView;
    private Theme.ResourcesProvider resourcesProvider;
    private final Paint paintCounterBackground = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint customIndicatorStrokePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private boolean primaryNavigationTab;
    private int navigationColumn = -1;
    private @StringRes int navigationTitleRes;
    public void markPrimaryNavigationTab() {
        primaryNavigationTab = true;
        attachWinterDock();
        dockPalette = new DockPalette();
        updateColorsLottie();
        // One destination, one focus target: icon, avatar and label are purely decorative.
        for (int i = 0; i < getChildCount(); i++) {
            getChildAt(i).setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        }
    }

    public void setNavigationColumn(int column, boolean configurationChanged) {
        navigationColumn = column;
        if (!configurationChanged || navigationTitleRes == 0) return;
        textView.setText(LocaleController.getString(navigationTitleRes));
        if (mainUnreadCount >= 0) {
            int count = mainUnreadCount;
            mainUnreadCount = -1; // re-localize the full spoken quantity, even when it is unchanged
            setMainUnreadCount(count, false);
        }
    }

    private DockSelectionPainter dockSelection;
    private DockPalette dockPalette;
    private int mainUnreadCount = -1;
    private boolean compactUnread;
    private String unreadDescription;
    private final AnimatedTextView.AnimatedTextDrawable counter;
    private boolean isMainDockTab;
    private final DockTabGeometry geometry = new DockTabGeometry();
    private boolean iconsOnly;

    private static final int ANIMATOR_ID_IS_SELECTED = 0;
    private static final int ANIMATOR_ID_COUNTER_VISIBLE = 1;
    private static final int ANIMATOR_ID_COUNTER_ERROR = 2;

    private final BoolAnimator isSelectedAnimator = new BoolAnimator(ANIMATOR_ID_IS_SELECTED, this, AnimatorUtils.DECELERATE_INTERPOLATOR, 320);
    private final BoolAnimator isHasCounterAnimator = new BoolAnimator(ANIMATOR_ID_COUNTER_VISIBLE, this, CubicBezierInterpolator.EASE_OUT_QUINT, 380);
    private final BoolAnimator isHasCounterErrorAnimator = new BoolAnimator(ANIMATOR_ID_COUNTER_ERROR, this, CubicBezierInterpolator.EASE_OUT_QUINT, 380);
    private int colorSelected;
    private int colorSelectedText;
    private int selectedSurface;
    private int colorDefault;
    private boolean usePremiumCounter;

    private TabAnimation tabAnimation;
    private TLRPC.TL_attachMenuBot tabAnimationBot;

    private final TextPaint defaultTextPaint;

    public GlassTabView(@NonNull Context context) {
        super(context);
        imageView = new RLottieImageView(context);
        addView(imageView, LayoutHelper.createFrame(44, 44, Gravity.CENTER_HORIZONTAL | Gravity.TOP, 0, -6, 0, 0));

        imageView.setColorFilter(new PorterDuffColorFilter(Color.BLACK, PorterDuff.Mode.SRC_IN));

        textView = new TextView(context);
        textView.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 12f);
        textView.setSingleLine();
        textView.setLines(1);
        textView.setEllipsize(TextUtils.TruncateAt.END);
        textView.setTypeface(AndroidUtilities.bold());
        textView.setGravity(Gravity.CENTER);

        defaultTextPaint = new TextPaint(textView.getPaint());
        addView(textView, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, Gravity.CENTER_HORIZONTAL | Gravity.TOP, 0, 28.33f, 0, 0));

        counter = new AnimatedTextView.AnimatedTextDrawable();
        counter.setTypeface(AndroidUtilities.bold());
        counter.setCallback(this);
        counter.setGravity(Gravity.CENTER);
        counter.setTextColor(Color.WHITE);
        counter.setTextSize(dp(10));
        customIndicatorStrokePaint.setStyle(Paint.Style.STROKE);
        customIndicatorStrokePaint.setStrokeWidth(dpf2(1.35f));
    }

    @Override
    public void setPressed(boolean pressed) {
        super.setPressed(pressed);
        if (isMainDockTab) {
            CustomUiDrawHelper.applyPressBounce(this, pressed);
        }
    }

    public void updateCustomDockStyle() {
        if (!isMainDockTab) {
            return;
        }
        if (mainUnreadCount >= 0) setMainUnreadCount(mainUnreadCount, false);
        updateColorsLottie();
        applyCustomIconAndLabelLayout();
        invalidate();
    }

    private void applyCustomIconAndLabelLayout() {
        if (!isMainDockTab) {
            return;
        }
        final boolean custom = CustomUiConfig.isCustomMode();
        // Measure the full label before placing it in the remaining space below the icon.
        LayoutParams params = (LayoutParams) textView.getLayoutParams();
        int top = custom ? 0 : dp(28.33f);
        if (params.topMargin != top) {
            params.topMargin = top;
            textView.setLayoutParams(params);
        }
        final float selectedFactor = hasGestureSelectedOverride ? gestureSelectedOverride : isSelectedAnimator.getFloatValue();
        final float clampedFactor = MathUtils.clamp(selectedFactor, 0f, 1f);
        final float baseScale = custom ? (CustomUiConfig.getDockIconScalePct() / 100f) : 1f;
        final boolean popActive = (custom && CustomUiConfig.isDockTabScaleBounce()) || LumaMotion.isActive();
        final float bounceBoost = popActive ? (1f + 0.11f * Math.max(0f, selectedFactor)) : 1f;
        final int labelMode = custom ? CustomUiConfig.getDockLabelMode() : CustomUiConfig.DOCK_LABELS_ALWAYS;
        final boolean hideLabels = labelMode == CustomUiConfig.DOCK_LABELS_ICONS_ONLY;
        if (iconsOnly != hideLabels) {
            iconsOnly = hideLabels;
            textView.setVisibility(iconsOnly ? INVISIBLE : VISIBLE);
            requestLayout(); // The parent distributes icon-only tabs evenly.
        }
        float labelAlpha = iconsOnly ? 0f : labelMode == CustomUiConfig.DOCK_LABELS_ACTIVE_ONLY ? clampedFactor : 1f;
        textView.setAlpha(labelAlpha);

        View icon = backupImageView == null ? imageView : backupImageView;
        final float lift = LumaMotion.isActive() ? -dpf2(1.8f) * Math.max(0f, selectedFactor) : 0f;
        if (custom && icon.getHeight() > 0) {
            int indicator = CustomUiConfig.getDockIndicatorStyle();
            float reserve = indicator == CustomUiConfig.TAB_IND_GLOW_DOT ? dpf2(6f)
                    : indicator == CustomUiConfig.TAB_IND_UNDERLINE ? dpf2(4.5f) : 0f;
            geometry.measure(getWidth(), getHeight(), icon.getHeight() * baseScale * bounceBoost,
                    textView.getHeight(), labelAlpha, reserve, dpf2(1f));
            float scale = geometry.iconSize / icon.getHeight() * attachScale;
            icon.setScaleX(scale);
            icon.setScaleY(scale);
            icon.setTranslationY(geometry.iconCenterY - icon.getTop() - icon.getHeight() * 0.5f + lift);
            textView.setTranslationY(geometry.labelTop - textView.getTop());
        } else {
            icon.setScaleX(attachScale * bounceBoost);
            icon.setScaleY(attachScale * bounceBoost);
            icon.setTranslationY(lift);
            textView.setTranslationY(0);
        }
    }

    @Override
    protected void onLayout(boolean changed, int l, int t, int r, int b) {
        super.onLayout(changed, l, t, r, b);
        applyCustomIconAndLabelLayout();
    }

    @Override
    public void onInitializeAccessibilityNodeInfo(AccessibilityNodeInfo info) {
        super.onInitializeAccessibilityNodeInfo(info);
        if (!isMainDockTab) return;
        if (primaryNavigationTab) {
            info.setClassName(android.widget.Button.class.getName());
            if (navigationColumn >= 0) {
                info.setCollectionItemInfo(AccessibilityNodeInfo.CollectionItemInfo.obtain(
                        0, 1, navigationColumn, 1, false, isTabSelected()));
            }
        }
        info.setSelected(isTabSelected());
        if (TextUtils.isEmpty(info.getContentDescription())) {
            boolean separateState = primaryNavigationTab && mainUnreadCount >= 0
                    && android.os.Build.VERSION.SDK_INT >= 30;
            CharSequence count = separateState ? null : unreadDescription == null ? counter.getText() : unreadDescription;
            info.setContentDescription(TextUtils.isEmpty(count) ? textView.getText()
                    : TextUtils.concat(textView.getText(), ", ", count));
        }
    }

    private boolean hasVisualWidth;
    private float visualWidth;
    public void setVisualWidth(float width) {
        hasVisualWidth = true;
        if (visualWidth != width) {
            visualWidth = width;
            checkVisualWidth();
            invalidate();
        }
    }

    @Override
    protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        super.onSizeChanged(w, h, oldw, oldh);
        checkVisualWidth();
    }

    private void checkVisualWidth() {
        if (hasVisualWidth) {
            final float offset = (visualWidth - getMeasuredWidth()) / 2f;
            imageView.setTranslationX(offset);
            if (isMainDockTab && backupImageView != null) backupImageView.setTranslationX(offset);
            textView.setTranslationX(offset);
        }
    }

    private static final RectF tmpRectF = new RectF();

    private boolean hasGestureSelectedOverride;
    private float gestureSelectedOverride;
    private boolean skipDrawSelector;

    public void setGestureSelectedOverride(float gestureSelectedOverride, boolean allow) {
        this.gestureSelectedOverride = gestureSelectedOverride;
        this.hasGestureSelectedOverride = allow;
        if (isMainDockTab && CustomUiConfig.isCustomMode()) applyCustomIconAndLabelLayout();
        invalidate();
    }

    public void setSkipDrawSelector(boolean skipDrawSelector) {
        if (this.skipDrawSelector != skipDrawSelector) {
            this.skipDrawSelector = skipDrawSelector;
            invalidate();
        }
    }

    private Runnable removeWinterDockObserver;

    private void attachWinterDock() {
        if (primaryNavigationTab && isAttachedToWindow() && removeWinterDockObserver == null) {
            removeWinterDockObserver = LumaWinterLights.observe(this::invalidate);
        }
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        attachWinterDock();
    }

    @Override
    protected void onDetachedFromWindow() {
        if (removeWinterDockObserver != null) {
            removeWinterDockObserver.run();
            removeWinterDockObserver = null;
        }
        super.onDetachedFromWindow();
    }

    private static float winterContentBottom(View child) {
        if (child == null || child.getVisibility() != VISIBLE || child.getAlpha() == 0) return 0f;
        return child.getY() + child.getPivotY()
                + (child.getHeight() - child.getPivotY()) * child.getScaleY();
    }

    @Override
    protected void dispatchDraw(@NonNull Canvas canvas) {
        final float viewWidth = hasVisualWidth ? visualWidth : getWidth();
        final float selectedFactor = hasGestureSelectedOverride ? gestureSelectedOverride : isSelectedAnimator.getFloatValue();
        final boolean drawSelection = selectedFactor > 0 && !skipDrawSelector;
        if (drawSelection && primaryNavigationTab && CustomUiConfig.isCustomMode()) {
            if (dockSelection == null) dockSelection = new DockSelectionPainter();
            float clampedSelection = MathUtils.clamp(selectedFactor, 0f, 1f);
            float alpha = AnimatorUtils.DECELERATE_INTERPOLATOR.getInterpolation(clampedSelection);
            boolean dark = resourcesProvider != null ? resourcesProvider.isDark() : Theme.isCurrentThemeDark();
            int style = CustomUiConfig.getDockIndicatorStyle();
            dockSelection.draw(canvas, style, viewWidth, getHeight(),
                    selectedFactor, alpha, attachScale, dockIndicatorColor, dark);
            if (isTabSelected() && LumaWinterLights.isEnabled()) {
                float occupiedBottom = Math.max(winterContentBottom(textView),
                        Math.max(winterContentBottom(imageView), winterContentBottom(backupImageView)));
                dockSelection.drawWinterDetail(canvas, style, Math.min(viewWidth, getWidth()),
                        getHeight(), occupiedBottom);
            }
        } else if (drawSelection) {
            final float alpha = AnimatorUtils.DECELERATE_INTERPOLATOR.getInterpolation(selectedFactor);
            final boolean custom = isMainDockTab && CustomUiConfig.isCustomMode();
            final int indStyle = custom ? CustomUiConfig.getDockIndicatorStyle() : CustomUiConfig.TAB_IND_SOFT_PILL;
            final int effSelectedColor = custom ? CustomUiConfig.getEffectiveAccent(colorSelected) : colorSelected;
            final boolean isDark = resourcesProvider != null ? resourcesProvider.isDark() : Theme.isCurrentThemeDark();

            if (indStyle == CustomUiConfig.TAB_IND_NONE) {
                // Intentionally clean without indicator backdrop
            } else if (indStyle == CustomUiConfig.TAB_IND_UNDERLINE) {
                float barW = Math.min(viewWidth * 0.48f, dp(28)) * lerp(0.45f, 1f, selectedFactor);
                float barH = dpf2(2.5f);
                float cx = viewWidth * 0.5f;
                float cy = getHeight() - dpf2(2.25f);
                paintCounterBackground.setShader(null);
                paintCounterBackground.setColor(Theme.multAlpha(effSelectedColor, 0.92f * alpha));
                tmpRectF.set(cx - barW * 0.5f, cy - barH * 0.5f, cx + barW * 0.5f, cy + barH * 0.5f);
                canvas.drawRoundRect(tmpRectF, barH * 0.5f, barH * 0.5f, paintCounterBackground);
            } else if (indStyle == CustomUiConfig.TAB_IND_GLOW_DOT) {
                float cx = viewWidth * 0.5f;
                float cy = getHeight() - dpf2(3f);
                float dotR = dpf2(2.2f) * lerp(0.5f, 1f, selectedFactor);
                paintCounterBackground.setShader(new RadialGradient(
                        cx, cy, dotR * 3.8f,
                        new int[]{Theme.multAlpha(effSelectedColor, 0.52f * alpha), Theme.multAlpha(effSelectedColor, 0.14f * alpha), 0x00000000},
                        new float[]{0f, 0.55f, 1f}, Shader.TileMode.CLAMP
                ));
                canvas.drawCircle(cx, cy, dotR * 3.8f, paintCounterBackground);
                paintCounterBackground.setShader(null);
                paintCounterBackground.setColor(Theme.multAlpha(effSelectedColor, 0.98f * alpha));
                canvas.drawCircle(cx, cy, dotR, paintCounterBackground);
            } else if (indStyle == CustomUiConfig.TAB_IND_OUTLINED_RING) {
                tmpRectF.set(dpf2(2), dpf2(2), viewWidth - dpf2(2), getHeight() - dpf2(2));
                final float r = Math.min(Math.min(tmpRectF.width(), tmpRectF.height()) / 2f,
                        CustomUiConfig.scaleRadiusPx(Math.min(24f, CustomUiConfig.getDockCornerRadiusDp())));
                final float s = lerp(0.72f, 1f, selectedFactor) * MathUtils.clamp(attachScale, 0, 1);
                canvas.save();
                canvas.scale(s, s, tmpRectF.centerX(), tmpRectF.centerY());
                paintCounterBackground.setShader(null);
                paintCounterBackground.setColor(Theme.multAlpha(effSelectedColor, (isDark ? 0.14f : 0.10f) * alpha));
                canvas.drawRoundRect(tmpRectF, r, r, paintCounterBackground);
                customIndicatorStrokePaint.setColor(Theme.multAlpha(effSelectedColor, 0.72f * alpha));
                canvas.drawRoundRect(tmpRectF, r, r, customIndicatorStrokePaint);
                canvas.restore();
            } else if (indStyle == CustomUiConfig.TAB_IND_ACCENT_GLOW) {
                tmpRectF.set(dpf2(1), dpf2(1), viewWidth - dpf2(1), getHeight() - dpf2(1));
                final float r = Math.min(Math.min(tmpRectF.width(), tmpRectF.height()) / 2f,
                        CustomUiConfig.scaleRadiusPx(Math.min(26f, CustomUiConfig.getDockCornerRadiusDp())));
                final float s = lerp(0.68f, 1f, selectedFactor) * MathUtils.clamp(attachScale, 0, 1);
                canvas.save();
                canvas.scale(s, s, tmpRectF.centerX(), tmpRectF.centerY());
                // Soft ambient radial glow halo behind active tab icon
                paintCounterBackground.setShader(new RadialGradient(
                        tmpRectF.centerX(), tmpRectF.centerY(), Math.max(tmpRectF.width(), tmpRectF.height()) * 0.65f,
                        new int[]{Theme.multAlpha(effSelectedColor, (isDark ? 0.36f : 0.24f) * alpha), Theme.multAlpha(effSelectedColor, (isDark ? 0.10f : 0.06f) * alpha), 0x00000000},
                        new float[]{0f, 0.62f, 1f}, Shader.TileMode.CLAMP
                ));
                canvas.drawRoundRect(tmpRectF, r, r, paintCounterBackground);
                paintCounterBackground.setShader(null);
                if (CustomUiConfig.isEffectiveGlassSheen()) {
                    customIndicatorStrokePaint.setStrokeWidth(dpf2(0.95f));
                    customIndicatorStrokePaint.setShader(new LinearGradient(
                            tmpRectF.left, tmpRectF.top, tmpRectF.right, tmpRectF.bottom,
                            Theme.multAlpha(Color.WHITE, (isDark ? 0.34f : 0.52f) * alpha),
                            Theme.multAlpha(effSelectedColor, (isDark ? 0.56f : 0.38f) * alpha),
                            Shader.TileMode.CLAMP
                    ));
                    canvas.drawRoundRect(tmpRectF, r, r, customIndicatorStrokePaint);
                    customIndicatorStrokePaint.setShader(null);
                    customIndicatorStrokePaint.setStrokeWidth(dpf2(1.35f));
                }
                canvas.restore();
            } else {
                paintCounterBackground.setShader(null);
                paintCounterBackground.setColor(Theme.multAlpha(effSelectedColor, 0.09f * alpha));
                tmpRectF.set(0, 0, viewWidth, getHeight());
                final float r = Math.min(tmpRectF.width(), tmpRectF.height()) / 2f;
                final float s = lerp(0.6f, 1, selectedFactor) * MathUtils.clamp(attachScale, 0, 1);
                canvas.save();
                canvas.scale(s, s, tmpRectF.centerX(), tmpRectF.centerY());
                canvas.drawRoundRect(tmpRectF, r, r, paintCounterBackground);
                canvas.restore();
            }
        }

        final float hasCounter = (usePremiumCounter ? 1f : isHasCounterAnimator.getFloatValue()) * attachScale;
        final boolean saveLayer = hasCounter > 0;
        if (saveLayer) {
            canvas.saveLayer(0, 0, viewWidth, getHeight(), null);
        }

        super.dispatchDraw(canvas);

        if (hasCounter > 0) {
            canvas.save();

            final float gap = dpf2(1.33f);
            final boolean customDock = isMainDockTab && CustomUiConfig.isCustomMode();
            final float normalHeight = dpf2(16);
            final float naturalWidth = Math.max(normalHeight, counter.getCurrentWidth() + dp(8));
            final boolean dotOnly = primaryNavigationTab && customDock && !usePremiumCounter
                    && naturalWidth + gap * 2f > viewWidth;
            // A tiny split-screen viewport may not even fit "99+". Preserve the notification cue
            // and its full accessible description rather than letting it spill into the next tab.
            final float height = dotOnly ? Math.min(dpf2(6f), Math.max(0f, viewWidth - gap * 2f)) : normalHeight;
            final float width = dotOnly ? height : naturalWidth;
            final float offset = customDock ? Math.max(0, Math.min(dpf2(11), (viewWidth - width) / 2f - gap)) : dpf2(11);
            final float cx = viewWidth / 2f + (customDock && LocaleController.isRTL ? -offset : offset);
            final float cy = dpf2(10);
            final float rInner = height / 2f;
            final float rOuter = rInner + gap;
            tmpRectF.set(
                    cx - width / 2f - gap,
                    cy - height / 2f - gap,
                    cx + width / 2f + gap,
                    cy + height / 2f + gap
            );

            canvas.scale(hasCounter, hasCounter, cx, cy);
            canvas.drawRoundRect(tmpRectF, rOuter, rOuter, Theme.PAINT_CLEAR);
            tmpRectF.inset(gap, gap);

            if (usePremiumCounter) {
                if (premiumStarDrawable == null) {
                    premiumStarDrawable = getContext().getResources().getDrawable(R.drawable.star).mutate();
                }

                PremiumGradient.getInstance().updateMainGradientMatrix(0, 0, dp(96), dp(16), 0, 0);
                canvas.drawRoundRect(tmpRectF, rInner, rInner, PremiumGradient.getInstance().getMainGradientPaint());
                int x = (int)(cx - dpf2(7f));
                int y = (int)(cy - dpf2(7f));
                premiumStarDrawable.setBounds(x, y, x + dp(14), y + dp(14));
                premiumStarDrawable.draw(canvas);
            } else {
                final boolean unifiedDock = primaryNavigationTab && customDock;
                int normalBadge = unifiedDock ? dockPalette.fill : customDock
                        ? CustomUiConfig.getEffectiveAccent(Theme.getColor(Theme.key_telegram_color, resourcesProvider))
                        : Theme.getColor(Theme.key_telegram_color);
                float error = isHasCounterErrorAnimator.getFloatValue();
                int warning = unifiedDock ? Theme.getColor(Theme.key_fill_RedNormal, resourcesProvider)
                        : Theme.getColor(Theme.key_fill_RedNormal);
                paintCounterBackground.setShader(null);
                paintCounterBackground.setColor(ColorUtils.blendARGB(normalBadge, warning, error));
                canvas.drawRoundRect(tmpRectF, rInner, rInner, paintCounterBackground);
                if (isMainDockTab) {
                    counter.setTextColor(unifiedDock && error == 0f ? dockPalette.badgeInk
                            : customDock ? CustomUiDrawHelper.contrastText(paintCounterBackground.getColor()) : Color.WHITE);
                }
                if (!dotOnly) {
                    counter.setBounds(tmpRectF);
                    counter.draw(canvas);
                }
            }
            canvas.restore();
        }

        if (saveLayer) {
            canvas.restore();
        }
        if (primaryNavigationTab && isFocused() && !isInTouchMode() && CustomUiConfig.isCustomMode()) {
            if (dockSelection == null) dockSelection = new DockSelectionPainter();
            dockSelection.drawFocus(canvas, viewWidth, getHeight(), dockIndicatorColor);
        }
    }

    private Drawable premiumStarDrawable;
    private int dockIndicatorColor;

    /** Keep large counters out of neighbouring touch areas without losing the exact accessible count. */
    public void setMainUnreadCount(int value, boolean animated) {
        final int count = Math.max(0, value);
        final boolean compact = CustomUiConfig.isCustomMode() && count > 99;
        if (mainUnreadCount == count && compactUnread == compact) return;
        boolean sameBadge = mainUnreadCount >= 0 && compactUnread && compact;
        if (mainUnreadCount != count) {
            unreadDescription = count > 0 ? LocaleController.formatPluralString("NewMessages", count) : null;
            // Keep the action (Chats) and exact state (N new messages) separate where available.
            if (android.os.Build.VERSION.SDK_INT >= 30) setStateDescription(unreadDescription);
        }
        mainUnreadCount = count;
        compactUnread = compact;
        if (sameBadge) return; // still says 99+; don't animate or remeasure identical glyphs
        String label = count == 0 ? null : compact ? LocaleController.formatNumber(99, ',') + "+"
                : LocaleController.formatNumber(count, ',');
        setCounter(label, false, animated);
    }

    private boolean reducedDockMotion() {
        return primaryNavigationTab && CustomUiConfig.isCustomMode() && !LiveWallpaperRenderer.areMotionAnimationsEnabled();
    }

    public void setCounter(String text, boolean isError, boolean animated) {
        if (animated && reducedDockMotion()) animated = false;
        counter.setText(text, animated);
        isHasCounterAnimator.setValue(!TextUtils.isEmpty(text), animated);
        isHasCounterErrorAnimator.setValue(isError, animated);
    }

    public void setPremiumBadge(boolean usePremiumBadge) {
        usePremiumCounter = usePremiumBadge;
    }

    public void setSelected(boolean selected, boolean animated) {
        if (animated && reducedDockMotion()) animated = false;
        isSelectedAnimator.setDuration(LumaMotion.tabDuration(320));
        isSelectedAnimator.setInterpolator(selected
                ? LumaMotion.tabSelect(AnimatorUtils.DECELERATE_INTERPOLATOR)
                : LumaMotion.sheetClose(AnimatorUtils.DECELERATE_INTERPOLATOR));
        isSelectedAnimator.setValue(selected, animated);
        if (primaryNavigationTab && animated && selected) {
            CustomUiDrawHelper.performHaptic(this, false);
        }
        if (primaryNavigationTab) super.setSelected(selected);
        checkPlayAnimation(animated);

        textView.setTypeface(selected ? AndroidUtilities.getTypeface(AndroidUtilities.TYPEFACE_ROBOTO_EXTRA_BOLD) : AndroidUtilities.bold());
    }

    public boolean isTabSelected() {
        return isSelectedAnimator.getValue();
    }

    @Override
    public void onFactorChanged(int id, float factor, float fraction, FactorAnimator callee) {
        if (id == ANIMATOR_ID_IS_SELECTED) {
            applyColors();
            applyCustomIconAndLabelLayout();
        }
        invalidate();
    }

    private boolean needUpdateBackupViewColor;

    private void applyColors() {
        if (isMainDockTab) selectedSurface = Theme.getColor(Theme.key_windowBackgroundWhite, resourcesProvider);
        int effSelected = colorSelected, effSelectedText = colorSelectedText;
        int idleIcon = colorDefault, idleText = colorDefault;
        if (primaryNavigationTab && CustomUiConfig.isCustomMode()) {
            dockPalette.update(resourcesProvider);
            dockIndicatorColor = dockPalette.fill;
            effSelected = dockPalette.icon;
            effSelectedText = dockPalette.text;
            idleIcon = dockPalette.mutedIcon;
            idleText = dockPalette.mutedText;
        } else if (isMainDockTab && CustomUiConfig.isCustomMode()) {
            dockIndicatorColor = effSelected = CustomUiDrawHelper.ensureContrast(CustomUiConfig.getEffectiveAccent(colorSelected), selectedSurface, 3);
            effSelectedText = CustomUiDrawHelper.readableText(CustomUiConfig.getEffectiveAccent(colorSelectedText), selectedSurface);
        }
        final float colorProgress = MathUtils.clamp(isSelectedAnimator.getFloatValue(), 0f, 1f);
        final int color = ColorUtils.blendARGB(idleIcon, effSelected, colorProgress);
        final int colorText = ColorUtils.blendARGB(idleText, effSelectedText, colorProgress);

        final PorterDuffColorFilter filter = new PorterDuffColorFilter(color, PorterDuff.Mode.SRC_IN);
        if (backupImageView != null && needUpdateBackupViewColor) {
            backupImageView.setColorFilter(filter);
            backupImageView.invalidate();
        }
        imageView.setColorFilter(filter);
        textView.setTextColor(colorText);
    }

    @Override
    public void updateColors() {
        // every theme frame: applyColors allocates a color filter, so only when a color changed
        if (colorDefault != Theme.getColor(Theme.key_glass_tabUnselected, resourcesProvider) ||
            colorSelected != Theme.getColor(Theme.key_glass_tabSelected, resourcesProvider) ||
            colorSelectedText != Theme.getColor(Theme.key_glass_tabSelectedText, resourcesProvider) ||
            isMainDockTab && selectedSurface != Theme.getColor(Theme.key_windowBackgroundWhite, resourcesProvider) ||
            primaryNavigationTab && CustomUiConfig.isCustomMode() && dockPalette.update(resourcesProvider)) {
            updateColorsLottie();
        }
    }

    @Override
    public void addColorKeys(java.util.HashSet<Integer> colors) {
        colors.add(Theme.key_glass_tabUnselected);
        if (isMainDockTab) colors.add(Theme.key_windowBackgroundWhite);
        if (primaryNavigationTab) {
            colors.add(Theme.key_glass_targetMainTabs);
            colors.add(Theme.key_featuredStickers_addButton);
            colors.add(Theme.key_windowBackgroundWhiteBlackText);
        }
        colors.add(Theme.key_glass_tabSelected);
        colors.add(Theme.key_glass_tabSelectedText);
    }

    public void updateColorsLottie() {
        colorDefault = Theme.getColor(Theme.key_glass_tabUnselected, resourcesProvider);
        colorSelected = Theme.getColor(Theme.key_glass_tabSelected, resourcesProvider);
        colorSelectedText = Theme.getColor(Theme.key_glass_tabSelectedText, resourcesProvider);
        applyColors();
        invalidate();
    }


    private boolean lastIsSelected;
    private int lastIconAnimationRaw;
    private long lastBotIconId;
    /**
     * The attach strip's tabs (views that are rebound and re-attached): a state set without an animation shows its
     * final frame at once and never plays, also when the view is attached again.
     */
    private boolean iconJumpsWithoutAnimation;
    /** The icon rests at the final frame of the selected state {@code restingSelected} (see showIconStateNow). */
    private boolean iconAtRest;
    private boolean restingSelected;

    private void checkPlayAnimation(boolean animated) {
        final boolean isSelected = isSelectedAnimator.getValue();

        if (tabAnimationBot !=  null) {
            boolean animatedIcon = true;
            TLRPC.TL_attachMenuBotIcon icon = MediaDataController.getAnimatedAttachMenuBotIcon(tabAnimationBot, isSelected);
            if (icon == null) {
                icon = MediaDataController.getStaticAttachMenuBotIcon(tabAnimationBot);
                animatedIcon = false;
            }
            if (icon != null && icon.icon != null) {
                TLRPC.Document iconDoc = icon.icon;
                if (lastBotIconId != icon.icon.id) {
                    String filter = "24_24" + (animatedIcon && !animated || true ? "_lastframe" : "");
                    backupImageView.setImage(
                        ImageLocation.getForDocument(iconDoc), filter,
                        ImageLocation.getForDocument(iconDoc), filter,
                        animatedIcon ? null : DocumentObject.getSvgThumb(iconDoc, Theme.key_windowBackgroundGray, 1f),
                        tabAnimationBot
                    );
                    lastBotIconId = iconDoc.id;
                }
            } else {
                backupImageView.clearImage();
            }
            applyColors();
            return;
        }

        if (tabAnimation == null) {
            return;
        }

        if (tabAnimation.iconStatic != -1) {
            imageView.setImageResource(tabAnimation.iconStatic);
            applyColors();
            return;
        }

        if (!animated && (iconJumpsWithoutAnimation || reducedDockMotion())) {
            showIconStateNow(isSelected);
            return;
        }
        iconAtRest = false;

        final int animationToSet = isSelected ?
            tabAnimation.iconToFilled : tabAnimation.iconToOutline;

        if (tabAnimation.endFrameMid != -1) {
            boolean update = lastIsSelected != isSelected;
            if (lastIconAnimationRaw != animationToSet) {
                lastIconAnimationRaw = animationToSet;
                imageView.setAnimation(animationToSet, 24, 24);
                update = true;
            }

            if (update) {
                final RLottieDrawable drawable = imageView.getAnimatedDrawable();
                if (drawable == null) {
                    return;
                }

                if (isSelected) {
                    drawable.setCustomEndFrame(tabAnimation.endFrameMid);
                    if (drawable.getCurrentFrame() >= tabAnimation.endFrameEnd - 2) {
                        drawable.setCurrentFrame(0, false);
                    }
                    if (drawable.getCurrentFrame() <= tabAnimation.endFrameMid) {
                        drawable.start();
                    } else {
                        drawable.setCurrentFrame(tabAnimation.endFrameMid);
                    }
                } else {
                    if (drawable.getCurrentFrame() >= tabAnimation.endFrameMid - 1) {
                        drawable.setCustomEndFrame(tabAnimation.endFrameEnd - 1);
                        drawable.start();
                    } else {
                        drawable.setCustomEndFrame(0);
                        drawable.setCurrentFrame(0);
                    }
                }
            }
            lastIsSelected = isSelected;
            return;
        }

        if (tabAnimation.iconToFilled != tabAnimation.iconToOutline) {
            if (lastIconAnimationRaw != animationToSet) {
                lastIconAnimationRaw = animationToSet;

                imageView.setAnimation(animationToSet, 24, 24);
                imageView.getAnimatedDrawable().setPlayInDirectionOfCustomEndFrame(false);
                if (animated) {
                    imageView.getAnimatedDrawable().setCurrentFrame(0);
                    imageView.playAnimation();
                } else {
                    imageView.getAnimatedDrawable().setProgress(0.99f);
                }
            }
            return;
        }

        if (imageView.getAnimatedDrawable() == null) {
            imageView.setAnimation(tabAnimation.iconToFilled, 24, 24);
        }

        final RLottieDrawable drawable = imageView.getAnimatedDrawable();
        if (drawable == null) {
            return;
        }

        if (lastIsSelected != isSelected) {
            lastIsSelected = isSelected;
            if (isSelected) {
                drawable.setPlayInDirectionOfCustomEndFrame(false);
                drawable.setCurrentFrame(0);
                drawable.setCustomEndFrame(drawable.getFramesCount());
            } else {
                drawable.setPlayInDirectionOfCustomEndFrame(true);
                drawable.setCurrentFrame(drawable.getFramesCount());
                drawable.setCustomEndFrame(0);
            }
            imageView.playAnimation();
        }
    }

    /**
     * The icon at the final frame of {@code selected}'s state, at once: a running animation stops, nothing plays (also
     * not when the view is attached again). Only the state shown decides the frame, never what the view showed before.
     */
    private void showIconStateNow(boolean selected) {
        final RLottieDrawable shown = imageView.getAnimatedDrawable();
        if (iconAtRest && restingSelected == selected && shown != null && !shown.isRunning()) {
            imageView.stopAnimation();
            return;
        }
        final int res = selected ? tabAnimation.iconToFilled : tabAnimation.iconToOutline;
        // a new drawable: no frame of an animation that ran on the old one can land after this
        imageView.clearAnimationDrawable();
        imageView.setAnimation(res, 24, 24);
        imageView.stopAnimation();
        final RLottieDrawable drawable = imageView.getAnimatedDrawable();
        if (drawable != null) {
            final int end = (int) (drawable.getFramesCount() * 0.99f);
            final int frame;
            if (tabAnimation.endFrameMid != -1) {
                frame = selected ? tabAnimation.endFrameMid : 0;
            } else if (tabAnimation.iconToFilled != tabAnimation.iconToOutline) {
                // each file ends at its state
                frame = end;
            } else {
                frame = selected ? end : 0;
            }
            drawable.setPlayInDirectionOfCustomEndFrame(false);
            drawable.setCustomEndFrame(frame);
            if (frame > 0) {
                drawable.setCurrentFrame(frame, false);
            }
        }
        lastIconAnimationRaw = res;
        lastIsSelected = selected;
        iconAtRest = true;
        restingSelected = selected;
        applyColors();
    }

    public static GlassTabView createMainTab(Context context, Theme.ResourcesProvider resourcesProvider, TabAnimation tabAnimation, @StringRes int stringRes) {
        GlassTabView tab = new GlassTabView(context);
        tab.isMainDockTab = true;
        tab.textView.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        tab.setFocusable(true);
        tab.resourcesProvider = resourcesProvider;
        tab.tabAnimation = tabAnimation;
        tab.navigationTitleRes = stringRes;
        tab.textView.setText(LocaleController.getString(stringRes));
        tab.checkPlayAnimation(false);
        tab.imageView.setLayoutParams(LayoutHelper.createFrame(24, 24, Gravity.CENTER_HORIZONTAL | Gravity.TOP, 0, 4, 0, 0));
        tab.colorDefault = Theme.getColor(Theme.key_glass_tabUnselected, resourcesProvider);
        tab.colorSelected = Theme.getColor(Theme.key_glass_tabSelected, resourcesProvider);
        tab.colorSelectedText = Theme.getColor(Theme.key_glass_tabSelectedText, resourcesProvider);
        tab.applyColors();
        tab.applyCustomIconAndLabelLayout();
        return tab;
    }

    public static GlassTabView createAvatar(Context context, Theme.ResourcesProvider resourcesProvider, int currentAccount, @StringRes int stringRes) {
        GlassTabView tab = new GlassTabView(context);
        tab.isMainDockTab = true;
        tab.textView.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        tab.setFocusable(true);
        tab.resourcesProvider = resourcesProvider;
        tab.navigationTitleRes = stringRes;
        tab.textView.setText(LocaleController.getString(stringRes));
        tab.imageView.setVisibility(GONE);

        TLRPC.User user = MessagesController.getInstance(currentAccount).getUser(UserConfig.getInstance(currentAccount).getClientUserId());
        AvatarDrawable avatarDrawable = new AvatarDrawable(user);

        BackupImageView backupImageView = new BackupImageView(context);
        backupImageView.setForUserOrChat(user, avatarDrawable);
        backupImageView.setRoundRadius(dp(11));
        tab.backupImageView = backupImageView;

        tab.addView(backupImageView, LayoutHelper.createFrame(22, 22, Gravity.CENTER_HORIZONTAL | Gravity.TOP, 0, 5, 0, 0));
        tab.colorDefault = Theme.getColor(Theme.key_glass_tabUnselected, resourcesProvider);
        tab.colorSelected = Theme.getColor(Theme.key_glass_tabSelected, resourcesProvider);
        tab.colorSelectedText = Theme.getColor(Theme.key_glass_tabSelectedText, resourcesProvider);
        tab.applyColors();
        tab.applyCustomIconAndLabelLayout();
        return tab;
    }

    public void updateUserAvatar(int currentAccount) {
        TLRPC.User user = MessagesController.getInstance(currentAccount).getUser(UserConfig.getInstance(currentAccount).getClientUserId());
        AvatarDrawable avatarDrawable = new AvatarDrawable(user);
        backupImageView.setForUserOrChat(user, avatarDrawable);
    }

    public static GlassTabView createAttachTab(Context context, Theme.ResourcesProvider resourcesProvider) {
        GlassTabView tab = new GlassTabView(context);
        tab.resourcesProvider = resourcesProvider;
        tab.iconJumpsWithoutAnimation = true;
        tab.selfMeasure = true;
        tab.textView.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 11);
        tab.textView.setPadding(dp(8), 0, dp(8), 0);
        tab.checkPlayAnimation(false);
        tab.imageView.setLayoutParams(LayoutHelper.createFrame(24, 24, Gravity.CENTER_HORIZONTAL | Gravity.TOP, 0, 4, 0, 0));
        tab.colorDefault = Theme.getColor(Theme.key_glass_tabUnselected, resourcesProvider);
        tab.colorSelected = Theme.getColor(Theme.key_glass_tabSelected, resourcesProvider);
        tab.colorSelectedText = Theme.getColor(Theme.key_glass_tabSelectedText, resourcesProvider);
        tab.applyColors();
        return tab;
    }

    public static GlassTabView createAttachBotTab(Context context, Theme.ResourcesProvider resourcesProvider) {
        GlassTabView tab = new GlassTabView(context);
        tab.resourcesProvider = resourcesProvider;
        tab.selfMeasure = true;
        tab.textView.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 11);
        tab.textView.setPadding(dp(8), 0, dp(8), 0);
        tab.imageView.setVisibility(GONE);
        tab.checkPlayAnimation(false);
        tab.backupImageView = new BackupImageView(context);
        tab.addView(tab.backupImageView, LayoutHelper.createFrame(24, 24, Gravity.CENTER_HORIZONTAL | Gravity.TOP, 0, 4, 0, 0));
        tab.colorDefault = Theme.getColor(Theme.key_glass_tabUnselected, resourcesProvider);
        tab.colorSelected = Theme.getColor(Theme.key_glass_tabSelected, resourcesProvider);
        tab.colorSelectedText = Theme.getColor(Theme.key_glass_tabSelectedText, resourcesProvider);
        tab.applyColors();
        return tab;
    }

    public BackupImageView getBackupImageView() {
        return backupImageView;
    }

    private boolean selfMeasure;
    private int additionalWidth;

    public void setAdditionalWidth(int additionalWidth) {
        this.additionalWidth = additionalWidth;
        this.selfMeasure = true;
    }

    public float measureAttachTabWidth() {
        final float textWidth = measureTextWidth();
        final float padding = lerp(dpf2(16), dp(8), MathUtils.clamp((textWidth - dp(40)) / dp(16), 0, 1));
        return Math.min(dp(84), (int) (textWidth + padding * 2));
    }

    public float attachScale = 1;
    public void setAttachScale(float scale) {
        textView.setScaleX(scale);
        textView.setScaleY(scale);
        imageView.setScaleX(scale);
        imageView.setScaleY(scale);
        if (backupImageView != null) {
            backupImageView.setScaleX(scale);
            backupImageView.setScaleY(scale);
        }
        attachScale = scale;
        invalidate();
    }

    @Override
    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        if (selfMeasure) {
            final int width = (int) (measureAttachTabWidth()) + additionalWidth;
            super.onMeasure(MeasureSpec.makeMeasureSpec(width, MeasureSpec.EXACTLY), heightMeasureSpec);
        } else {
            super.onMeasure(widthMeasureSpec, heightMeasureSpec);
        }
    }

    @Override
    public float measureTextWidth() {
        if (iconsOnly) return 0;
        return defaultTextPaint.measureText(textView.getText().toString());
    }

    private TextPaint scaledTextPaint;

    @Override
    public float measureTextWidth(float textSizeDp) {
        if (iconsOnly) return 0;
        if (scaledTextPaint == null) {
            scaledTextPaint = new TextPaint(defaultTextPaint);
        }
        scaledTextPaint.setTextSize(labelSizePx(textSizeDp));
        return scaledTextPaint.measureText(textView.getText().toString());
    }

    @Override
    public void setTextSizeDp(float textSizeDp) {
        final float px = labelSizePx(textSizeDp);
        if (textView.getTextSize() != px) {
            if (primaryNavigationTab && CustomUiConfig.isCustomMode()) {
                textView.setTextSize(TypedValue.COMPLEX_UNIT_PX, px);
            } else {
                textView.setTextSize(TypedValue.COMPLEX_UNIT_DIP, textSizeDp);
            }
            defaultTextPaint.setTextSize(px);
        }
    }

    private float labelSizePx(float size) {
        // applyDimension honours Android 14's nonlinear font scaling. Width measurement and
        // TextView render must agree, especially for Russian titles in narrow Split screen.
        return primaryNavigationTab && CustomUiConfig.isCustomMode()
                ? TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, size, getResources().getDisplayMetrics())
                : dp(size);
    }

    private enum TabAnimationType {
        LOTTIE,
        STATIC
    }

    public enum TabAnimation {
        CONTACTS(R.raw.tab_contacts),
        NEWS(R.raw.tab_news),
        CALLS(R.raw.tab_calls),
        CHATS(R.raw.tab_chats),
        SETTINGS(R.raw.tab_settings),

        CHECKLIST(R.raw.tab_checklist, R.raw.tab_checklist_reverse),
        COLORS(R.raw.tab_colors, R.raw.tab_colors_reverse),
        FILES(R.raw.tab_files, R.raw.tab_files_reverse),
        GALLERY(R.raw.tab_gallery, R.raw.tab_gallery_reverse),
        GIFT(R.raw.tab_gift, R.raw.tab_gift_reverse),
        LOCATION(R.raw.tab_location, R.raw.tab_location_reverse),
        STICKER(R.raw.tab_sticker, R.raw.tab_sticker_reverse),
        EMOJI(R.raw.tab_emoji, R.raw.tab_emoji_reverse),
        MODELS(R.raw.tab_models, R.raw.tab_models_reverse),
        MUSIC(R.raw.tab_music, R.raw.tab_music_reverse),
        POLL(R.raw.tab_poll, R.raw.tab_poll_reverse),
        SYMBOLS(R.raw.tab_symbols, R.raw.tab_symbols_reverse),
        REPLIES(R.raw.tab_reply, R.raw.tab_reply_reverse),
        WALLET(R.raw.tab_wallet, R.raw.tab_wallet_reverse),
        LINK(TabAnimationType.STATIC, R.drawable.tabs_link_24),
        ARTICLE(R.raw.tab_article, R.raw.tab_article_reverse),
        GRAM(R.raw.gram, R.raw.gram_reverse),

        BOOSTS(R.raw.boosts, 25, 49),
        MONETIZATION(R.raw.monetize, 19, 45),
        STORIES_SAVED(R.raw.msg_stories_saved, 20, 40),
        STORIES_ARCHIVE(R.raw.msg_stories_archive);

        public final @RawRes int iconToFilled;
        public final @RawRes int iconToOutline;
        public final @DrawableRes int iconStatic;
        public final int endFrameMid, endFrameEnd;

        TabAnimation(int iconRes, int endFrameMid, int endFrameEnd) {
            this.iconToFilled = iconRes;
            this.iconToOutline = iconRes;
            this.endFrameMid = endFrameMid;
            this.endFrameEnd = endFrameEnd;
            this.iconStatic = -1;
        }

        TabAnimation(TabAnimationType type, int icon) {
            if (type == TabAnimationType.LOTTIE) {
                this.iconToFilled = icon;
                this.iconToOutline = icon;
                this.iconStatic = -1;
            } else {
                this.iconStatic = icon;
                this.iconToFilled = -1;
                this.iconToOutline = -1;
            }
            this.endFrameMid = -1;
            this.endFrameEnd = -1;
        }

        TabAnimation(int iconRes) {
            this.iconToFilled = iconRes;
            this.iconToOutline = iconRes;
            this.endFrameMid = -1;
            this.endFrameEnd = -1;
            this.iconStatic = -1;
        }

        TabAnimation(int iconToFilled, int iconToOutline) {
            this.iconToFilled = iconToFilled;
            this.iconToOutline = iconToOutline;
            this.endFrameMid = -1;
            this.endFrameEnd = -1;
            this.iconStatic = -1;
        }
    }

    public void setTabAnimation(TabAnimation animation) {
        tabAnimation = animation;
        tabAnimationBot = null;
        lastIconAnimationRaw = 0;
        lastBotIconId = 0;
        iconAtRest = false;
        imageView.clearAnimationDrawable();
        checkPlayAnimation(false);
    }

    public void setText(CharSequence text) {
        textView.setText(text);
    }


    private AvatarDrawable avatarDrawable;

    public void setAttachBot(TLRPC.User user, TLRPC.TL_attachMenuBot bot, int currentAccount) {
        if (user == null || bot == null) {
            return;
        }
        tabAnimation = null;
        tabAnimationBot = bot;
        lastIconAnimationRaw = 0;
        lastBotIconId = 0;
        textView.setText(bot.short_name);

        backupImageView.setRoundRadius(0);
        backupImageView.setSize(dp(24), dp(24));
        backupImageView.setLayoutParams(LayoutHelper.createFrame(24, 24, Gravity.CENTER_HORIZONTAL | Gravity.TOP, 0, 4, 0, 0));
        needUpdateBackupViewColor = true;
        checkPlayAnimation(false);
        applyColors();
        invalidate();
    }

    public void setAttachBotUser(TLRPC.User user, int currentAccount) {
        if (user == null) {
            return;
        }
        tabAnimation = null;
        tabAnimationBot = null;
        lastIconAnimationRaw = 0;
        lastBotIconId = 0;

        textView.setText(ContactsController.formatName(user.first_name, user.last_name));
        if (avatarDrawable == null) {
            avatarDrawable = new AvatarDrawable();
        }
        avatarDrawable.setInfo(currentAccount, user);
        backupImageView.setForUserOrChat(user, avatarDrawable);
        backupImageView.setSize(-1, -1);
        backupImageView.setRoundRadius(dp(11.33f));
        backupImageView.setLayoutParams(LayoutHelper.createFrame(22, 22, Gravity.CENTER_HORIZONTAL | Gravity.TOP, 0, 5, 0, 0));
        backupImageView.setColorFilter(null);
        needUpdateBackupViewColor = false;
        invalidate();
    }

    public void onPreBind() {

    }
}