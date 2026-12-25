package org.telegram.ui;

import static org.telegram.messenger.AndroidUtilities.dp;
import static org.telegram.messenger.AndroidUtilities.dpf2;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Region;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.animation.OvershootInterpolator;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.core.graphics.ColorUtils;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.forkgram.CustomUiConfig;
import org.telegram.ui.Components.CubicBezierInterpolator;
import org.telegram.ui.Components.CustomUiDrawHelper;
import org.telegram.ui.Components.LayoutHelper;
import org.telegram.ui.Components.SettingsActionInk;

/** The Settings identity only presents the text already masked by SettingsActivity. */
final class SettingsIdentityHeader extends LinearLayout {
    private static final OvershootInterpolator RELEASE_INTERPOLATOR = new OvershootInterpolator(1.65f);
    private static final float[] SHEEN_STOPS = {0f, 0.45f, 1f};
    private static final float[] CROWN_STOPS = {0f, 0.5f, 1f};
    private static final float[] RIM_STOPS = {0f, 0.48f, 1f};

    final TextView name;
    final TextView detail;

    private final GradientDrawable detailPill = new GradientDrawable();
    private final Paint fillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint shadowPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint sheenPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint crownPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint rimPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint outerRimPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF cardRect = new RectF();
    private final RectF shadowRect = new RectF();
    private final RectF rimRect = new RectF();
    private final RectF crownRect = new RectF();
    private final Path cardPath = new Path();
    private final Matrix sheenMatrix = new Matrix();
    private final Matrix crownMatrix = new Matrix();
    private final Matrix rimMatrix = new Matrix();
    private final int[] tmpColors = new int[3];

    private static final float CROWN_WIDTH_FRACTION = 0.54f;
    private static final int TIER_LIGHT = 0;
    private static final int TIER_DARK = 1;
    private static final int TIER_OLED = 2;

    private LinearGradient sheenShader;
    private LinearGradient crownShader;
    private LinearGradient rimShader;
    private int cachedShaderTier = -1;
    private float cachedLeft = Float.NaN, cachedTop = Float.NaN, cachedWidth = Float.NaN, cachedHeight = Float.NaN;

    private final int insetHorizontal;
    private final int insetTop;
    private final int insetBottom;
    private final int detailPadH;
    private final int detailPadV;
    private final float cardInsetH;
    private final float cardInsetTop;
    private final float cardInsetBottom;
    private final float cornerRadius;
    private final Typeface detailTypeface;

    private boolean wallpaper;
    private int surfaceTier;
    private boolean lightInk;
    private int cardFillColor;
    private int accentColor;
    private boolean usingCustomBounce;

    SettingsIdentityHeader(Context context) {
        super(context);
        setWillNotDraw(false);
        setOrientation(VERTICAL);
        setGravity(Gravity.CENTER_HORIZONTAL);
        cardInsetH = dpf2(3.5f);
        cardInsetTop = dpf2(1.5f);
        cardInsetBottom = dpf2(4.5f);
        cornerRadius = dpf2(20f);
        insetHorizontal = dp(20);
        insetTop = dp(9);
        insetBottom = dp(12);
        detailPadH = dp(10);
        detailPadV = dp(2);
        setPadding(insetHorizontal, insetTop, insetHorizontal, insetBottom);

        rimPaint.setStyle(Paint.Style.STROKE);
        outerRimPaint.setStyle(Paint.Style.STROKE);

        name = createLabel(context, 22);
        name.setTypeface(AndroidUtilities.bold());
        name.setLetterSpacing(-0.015f);
        addView(name, LayoutHelper.createLinear(LayoutHelper.WRAP_CONTENT, LayoutHelper.WRAP_CONTENT));

        detail = createLabel(context, 13);
        detail.setLetterSpacing(0.01f);
        detail.setPadding(detailPadH, detailPadV, detailPadH, detailPadV);
        detailTypeface = detail.getTypeface();
        detailPill.setCornerRadius(dpf2(10f));
        addView(detail, LayoutHelper.createLinear(LayoutHelper.WRAP_CONTENT, LayoutHelper.WRAP_CONTENT, 0, 3, 0, 0));
        detail.setVisibility(View.GONE);
    }

