package org.telegram.ui.Components;

import static org.telegram.messenger.AndroidUtilities.dp;
import static org.telegram.messenger.AndroidUtilities.dpf2;
import static org.telegram.messenger.AndroidUtilities.lerp;

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Outline;
import android.graphics.PorterDuff;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;
import android.os.Build;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewOutlineProvider;
import android.widget.FrameLayout;
import android.widget.ImageView;

import androidx.annotation.DrawableRes;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.RawRes;

import org.telegram.messenger.LocaleController;
import org.telegram.messenger.forkgram.CustomUiConfig;
import org.telegram.messenger.utils.ViewOutlineProviderImpl;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Components.blur3.drawable.BlurredBackgroundDrawable;
import org.telegram.ui.Components.blur3.drawable.color.BlurredBackgroundColorProviderThemed;
import org.telegram.utils.glass.source.GlassSourceColor;

import java.util.ArrayList;

import me.vkryl.android.animator.BoolAnimator;
import me.vkryl.android.animator.FactorAnimator;

@SuppressLint("ViewConstructor")
public class FragmentFloatingButton extends FrameLayout implements FactorAnimator.Target, Theme.Colorable {
    private final int ANIMATOR_ID_BUTTON_VISIBLE = 0;
    private final int ANIMATOR_ID_PROGRESS_VISIBLE = 1;

    private final BoolAnimator animatorButtonVisible = new BoolAnimator(ANIMATOR_ID_BUTTON_VISIBLE, this,
        CubicBezierInterpolator.EASE_OUT_QUINT, 380, true);

    private final BoolAnimator animatorProgressVisible = new BoolAnimator(ANIMATOR_ID_PROGRESS_VISIBLE, this,
        CubicBezierInterpolator.EASE_OUT_QUINT, 380);


    public final RLottieImageView imageView;
    public final RadialProgressView progressView;
    private final Theme.ResourcesProvider resourcesProvider;
    private ArrayList<View> additionalContentViews;
    private final boolean isSubButton;

    public FragmentFloatingButton(@NonNull Context context, Theme.ResourcesProvider resourcesProvider) {
        this(context, resourcesProvider, false);
    }

    public FragmentFloatingButton(@NonNull Context context, Theme.ResourcesProvider resourcesProvider, boolean isSubButton) {
        super(context);

        this.resourcesProvider = resourcesProvider;
        this.isSubButton = isSubButton;

        imageView = new RLottieImageView(context);
        imageView.setScaleType(ImageView.ScaleType.CENTER);
        addView(imageView, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.MATCH_PARENT));

