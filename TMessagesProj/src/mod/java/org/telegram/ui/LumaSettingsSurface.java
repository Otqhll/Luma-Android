package org.telegram.ui;

import static org.telegram.messenger.AndroidUtilities.dp;
import static org.telegram.messenger.AndroidUtilities.dpf2;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.InsetDrawable;
import android.graphics.drawable.LayerDrawable;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewOutlineProvider;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.core.graphics.ColorUtils;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.Utilities;
import org.telegram.ui.ActionBar.BaseFragment;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Components.AppearanceRow;
import org.telegram.ui.Components.CustomUiDrawHelper;
import org.telegram.ui.Components.LayoutHelper;

/** Shared backdrop wrapper and reusable frosted card/badge components for Luma settings screens. */
public final class LumaSettingsSurface {
    private LumaSettingsSurface() {}

    public static FrameLayout wrap(BaseFragment owner, View content) {
        return wrap(owner, content, null);
    }

    /** Only report an active Luma wallpaper; the shared layer always paints an opaque fallback.
     * Live sources use their passive still; this screen never takes over OS wallpaper flags. */
    public static FrameLayout wrap(BaseFragment owner, View content, Utilities.Callback<Boolean> lumaWallpaperListener) {
        final FrameLayout root = new FrameLayout(content.getContext());
        attach(owner, root, lumaWallpaperListener);
        root.addView(content, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.MATCH_PARENT));
        return root;
    }

    /** Insert behind an existing content hierarchy without moving its children or binding to scrolling. */
    public static View attach(BaseFragment owner, FrameLayout host, Utilities.Callback<Boolean> lumaWallpaperListener) {
        final SettingsBackdrop layer = SettingsBackdrop.add(owner, host, false);
        if (lumaWallpaperListener != null) layer.setLumaWallpaperListener(lumaWallpaperListener);
        return layer;
    }

    /** Reveal the passive backdrop between section cards only while the backdrop view itself is visible. */
    public static void bindPassiveList(View backdrop, org.telegram.ui.Components.RecyclerListView list) {
        if (backdrop instanceof SettingsBackdrop layer) layer.bindPassiveSections(list);
    }

    /** Elevated frosted section card (18dp radius, 0.75dp gradient rim, top sheen, RTL-safe row dividers). */
    static final class SectionCard extends LinearLayout {
        private final SettingsWallpaperStyle.CardChrome chrome = new SettingsWallpaperStyle.CardChrome();
        private final GradientDrawable fill = new GradientDrawable();
        private final RectF bounds = new RectF();
        private boolean darkSurface;
        private int transparency;

        SectionCard(Context context) {
            super(context);
            setOrientation(VERTICAL);
            fill.setCornerRadius(dpf2(SettingsCardTransparency.CARD_RADIUS_DP));
            setBackground(fill);
            setOutlineProvider(ViewOutlineProvider.BACKGROUND);
            setClipToOutline(true);
        }

        void applySurface(int cardFillColor, boolean dark, int transparencyPercent) {
            darkSurface = dark;
            transparency = SettingsCardTransparency.clamp(transparencyPercent);
            fill.setCornerRadius(dpf2(SettingsCardTransparency.CARD_RADIUS_DP));
            fill.setColor(cardFillColor);
            // Native shadow bleeds darkly under translucent cards; keep elevation solely on opaque light cards.
            final float targetElevation = !dark && transparency == 0 && (cardFillColor >>> 24) >= 245
                    ? dpf2(1.25f) : 0f;
            if (getElevation() != targetElevation) setElevation(targetElevation);
            invalidate();
        }

        @Override
        protected void dispatchDraw(Canvas canvas) {
            super.dispatchDraw(canvas);
            final int w = getWidth();
            final int h = getHeight();
            if (w <= 0 || h <= 0) return;

            final boolean rtl = LocaleController.isRTL;
            final float endInset = dp(12);
            View prevRow = null;
            for (int i = 0, count = getChildCount(); i < count; i++) {
                final View child = getChildAt(i);
                if (child.getVisibility() != VISIBLE) continue;
                if (child instanceof AppearanceRow row) {
                    if (prevRow != null) {
                        final boolean iconVisible = row.getChildCount() > 0 && row.getChildAt(0).getVisibility() == VISIBLE;
                        final float startInset = iconVisible ? dp(54) : dp(12);
                        chrome.drawRowDivider(canvas, w, child.getTop(), startInset, endInset, rtl, darkSurface, transparency);
                    }
                    prevRow = row;
                } else {
                    prevRow = null;
                }
            }

            bounds.set(0f, 0f, w, h);
            final float radius = dpf2(SettingsCardTransparency.CARD_RADIUS_DP);
            chrome.drawOverlay(canvas, bounds, radius, radius, darkSurface, transparency, 1f);
        }
    }

    /** Compact frosted status pill with a crisp 0.75dp rim, RTL-safe indicator dot, and tactile press bounce. */
    static final class StatusBadge extends TextView {
        private final GradientDrawable bg = new GradientDrawable();
        private final Paint dotPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint focusRing = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final boolean interactive;
        private int dotColor;
        private int dotHaloColor;
        private int lastFill;
        private int lastRim;
        private int lastInk;
        private int lastDot;
        private boolean lastActive;
        private boolean styled;

        StatusBadge(Context context, Runnable onClick) {
            super(context);
            interactive = onClick != null;
            setGravity(Gravity.CENTER_VERTICAL);
            setSingleLine(true);
            setEllipsize(TextUtils.TruncateAt.END);
            setMaxWidth(dp(208));
            setTypeface(AndroidUtilities.bold());
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
            final boolean rtl = LocaleController.isRTL;
            final int startPad = dp(20);
            final int endPad = dp(11);
            final int vertPad = interactive ? dp(8) : dp(5);
            setPadding(rtl ? endPad : startPad, vertPad, rtl ? startPad : endPad, vertPad);
            setMinimumHeight(dp(interactive ? 40 : 28));
            bg.setCornerRadius(dpf2(14f));
            focusRing.setStyle(Paint.Style.STROKE);
            focusRing.setStrokeWidth(dpf2(1.5f));
            if (interactive) {
                setFocusable(true);
                setClickable(true);
                setOnClickListener(v -> {
                    CustomUiDrawHelper.performHaptic(v, false);
                    onClick.run();
                });
            }
        }

        void applyStyle(int surface, int primary, int accent, boolean active, boolean dark, int transparency) {
            final int effectiveTransparency = Math.min(SettingsCardTransparency.clamp(transparency), 36);
            final int base = SettingsCardTransparency.elevatedSurface(surface, dark, effectiveTransparency);
            final int tint = active ? ColorUtils.blendARGB(base, accent, dark ? 0.22f : 0.13f)
                    : ColorUtils.blendARGB(base, dark ? Color.WHITE : Color.BLACK, dark ? 0.08f : 0.05f);
            final int fill = SettingsCardTransparency.color(tint, effectiveTransparency);
            final int rim = active ? ColorUtils.setAlphaComponent(accent, dark ? 120 : 86)
                    : ColorUtils.setAlphaComponent(dark ? Color.WHITE : Color.BLACK, dark ? 44 : 24);
            final int ink = CustomUiDrawHelper.readableText(active ? accent : primary, tint);
            final int dot = active ? CustomUiDrawHelper.readableText(accent, tint)
                    : ColorUtils.setAlphaComponent(ink, dark ? 132 : 112);

            if (styled && active == lastActive && fill == lastFill && rim == lastRim && ink == lastInk && dot == lastDot) return;
            styled = true;
            lastActive = active;
            lastFill = fill;
            lastRim = rim;
            lastInk = ink;
            lastDot = dot;
            dotColor = dot;
            dotHaloColor = active ? ColorUtils.setAlphaComponent(accent, dark ? 68 : 44) : 0;

            bg.setColor(fill);
            bg.setStroke(Math.max(1, dp(SettingsCardTransparency.CARD_RIM_DP)), rim);
            if (interactive) {
                final int ripple = ColorUtils.setAlphaComponent(active ? accent : (dark ? Color.WHITE : Color.BLACK), dark ? 44 : 28);
                final Drawable layer = new LayerDrawable(new Drawable[]{bg, Theme.getRoundRectSelectorDrawable(dp(14), ripple)});
                setBackground(new InsetDrawable(layer, 0, dp(4), 0, dp(4)));
            } else {
                setBackground(bg);
            }
            setTextColor(ink);
            invalidate();
        }

        @Override
        public void setPressed(boolean pressed) {
            super.setPressed(pressed);
            if (interactive) CustomUiDrawHelper.applyPressBounce(this, pressed);
        }

        @Override
        protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            final int w = getWidth();
            final int h = getHeight();
            if (w <= 0 || h <= 0) return;

            final float cy = h * 0.5f;
            final float cx = LocaleController.isRTL ? w - dp(11) : dp(11);
            if (dotHaloColor != 0) {
                dotPaint.setColor(dotHaloColor);
                canvas.drawCircle(cx, cy, dpf2(5.2f), dotPaint);
            }
            dotPaint.setColor(dotColor);
            canvas.drawCircle(cx, cy, dpf2(2.8f), dotPaint);

            if (interactive && isFocused() && !isInTouchMode()) {
                final float insetV = dp(4) + dpf2(1f);
                final float insetH = dpf2(1f);
                focusRing.setColor(getCurrentTextColor());
                canvas.drawRoundRect(insetH, insetV, w - insetH, h - insetV, dpf2(13f), dpf2(13f), focusRing);
            }
        }

        @Override
        public CharSequence getAccessibilityClassName() {
            return interactive ? Button.class.getName() : super.getAccessibilityClassName();
        }
    }
}
