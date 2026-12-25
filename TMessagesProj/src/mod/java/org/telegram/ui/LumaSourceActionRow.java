package org.telegram.ui;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PorterDuff;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.InsetDrawable;
import android.graphics.drawable.LayerDrawable;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.core.graphics.ColorUtils;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.LocaleController;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Components.CustomUiDrawHelper;

import static org.telegram.messenger.AndroidUtilities.dp;
import static org.telegram.messenger.AndroidUtilities.dpf2;

/**
 * A draft source and its independent chooser action. Use one row on wide screens
 * and keep the same actionable views, in the same focus order, when it must wrap.
 */
final class LumaSourceActionRow extends ViewGroup {
    private static final int ICON_BADGE_DP = 38;
    private static final int ICON_GAP_DP = 12;

    private final View icon;
    private final View description;
    private final TextView label;
    private final TextView action;
    private final int accentColor;
    private final GradientDrawable iconBg = new GradientDrawable();
    private final GradientDrawable pillBg = new GradientDrawable();
    private final Paint selectionPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint chevronPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint focusRing = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path chevronPath = new Path();
    private final RectF workRect = new RectF();
    private boolean stacked;
    private int actionStart;
    private int upperHeight;
    private int lastSurface;
    private int lastPrimary;
    private boolean lastSelected;
    private boolean styled;

    LumaSourceActionRow(Context context, View icon, View description, TextView label, TextView action) {
        super(context);
        this.icon = icon;
        this.description = description;
        this.label = label;
        this.action = action;
        this.accentColor = ColorUtils.setAlphaComponent(action.getCurrentTextColor(), 255);
        icon.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        description.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
        setFocusable(true);

        if (icon instanceof ImageView iv) {
            iv.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
            final int pad = dp(8);
            iv.setPadding(pad, pad, pad, pad);
        }
        iconBg.setCornerRadius(dpf2(11.5f));
        icon.setBackground(iconBg);

        label.setTypeface(AndroidUtilities.bold());
        if (description instanceof ViewGroup group) {
            for (int i = 0; i < group.getChildCount(); i++) {
                final View child = group.getChildAt(i);
                if (child instanceof TextView tv && tv != label) {
                    tv.setLineSpacing(dpf2(1.2f), 1f);
                }
            }
        }

        final boolean rtl = LocaleController.isRTL;
        final int pillStart = dp(12);
        final int pillEnd = dp(22);
        action.setPadding(rtl ? pillEnd : pillStart, dp(6), rtl ? pillStart : pillEnd, dp(6));
        action.setOnTouchListener((v, event) -> {
            final int masked = event.getActionMasked();
            if (masked == MotionEvent.ACTION_DOWN) {
                CustomUiDrawHelper.applyPressBounce(v, true);
            } else if (masked == MotionEvent.ACTION_UP || masked == MotionEvent.ACTION_CANCEL
                    || masked == MotionEvent.ACTION_OUTSIDE) {
                CustomUiDrawHelper.applyPressBounce(v, false);
            }
            return false;
        });

        pillBg.setCornerRadius(dpf2(14f));
        chevronPaint.setStyle(Paint.Style.STROKE);
        chevronPaint.setStrokeWidth(dpf2(1.5f));
        chevronPaint.setStrokeCap(Paint.Cap.ROUND);
        chevronPaint.setStrokeJoin(Paint.Join.ROUND);
        focusRing.setStyle(Paint.Style.STROKE);
        focusRing.setStrokeWidth(dpf2(1.75f));

        addView(icon);
        addView(description);
        addView(action);
        applyVisuals();
    }

    @Override
    public void setSelected(boolean selected) {
        if (isSelected() == selected && styled) return;
        super.setSelected(selected);
        applyVisuals();
        invalidate();
    }

    @Override
    public void setPressed(boolean pressed) {
        super.setPressed(pressed);
        CustomUiDrawHelper.applyPressBounce(icon, pressed);
    }