    private static TextView createLabel(Context context, int fontSize) {
        TextView view = new TextView(context);
        view.setTextSize(TypedValue.COMPLEX_UNIT_SP, fontSize);
        view.setGravity(Gravity.CENTER);
        view.setMaxLines(1);
        view.setEllipsize(TextUtils.TruncateAt.END);
        return view;
    }

    void updateDetailVisibility() {
        detail.setVisibility(detail.length() == 0 ? View.GONE : View.VISIBLE);
    }

    void updateColors(boolean withWallpaper, int percent, int surface, int primary, int secondary) {
        if (wallpaper != withWallpaper) {
            wallpaper = withWallpaper;
            detail.setTypeface(wallpaper ? SettingsWallpaperStyle.SECONDARY_WEIGHT : detailTypeface);
            detail.setBackground(wallpaper ? detailPill : null);
            // Drawables can supply padding; reserve the same insets in every mode.
            detail.setPadding(detailPadH, detailPadV, detailPadH, detailPadV);
            setPadding(insetHorizontal, insetTop, insetHorizontal, insetBottom);
        }
        if (withWallpaper) {
            SettingsActionInk.Colors colors = SettingsActionInk.resolve(surface, primary, secondary, percent);
            double lum = ColorUtils.calculateLuminance(surface | 0xff000000);
            surfaceTier = lum <= 0.012 ? TIER_OLED : lum <= 0.18 ? TIER_DARK : TIER_LIGHT;
            lightInk = ColorUtils.calculateLuminance(colors.ink()) > 0.5;
            cardFillColor = colors.fill();
            accentColor = colors.accent();
            fillPaint.setColor(cardFillColor);
            ensureShaders(surfaceTier);

            int pillColor = ColorUtils.setAlphaComponent(lightInk ? Color.BLACK : Color.WHITE, lightInk ? 44 : 72);
            detailPill.setColor(pillColor);
            detailPill.setStroke(Math.max(1, dp(0.55f)),
                    ColorUtils.setAlphaComponent(lightInk ? Color.WHITE : Color.BLACK, lightInk ? 34 : 20));
            name.setTextColor(colors.ink());
            if (lightInk) {
                name.setShadowLayer(dpf2(1.5f), 0f, dpf2(0.5f), 0x28000000);
            } else {
                name.setShadowLayer(0f, 0f, 0f, 0);
            }
            int worstCardBackdrop = ColorUtils.compositeColors(cardFillColor, lightInk ? Color.WHITE : Color.BLACK);
            int pillBacking = ColorUtils.compositeColors(pillColor, worstCardBackdrop);
            detail.setTextColor(CustomUiDrawHelper.readableText(colors.accent(), pillBacking));
        } else {
            name.setShadowLayer(0f, 0f, 0f, 0);
            name.setTextColor(primary);
            detail.setTextColor(secondary);
            accentColor = primary;
        }
        invalidate();
    }

    private void ensureShaders(int tier) {
        if (cachedShaderTier == tier) return;
        cachedShaderTier = tier;
        final boolean oled = tier == TIER_OLED;
        final boolean dark = tier != TIER_LIGHT;

        tmpColors[0] = ColorUtils.setAlphaComponent(Color.WHITE, oled ? 24 : dark ? 28 : 52);
        tmpColors[1] = ColorUtils.setAlphaComponent(Color.WHITE, oled ? 8 : dark ? 9 : 16);
        tmpColors[2] = 0x00FFFFFF;
        sheenShader = new LinearGradient(0f, 0f, 0f, 0.46f, tmpColors, SHEEN_STOPS, Shader.TileMode.CLAMP);
        sheenPaint.setShader(sheenShader);

        tmpColors[0] = 0x00FFFFFF;
        tmpColors[1] = ColorUtils.setAlphaComponent(Color.WHITE, oled ? 68 : dark ? 78 : 132);
        tmpColors[2] = 0x00FFFFFF;
        crownShader = new LinearGradient(0f, 0f, 1f, 0f, tmpColors, CROWN_STOPS, Shader.TileMode.CLAMP);
        crownPaint.setShader(crownShader);

        tmpColors[0] = ColorUtils.setAlphaComponent(Color.WHITE, oled ? 58 : dark ? 66 : 118);
        tmpColors[1] = ColorUtils.setAlphaComponent(Color.WHITE, oled ? 18 : dark ? 20 : 36);
        tmpColors[2] = ColorUtils.setAlphaComponent(Color.WHITE, oled ? 30 : dark ? 34 : 60);
        rimShader = new LinearGradient(0f, 0f, 1f, 1f, tmpColors, RIM_STOPS, Shader.TileMode.CLAMP);
        rimPaint.setShader(rimShader);
        cachedWidth = Float.NaN;
    }