        progressView = new RadialProgressView(context);
        progressView.setSize(dp(18));
        progressView.setStrokeWidth(2);
        addView(progressView, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.MATCH_PARENT));
        setAnimatedVisibility(progressView, 0);

        ScaleStateListAnimator.apply(this);
        if (!isSubButton) {
            setOutlineProvider(ViewOutlineProviderImpl.BOUNDS_OVAL);
            setTranslationZ(dpf2(0.5f));
        }

        if (isSubButton) {
            iBlur3ColorProviderTabs = new BlurredBackgroundColorProviderThemed(null, Theme.key_dialogBackground) {
                @Override
                public int getStrokeColorTop() {
                    return isDark() ? 0x06FFFFFF : 0x11000000;
                }

                @Override
                public int getStrokeColorBottom() {
                    return isDark() ? 0x11FFFFFF : 0x20000000;
                }

                @Override
                public int getShadowColor() {
                    return isDark() ? 0x04FFFFFF : 0x20000000;
                }
            };
            iBlur3SourceColor = new GlassSourceColor();
            iBlur3Background = new BlurredBackgroundDrawable(iBlur3SourceColor);
            iBlur3Background.setColorProvider(iBlur3ColorProviderTabs);
            iBlur3Background.setStrokeWidth(dpf2(0.4f), dpf2(0.4f));
            iBlur3Background.setRadius(dp(18));
            iBlur3Background.setPadding(dp(5.66f));
        }

        updateColors();
    }

    public void setProgressVisible(boolean visible, boolean animated) {
        animatorProgressVisible.setValue(visible, animated);
    }

    public void setButtonVisible(boolean visible, boolean animated) {
        animatorButtonVisible.setValue(visible, animated);
    }

    public boolean getButtonVisible() {
        return animatorButtonVisible.getValue();
    }

    public boolean getProgressVisible() {
        return animatorProgressVisible.getValue();
    }

    @Override
    public void onFactorChanged(int id, float factor, float fraction, FactorAnimator callee) {
        if (id == ANIMATOR_ID_BUTTON_VISIBLE) {
            setAnimatedVisibility(this, factor);
            setClickable(factor >= 0.99f);
            setAdditionalTranslationY(dp(isSubButton ? 64 : 40) * (1f - factor));
        } else if (id == ANIMATOR_ID_PROGRESS_VISIBLE) {
            setAnimatedVisibility(progressView, factor);
            setAnimatedVisibility(imageView, 1f - factor);
            if (additionalContentViews != null) {
                for (View v : additionalContentViews) {
                    setAnimatedVisibility(v, 1f - factor);
                }
            }
        }
    }

    public void setAnimation(@RawRes int animation, int size) {
        imageView.setAnimation(animation, size, size);
    }

    public void setImageResource(@DrawableRes int drawable) {
        imageView.setImageResource(drawable);
    }

    private GlassSourceColor iBlur3SourceColor;
    private BlurredBackgroundDrawable iBlur3Background;
    private BlurredBackgroundColorProviderThemed iBlur3ColorProviderTabs;

    private Drawable themedBackground;
    private int themedIconColor;
    private boolean themedIconColorSet;
    private int themedBackgroundColor, themedBackgroundPressedColor;

    private final RectF customBounds = new RectF();
    private boolean customOutlineApplied;

    @Override
    public void setPressed(boolean pressed) {
        super.setPressed(pressed);
        CustomUiDrawHelper.applyPressBounce(this, pressed);
    }

    public void applyCustomStyle() {
        updateColors();
        if (getLayoutParams() instanceof FrameLayout.LayoutParams && !isSubButton) {
            FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) getLayoutParams();
            int desiredSize = CustomUiConfig.isCustomMode() ? dp(CustomUiConfig.getFabSizeDp()) : dp(SIZE);
            int desiredW = (CustomUiConfig.isCustomMode() && CustomUiConfig.getFabShape() == CustomUiConfig.SHAPE_SOFT_PILL)
                    ? Math.round(desiredSize * 1.24f)
                    : desiredSize;
            if (lp.width != desiredW || lp.height != desiredSize) {
                lp.width = desiredW;
                lp.height = desiredSize;
                setLayoutParams(lp);
            }
        }
        invalidate();
    }

    private void syncCustomOutlineProvider() {
        if (isSubButton || Build.VERSION.SDK_INT < Build.VERSION_CODES.LOLLIPOP) {
            return;
        }
        if (CustomUiConfig.isCustomMode()) {
            if (!customOutlineApplied) {
                customOutlineApplied = true;
                setOutlineProvider(new ViewOutlineProvider() {
                    @Override
                    public void getOutline(View view, Outline outline) {
                        int w = view.getWidth();
                        int h = view.getHeight();
                        if (w <= 0 || h <= 0) return;
                        customBounds.set(0, 0, w, h);
                        float rad = CustomUiDrawHelper.resolveShapeCornerRadius(
                                customBounds, CustomUiConfig.getFabShape(), CustomUiConfig.getFabCornerRadiusDp());
                        outline.setRoundRect(0, 0, w, h, Math.min(Math.min(w, h) * 0.5f, rad));
                    }
                });
            }
            invalidateOutline();
        } else if (customOutlineApplied) {
            customOutlineApplied = false;
            setOutlineProvider(ViewOutlineProviderImpl.BOUNDS_OVAL);
            invalidateOutline();
        }
    }

    @Override
    public void updateColors() {
        if (imageView == null || progressView == null) {
            return;
        }
        final boolean custom = CustomUiConfig.isCustomMode();
        final boolean dark = resourcesProvider != null ? resourcesProvider.isDark() : Theme.isCurrentThemeDark();
        syncCustomOutlineProvider();

        float iconScale = custom ? (CustomUiConfig.getFabIconScalePct() / 100f) : 1f;
        imageView.setScaleX(iconScale);
        imageView.setScaleY(iconScale);

        final boolean recolorBackground = themedBackground != null && getBackground() == themedBackground;
        if (isSubButton) {
            final int iconColor = Theme.getColor(Theme.key_actionBarDefaultIcon, resourcesProvider);
            if (iconColor != themedIconColor || !themedIconColorSet) {
                themedIconColor = iconColor;
                themedIconColorSet = true;
                imageView.setColorFilter(iconColor, PorterDuff.Mode.SRC_IN);
            }
            progressView.setProgressColor(Theme.getColor(Theme.key_actionBarDefaultIcon, resourcesProvider));

            if (iBlur3SourceColor != null) {
                iBlur3SourceColor.setColor(Theme.getColor(Theme.key_windowBackgroundWhite));
            }
            if (iBlur3ColorProviderTabs != null) {
                iBlur3ColorProviderTabs.updateColors();
            }
            if (iBlur3Background != null) {
                if (custom) {
                    iBlur3Background.setRadius(Math.round(CustomUiConfig.scaleRadiusPx(Math.min(20f, CustomUiConfig.getFabCornerRadiusDp()))));
                } else {
                    iBlur3Background.setRadius(dp(18));
                }
                iBlur3Background.updateColors();
            }
            invalidate();

            int rad = custom ? Math.round(CustomUiConfig.scaleRadiusPx(Math.min(20f, CustomUiConfig.getFabCornerRadiusDp()))) : dp(18);
            int pressedColor = Theme.getColor(Theme.key_listSelector, resourcesProvider);
            if (recolorBackground && !custom) {
                if (pressedColor != themedBackgroundPressedColor) {
                    themedBackgroundPressedColor = pressedColor;
                    Theme.setSelectorDrawableColor(themedBackground, pressedColor, true);
                }
            } else {
                setBackground(themedBackground = Theme.createInsetRoundRectDrawable(themedBackgroundPressedColor = pressedColor, rad, dp(6)));
            }
        } else if (custom) {
            final int themeAccent = Theme.getColor(Theme.key_featuredStickers_addButton, resourcesProvider);
            final int defaultIcon = Theme.getColor(Theme.key_chats_actionIcon, resourcesProvider);
            final int iconColor = CustomUiDrawHelper.resolveActionButtonIconColor(
                    CustomUiConfig.getFabStyle(), defaultIcon, themeAccent, dark);
            themedIconColor = iconColor;
            themedIconColorSet = true;
            imageView.setColorFilter(iconColor, PorterDuff.Mode.SRC_IN);
            progressView.setProgressColor(iconColor);
            themedBackground = null;
            setBackground(null);
            invalidate();
        } else {
            final int iconColor = Theme.getColor(Theme.key_chats_actionIcon, resourcesProvider);
            if (iconColor != themedIconColor || !themedIconColorSet) {
                themedIconColor = iconColor;
                themedIconColorSet = true;
                imageView.setColorFilter(iconColor, PorterDuff.Mode.SRC_IN);
            }
            progressView.setProgressColor(Theme.getColor(Theme.key_chats_actionIcon, resourcesProvider));
            final int color = Theme.getColor(Theme.key_featuredStickers_addButton, resourcesProvider);
            final int pressedColor = Theme.getColor(Theme.key_featuredStickers_addButtonPressed, resourcesProvider);
            if (recolorBackground) {
                if (color != themedBackgroundColor || pressedColor != themedBackgroundPressedColor) {
                    themedBackgroundColor = color;
                    themedBackgroundPressedColor = pressedColor;
                    Theme.setSelectorDrawableColor(themedBackground, color, false);
                    Theme.setSelectorDrawableColor(themedBackground, pressedColor, true);
                    themedBackground.invalidateSelf();
                }
            } else {
                themedBackgroundColor = color;
                themedBackgroundPressedColor = pressedColor;
                setBackground(themedBackground = Theme.createSimpleSelectorCircleDrawable(dp(48), color, pressedColor));
            }
        }
    }

    public static final int SIZE = 48;

    public static FrameLayout.LayoutParams createSubButtonLayoutParams() {
        return LayoutHelper.createFrame(48, 48,
                (LocaleController.isRTL ? Gravity.LEFT : Gravity.RIGHT) | Gravity.BOTTOM,
                20, 0, 20, 14);
    }

    public static FrameLayout.LayoutParams createDefaultLayoutParams() {
        return LayoutHelper.createFrame(48, 48,
                (LocaleController.isRTL ? Gravity.LEFT : Gravity.RIGHT) | Gravity.BOTTOM,
                20, 0, 20, 14);
    }


    public static FrameLayout.LayoutParams createDefaultLayoutParamsBig() {
        return LayoutHelper.createFrame(56, 56,
                (LocaleController.isRTL ? Gravity.LEFT : Gravity.RIGHT) | Gravity.BOTTOM,
                20 /*24*/, 0, 20 /*24*/, 14 /*16*/);
    }

    private float additionalTranslationY;
    private float internalTranslationY;
    private boolean setTranslationInternal;

    private void setAdditionalTranslationY(float translationY) {
        if (additionalTranslationY != translationY) {
            setTranslationInternal = true;
            super.setTranslationY(internalTranslationY + translationY);
            setTranslationInternal = false;
            additionalTranslationY = translationY;
        }
    }

    @Override
    protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        super.onSizeChanged(w, h, oldw, oldh);
        if (iBlur3Background != null) {
            iBlur3Background.setBounds(0, 0, w, h);
        }
    }

    @Override
    public void draw(@NonNull Canvas canvas) {
        if (isSubButton) {
            if (iBlur3Background != null) {
                iBlur3Background.draw(canvas);
            }
            if (CustomUiConfig.isCustomMode() && getWidth() > 0 && getHeight() > 0) {
                int pad = dp(5);
                customBounds.set(pad, pad, getWidth() - pad, getHeight() - pad);
                boolean dark = resourcesProvider != null ? resourcesProvider.isDark() : Theme.isCurrentThemeDark();
                int accent = Theme.getColor(Theme.key_featuredStickers_addButton, resourcesProvider);
                CustomUiDrawHelper.drawIconButtonBackdrop(
                        canvas, customBounds.centerX(), customBounds.centerY(),
                        Math.min(customBounds.width(), customBounds.height()),
                        CustomUiConfig.getHeaderButtonStyle() == CustomUiConfig.ICON_BTN_BARE
                                ? CustomUiConfig.ICON_BTN_SQUIRCLE_GLASS
                                : CustomUiConfig.getHeaderButtonStyle(),
                        CustomUiConfig.getFabCornerRadiusDp(),
                        accent, dark, isPressed());
            }
        } else if (CustomUiConfig.isCustomMode() && getWidth() > 0 && getHeight() > 0) {
            boolean dark = resourcesProvider != null ? resourcesProvider.isDark() : Theme.isCurrentThemeDark();
            int accent = Theme.getColor(Theme.key_featuredStickers_addButton, resourcesProvider);
            customBounds.set(0, 0, getWidth(), getHeight());
            CustomUiDrawHelper.drawStyledActionButton(
                    canvas,
                    customBounds,
                    CustomUiConfig.getFabShape(),
                    CustomUiConfig.getFabStyle(),
                    CustomUiConfig.getFabCornerRadiusDp(),
                    accent,
                    CustomUiConfig.getFabGlassAlphaPct(),
                    CustomUiConfig.getFabBorderWidthDp(),
                    dark,
                    isPressed()
            );
        }
        super.draw(canvas);
    }

    @Override
    public void setTranslationY(float translationY) {
        if (internalTranslationY != translationY) {
            setTranslationInternal = true;
            super.setTranslationY(translationY + additionalTranslationY);
            setTranslationInternal = false;
            internalTranslationY = translationY;
        }
    }

    @Override
    public float getTranslationY() {
        if (setTranslationInternal) {
            return super.getTranslationY();
        }

        return internalTranslationY;
    }

    public void addAdditionalView(View view) {
        if (additionalContentViews == null) {
            additionalContentViews = new ArrayList<>();
        }
        additionalContentViews.add(view);
        setAnimatedVisibility(view, 1f - animatorProgressVisible.getFloatValue());
    }

    public static void setAnimatedVisibility(@Nullable View v, float f) {
        if (v == null) {
            return;
        }

        v.setAlpha(f);
        v.setScaleX(lerp(0.4f, 1f, f));
        v.setScaleY(lerp(0.4f, 1f, f));
        v.setVisibility(f > 0 ? VISIBLE : GONE);
    }
}