    private void applyVisuals() {
        final int surface = Theme.getColor(Theme.key_dialogBackground) | 0xff000000;
        final int primary = Theme.getColor(Theme.key_dialogTextBlack);
        final boolean selected = isSelected();
        if (styled && surface == lastSurface && primary == lastPrimary && selected == lastSelected) return;
        styled = true;
        lastSurface = surface;
        lastPrimary = primary;
        lastSelected = selected;

        final boolean dark = SettingsWallpaperStyle.isDarkSurface(surface);
        final int secondary = Theme.getColor(Theme.key_dialogTextGray3);
        final int baseIcon = Theme.getColor(Theme.key_dialogIcon);
        final int rimStroke = Math.max(1, dp(SettingsCardTransparency.CARD_RIM_DP));

        final int badgeFill = selected
                ? ColorUtils.blendARGB(surface, accentColor, dark ? 0.22f : 0.14f)
                : ColorUtils.blendARGB(surface, dark ? Color.WHITE : Color.BLACK, dark ? 0.08f : 0.045f);
        final int badgeRim = selected
                ? ColorUtils.setAlphaComponent(accentColor, dark ? 116 : 82)
                : ColorUtils.setAlphaComponent(dark ? Color.WHITE : Color.BLACK, dark ? 40 : 22);
        iconBg.setColor(badgeFill);
        iconBg.setStroke(rimStroke, badgeRim);
        icon.setBackground(iconBg);
        if (icon instanceof ImageView iv) {
            iv.setColorFilter(CustomUiDrawHelper.readableText(selected ? accentColor : baseIcon, badgeFill),
                    PorterDuff.Mode.SRC_IN);
        }

        final int titleColor = CustomUiDrawHelper.readableText(selected ? accentColor : primary, surface);
        final int subColor = CustomUiDrawHelper.readableText(secondary, surface);
        label.setTextColor(titleColor);
        if (description instanceof ViewGroup group) {
            for (int i = 0; i < group.getChildCount(); i++) {
                final View child = group.getChildAt(i);
                if (child instanceof TextView tv && tv != label) {
                    tv.setTextColor(subColor);
                }
            }
        }

        final int pillFill = ColorUtils.blendARGB(surface, accentColor,
                selected ? (dark ? 0.28f : 0.17f) : (dark ? 0.18f : 0.10f));
        final int pillRim = ColorUtils.setAlphaComponent(accentColor,
                selected ? (dark ? 118 : 88) : (dark ? 82 : 56));
        final int pillInk = CustomUiDrawHelper.readableText(accentColor, pillFill);
        pillBg.setColor(pillFill);
        pillBg.setStroke(rimStroke, pillRim);
        final int ripple = ColorUtils.setAlphaComponent(accentColor, dark ? 46 : 30);
        final Drawable pillLayer = new LayerDrawable(new Drawable[]{pillBg, Theme.getRoundRectSelectorDrawable(dp(14), ripple)});
        action.setBackground(new InsetDrawable(pillLayer, 0, dp(6), 0, dp(6)));
        action.setTextColor(pillInk);
        chevronPaint.setColor(pillInk);
        selectionPaint.setColor(ColorUtils.setAlphaComponent(accentColor, dark ? 30 : 18));
        focusRing.setColor(titleColor);
    }

    @Override
    protected void dispatchDraw(Canvas canvas) {
        final int w = getWidth();
        final int h = getHeight();
        if (isSelected() && w > 0 && h > dp(4)) {
            workRect.set(0f, dp(2), w, h - dp(2));
            final float r = dpf2(12f);
            canvas.drawRoundRect(workRect, r, r, selectionPaint);
        }
        super.dispatchDraw(canvas);
        if (action.getVisibility() == VISIBLE && action.getWidth() > dp(20) && action.getHeight() > dp(12)) {
            final boolean rtl = LocaleController.isRTL;
            final float cx = rtl ? dp(12.5f) : action.getWidth() - dp(12.5f);
            final float cy = action.getHeight() * 0.5f;
            final float halfH = dpf2(3.4f);
            final float tip = rtl ? -dpf2(2.8f) : dpf2(2.8f);
            chevronPath.rewind();
            chevronPath.moveTo(cx - tip * 0.45f, cy - halfH);
            chevronPath.lineTo(cx + tip * 0.55f, cy);
            chevronPath.lineTo(cx - tip * 0.45f, cy + halfH);
            final int saved = canvas.save();
            canvas.translate(action.getLeft(), action.getTop());
            canvas.scale(action.getScaleX(), action.getScaleY(), action.getPivotX(), action.getPivotY());
            canvas.drawPath(chevronPath, chevronPaint);
            canvas.restoreToCount(saved);
        }
        if (isFocused() && !isInTouchMode() && w > dp(6) && h > dp(6)) {
            final float inset = dpf2(2f);
            canvas.drawRoundRect(inset, inset, w - inset, h - inset, dpf2(12f), dpf2(12f), focusRing);
        }
    }