    private void updateShaderBounds(float radius) {
        final float l = cardRect.left;
        final float t = cardRect.top;
        final float w = cardRect.width();
        final float h = cardRect.height();
        if (l == cachedLeft && t == cachedTop && w == cachedWidth && h == cachedHeight) return;
        cachedLeft = l;
        cachedTop = t;
        cachedWidth = w;
        cachedHeight = h;

        cardPath.rewind();
        cardPath.addRoundRect(cardRect, radius, radius, Path.Direction.CW);

        sheenMatrix.setScale(w, h);
        sheenMatrix.postTranslate(l, t);
        sheenShader.setLocalMatrix(sheenMatrix);

        rimMatrix.setScale(w, h);
        rimMatrix.postTranslate(l, t);
        rimShader.setLocalMatrix(rimMatrix);

        final float crownW = w * CROWN_WIDTH_FRACTION;
        final float crownL = cardRect.centerX() - crownW * 0.5f;
        crownMatrix.setScale(crownW, 1f);
        crownMatrix.postTranslate(crownL, t);
        crownShader.setLocalMatrix(crownMatrix);
    }

    @SuppressWarnings("deprecation")
    private void drawAmbientShadow(Canvas canvas, float radius) {
        final boolean dark = surfaceTier != TIER_LIGHT;
        int save = canvas.save();
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            canvas.clipOutPath(cardPath);
        } else {
            canvas.clipPath(cardPath, Region.Op.DIFFERENCE);
        }
        // Two-pass soft ambient lift clipped outside the card so translucent glass stays luminous.
        shadowRect.set(cardRect.left - dpf2(1f), cardRect.top + dpf2(2.5f),
                cardRect.right + dpf2(1f), cardRect.bottom + dpf2(3.5f));
        shadowPaint.setColor(dark ? 0x24000000 : 0x13000000);
        canvas.drawRoundRect(shadowRect, radius + dpf2(1f), radius + dpf2(1f), shadowPaint);