    @Override protected void onMeasure(int widthSpec, int heightSpec) {
        final int horizontalPadding = getPaddingLeft() + getPaddingRight();
        final int badgePx = dp(ICON_BADGE_DP);
        final int iconGap = dp(ICON_GAP_DP);
        final int naturalWidth = Math.max(dp(260), Math.round(label.getPaint().measureText(label.getText().toString()))
                + Math.round(action.getPaint().measureText(action.getText().toString()))
                + badgePx + iconGap + dp(12) + action.getPaddingLeft() + action.getPaddingRight());
        final int width = MeasureSpec.getMode(widthSpec) == MeasureSpec.UNSPECIFIED
                ? naturalWidth + horizontalPadding : MeasureSpec.getSize(widthSpec);
        final int content = Math.max(0, width - horizontalPadding);
        final int iconWidth = Math.min(badgePx, content);
        final int afterIcon = Math.min(content, iconWidth + iconGap);
        final int freeHeight = MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED);
        icon.measure(exact(iconWidth), exact(iconWidth));
        action.measure(MeasureSpec.makeMeasureSpec(content, MeasureSpec.AT_MOST), freeHeight);
        // Keep enough space for a readable phrase, not just one tall column of letters.
        final int usefulText = Math.max(dp(118), Math.round(7.5f * label.getTextSize()));
        stacked = content - afterIcon - dp(8) - action.getMeasuredWidth() < usefulText;
        final int availableText = Math.max(0, content - afterIcon - (stacked ? 0 : dp(8) + action.getMeasuredWidth()));
        description.measure(exact(availableText), freeHeight);
        if (stacked) {
            actionStart = content - afterIcon >= dp(96) ? afterIcon : 0;
            action.measure(MeasureSpec.makeMeasureSpec(content - actionStart, MeasureSpec.AT_MOST), freeHeight);
        } else {
            actionStart = content - action.getMeasuredWidth();
        }
        upperHeight = stacked ? Math.max(iconWidth, description.getMeasuredHeight())
                : Math.max(iconWidth, Math.max(description.getMeasuredHeight(), action.getMeasuredHeight()));
        final int height = upperHeight + (stacked ? dp(2) + action.getMeasuredHeight() : 0)
                + getPaddingTop() + getPaddingBottom();
        setMeasuredDimension(resolveSize(width, widthSpec), resolveSize(Math.max(getSuggestedMinimumHeight(), height), heightSpec));
    }

    private static int exact(int pixels) {
        return MeasureSpec.makeMeasureSpec(pixels, MeasureSpec.EXACTLY);
    }

    private void place(View child, int logicalStart, int top) {
        final int left = LocaleController.isRTL ? getWidth() - getPaddingRight() - logicalStart - child.getMeasuredWidth()
                : getPaddingLeft() + logicalStart;
        child.layout(left, top, left + child.getMeasuredWidth(), top + child.getMeasuredHeight());
    }

    @Override protected void onLayout(boolean changed, int l, int t, int r, int b) {
        final int top = getPaddingTop();
        final int iconGap = dp(ICON_GAP_DP);
        place(icon, 0, top + (stacked ? Math.max(0, (description.getMeasuredHeight() - icon.getMeasuredHeight()) / 2)
                : (upperHeight - icon.getMeasuredHeight()) / 2));
        place(description, Math.min(getWidth() - getPaddingLeft() - getPaddingRight(), icon.getMeasuredWidth() + iconGap),
                top + (upperHeight - description.getMeasuredHeight()) / 2);
        place(action, actionStart, stacked ? top + upperHeight + dp(2) : top + (upperHeight - action.getMeasuredHeight()) / 2);
    }

    @Override protected LayoutParams generateDefaultLayoutParams() {
        return new LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT);
    }

    @Override public CharSequence getAccessibilityClassName() {
        return android.widget.Button.class.getName();
    }
}