        shadowRect.set(cardRect.left + dpf2(2f), cardRect.top + dpf2(2f),
                cardRect.right - dpf2(2f), cardRect.bottom + dpf2(2f));
        shadowPaint.setColor(dark ? 0x36000000 : 0x1E000000);
        canvas.drawRoundRect(shadowRect, radius, radius, shadowPaint);
        canvas.restoreToCount(save);
    }

    @Override
    protected void onDraw(@NonNull Canvas canvas) {
        final int w = getWidth();
        final int h = getHeight();
        if (w <= 0 || h <= 0) return;

        cardRect.set(cardInsetH, cardInsetTop, w - cardInsetH, h - cardInsetBottom);
        final float radius = Math.min(cornerRadius, Math.min(cardRect.width(), cardRect.height()) * 0.5f);

        if (wallpaper && cardRect.width() > 0f && cardRect.height() > 0f) {
            final boolean dark = surfaceTier != TIER_LIGHT;
            ensureShaders(surfaceTier);
            updateShaderBounds(radius);
            drawAmbientShadow(canvas, radius);

            fillPaint.setColor(cardFillColor);
            canvas.drawRoundRect(cardRect, radius, radius, fillPaint);

            if (CustomUiConfig.isEffectiveGlassSheen()) {
                sheenPaint.setAlpha(isPressed() ? 255 : 215);
                canvas.drawRoundRect(cardRect, radius, radius, sheenPaint);
                // Whisper top specular crown glint balanced for OLED black and pure-white light surfaces.
                final float crownW = cardRect.width() * CROWN_WIDTH_FRACTION;
                final float crownL = cardRect.centerX() - crownW * 0.5f;
                final float glintH = Math.max(1f, dpf2(1.05f));
                final float glintTop = cardRect.top + (dark ? dpf2(0.7f) : dpf2(0.95f));
                crownRect.set(crownL, glintTop, crownL + crownW, glintTop + glintH);
                crownPaint.setAlpha(isPressed() ? 255 : 215);
                canvas.drawRoundRect(crownRect, glintH * 0.5f, glintH * 0.5f, crownPaint);
            }

            if (isPressed()) {
                fillPaint.setColor(lightInk ? 0x18FFFFFF : 0x10000000);
                canvas.drawRoundRect(cardRect, radius, radius, fillPaint);
            }

            if (!dark) {
                float outerSw = Math.max(1f, dpf2(0.6f));
                outerRimPaint.setStrokeWidth(outerSw);
                outerRimPaint.setColor(0x1B000000);
                rimRect.set(cardRect);
                rimRect.inset(outerSw * 0.5f, outerSw * 0.5f);
                canvas.drawRoundRect(rimRect, Math.max(0f, radius - outerSw * 0.5f),
                        Math.max(0f, radius - outerSw * 0.5f), outerRimPaint);
            }

            float innerSw = Math.max(1f, dpf2(0.68f));
            float innerInset = dark ? innerSw * 0.5f : innerSw * 1.15f;
            rimPaint.setStrokeWidth(innerSw);
            rimRect.set(cardRect);
            rimRect.inset(innerInset, innerInset);
            canvas.drawRoundRect(rimRect, Math.max(0f, radius - innerInset),
                    Math.max(0f, radius - innerInset), rimPaint);
        }

        if (isFocused() && !isInTouchMode()) {
            float focusSw = Math.max(1f, dpf2(1.4f));
            outerRimPaint.setStrokeWidth(focusSw);
            outerRimPaint.setColor(ColorUtils.setAlphaComponent(accentColor, 185));
            rimRect.set(cardRect);
            rimRect.inset(focusSw * 0.5f, focusSw * 0.5f);
            canvas.drawRoundRect(rimRect, Math.max(0f, radius - focusSw * 0.5f),
                    Math.max(0f, radius - focusSw * 0.5f), outerRimPaint);
        }
    }

    @Override
    protected void drawableStateChanged() {
        super.drawableStateChanged();
        if (wallpaper || isFocused()) {
            invalidate();
        }
    }

    @Override
    public void setPressed(boolean pressed) {
        if (isPressed() == pressed) {
            super.setPressed(pressed);
            return;
        }
        super.setPressed(pressed);
        if (CustomUiConfig.isCustomMode()) {
            usingCustomBounce = true;
            CustomUiDrawHelper.applyPressBounce(this, pressed);
        } else {
            if (usingCustomBounce) {
                usingCustomBounce = false;
                CustomUiDrawHelper.applyPressBounce(this, false);
            }
            animate().cancel();
            if (pressed) {
                animate().scaleX(0.972f).scaleY(0.972f)
                        .setDuration(90)
                        .setInterpolator(CubicBezierInterpolator.EASE_OUT)
                        .start();
            } else {
                animate().scaleX(1f).scaleY(1f)
                        .setDuration(190)
                        .setInterpolator(RELEASE_INTERPOLATOR)
                        .start();
            }
        }
        invalidate();
    }

    @Override
    protected void onDetachedFromWindow() {
        animate().cancel();
        if (usingCustomBounce) {
            usingCustomBounce = false;
            CustomUiDrawHelper.applyPressBounce(this, false);
        }
        setScaleX(1f);
        setScaleY(1f);
        super.onDetachedFromWindow();
    }
}
