package org.telegram.ui;

import static org.telegram.messenger.AndroidUtilities.dp;
import static org.telegram.messenger.AndroidUtilities.dpf2;

import android.annotation.SuppressLint;
import android.app.Activity;
import android.content.Context;
import android.content.DialogInterface;
import android.content.res.ColorStateList;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.core.graphics.ColorUtils;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.UserConfig;
import org.telegram.messenger.forkgram.CustomUiConfig;
import org.telegram.ui.ActionBar.AlertDialog;
import org.telegram.ui.ActionBar.BaseFragment;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Cells.CheckBoxCell;
import org.telegram.ui.Components.CustomUiDrawHelper;
import org.telegram.ui.Components.LayoutHelper;

final class ModDialogChoices {
    private ModDialogChoices() {}

    static boolean isCurrentOwner(BaseFragment host, Activity owner, int account) {
        return owner != null && owner == host.getParentActivity() && !owner.isFinishing() && !owner.isDestroyed()
                && !host.isFinished && !host.isPaused() && !host.isRemovingFromStack()
                && host.getCurrentAccount() == account && UserConfig.selectedAccount == account;
    }

    static boolean acceptsClick(BaseFragment host, Activity owner, int account, AlertDialog dialog) {
        return !dialog.isDismissed() && dialog.isShowing() && isCurrentOwner(host, owner, account);
    }

    static CheckBoxCell choice(BaseFragment host, LinearLayout options, String title) {
        return choice(host, options, title, false);
    }

    static CheckBoxCell choice(BaseFragment host, LinearLayout options, CharSequence title, boolean divider) {
        FrostedChoiceCell cell = new FrostedChoiceCell(options.getContext(), host.getResourceProvider());
        cell.setText(title, "", false, divider);
        cell.setFocusable(true);
        LinearLayout.LayoutParams lp = LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT);
        lp.leftMargin = dp(12);
        lp.rightMargin = dp(12);
        lp.topMargin = dp(3);
        lp.bottomMargin = dp(3);
        options.addView(cell, lp);
        return cell;
    }

    static void styleMasterChoice(CheckBoxCell cell) {
        if (cell instanceof FrostedChoiceCell frosted) {
            frosted.setMaster(true);
        }
    }

    static void styleDestructiveChoice(CheckBoxCell cell) {
        if (cell instanceof FrostedChoiceCell frosted) {
            frosted.setDestructive(true);
        }
    }

    static void sectionGap(LinearLayout options, Theme.ResourcesProvider provider, boolean withHairline) {
        Context context = options.getContext();
        if (!withHairline) {
            View spacer = new View(context);
            options.addView(spacer, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, 6));
            return;
        }
        int dialogBg = opaqueDialogBg(provider);
        boolean dark = isDark(dialogBg);
        View line = new View(context);
        line.setBackgroundColor(ColorUtils.setAlphaComponent(dark ? Color.WHITE : Color.BLACK, dark ? 26 : 18));
        LinearLayout.LayoutParams lp = LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, 1);
        lp.height = Math.max(1, dp(0.75f));
        lp.leftMargin = dp(24);
        lp.rightMargin = dp(24);
        lp.topMargin = dp(6);
        lp.bottomMargin = dp(6);
        options.addView(line, lp);
    }

    static void updateButton(AlertDialog dialog, boolean enabled) {
        View next = dialog.getButton(DialogInterface.BUTTON_POSITIVE);
        if (next != null) {
            next.setEnabled(enabled);
            next.setAlpha(enabled ? 1f : 0.42f);
        }
    }

    static void styleDestructivePositive(AlertDialog dialog, Theme.ResourcesProvider provider) {
        View view = dialog.getButton(DialogInterface.BUTTON_POSITIVE);
        if (!(view instanceof TextView button)) return;
        int dialogBg = opaqueDialogBg(provider);
        boolean dark = isDark(dialogBg);
        int rawRed = Theme.getColor(Theme.key_text_RedBold, provider);
        float radius = CustomUiConfig.scaleRadiusPx(16f);
        boolean filledMode = CustomUiConfig.isCustomMode()
                && CustomUiConfig.getAlertBtnStyle() == CustomUiConfig.ALERT_BTN_FILLED_PILL;
        int fill;
        int stroke;
        if (filledMode) {
            fill = CustomUiDrawHelper.badgeFill(rawRed);
            stroke = ColorUtils.setAlphaComponent(Color.WHITE, dark ? 44 : 58);
            button.setTextColor(CustomUiDrawHelper.contrastText(fill));
        } else {
            fill = ColorUtils.setAlphaComponent(rawRed, dark ? 34 : 20);
            stroke = ColorUtils.setAlphaComponent(rawRed, dark ? 128 : 96);
            button.setTextColor(CustomUiDrawHelper.readableText(rawRed, ColorUtils.compositeColors(fill, dialogBg)));
        }
        button.setBackground(pillRipple(radius, fill, stroke, Math.max(1, dp(0.85f)),
                ColorUtils.setAlphaComponent(rawRed, dark ? 64 : 44)));
        button.setPadding(dp(16), 0, dp(16), 0);
    }

    static void styleSecondaryButton(AlertDialog dialog, int which, Theme.ResourcesProvider provider) {
        View view = dialog.getButton(which);
        if (!(view instanceof TextView button)) return;
        int dialogBg = opaqueDialogBg(provider);
        boolean dark = isDark(dialogBg);
        int selector = Theme.getColor(Theme.key_listSelector, provider);
        float radius = CustomUiConfig.scaleRadiusPx(16f);
        int fill = ColorUtils.setAlphaComponent(dark ? Color.WHITE : Color.BLACK, dark ? 16 : 10);
        int stroke = ColorUtils.setAlphaComponent(dark ? Color.WHITE : Color.BLACK, dark ? 28 : 20);
        button.setBackground(pillRipple(radius, fill, stroke, Math.max(1, dp(0.7f)), safeSelector(selector, dark)));
        button.setPadding(dp(14), 0, dp(14), 0);
    }

    static LinearLayout createStateChoiceCard(
            Context context,
            Theme.ResourcesProvider provider,
            String title,
            String stateLabel,
            boolean stateOn,
            String contentDescription,
            View.OnClickListener onClick
    ) {
        int dialogBg = opaqueDialogBg(provider);
        boolean dark = isDark(dialogBg);
        int accent = CustomUiConfig.getEffectiveAccent(Theme.getColor(Theme.key_featuredStickers_addButton, provider));
        int primary = CustomUiDrawHelper.readableText(Theme.getColor(Theme.key_dialogTextBlack, provider), dialogBg);
        int secondary = CustomUiDrawHelper.readableText(Theme.getColor(Theme.key_dialogTextGray, provider), dialogBg);
        int selector = safeSelector(Theme.getColor(Theme.key_listSelector, provider), dark);
        float radius = cardRadius();

        LinearLayout row = new LinearLayout(context) {
            @Override
            public void setPressed(boolean pressed) {
                super.setPressed(pressed);
                CustomUiDrawHelper.applyPressBounce(this, pressed);
            }

            @Override
            public CharSequence getAccessibilityClassName() {
                return Button.class.getName();
            }
        };
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setLayoutDirection(LocaleController.isRTL ? View.LAYOUT_DIRECTION_RTL : View.LAYOUT_DIRECTION_LTR);
        row.setMinimumHeight(dp(54));
        row.setPadding(LocaleController.isRTL ? dp(14) : dp(16), dp(10),
                LocaleController.isRTL ? dp(16) : dp(14), dp(10));
        row.setFocusable(true);
        row.setClickable(true);
        row.setContentDescription(contentDescription);
        row.setOnClickListener(onClick);

        int topFill = ColorUtils.blendARGB(dialogBg, stateOn ? accent : (dark ? Color.WHITE : Color.BLACK),
                stateOn ? (dark ? 0.14f : 0.08f) : (dark ? 0.075f : 0.022f));
        int bottomFill = ColorUtils.blendARGB(dialogBg, stateOn ? accent : (dark ? Color.WHITE : Color.BLACK),
                stateOn ? (dark ? 0.08f : 0.045f) : (dark ? 0.042f : 0.03f));
        int stroke = stateOn
                ? ColorUtils.setAlphaComponent(CustomUiDrawHelper.readableText(accent, bottomFill), dark ? 96 : 74)
                : hairline(dark, false);
        row.setBackground(frostedCardRipple(radius, topFill, bottomFill, stroke, Math.max(1, dp(0.75f)), selector));

        TextView label = new TextView(context);
        label.setText(title);
        label.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 15.5f);
        label.setTextColor(primary);
        label.setTypeface(stateOn ? AndroidUtilities.bold() : null);
        label.setGravity(leadingGravity() | Gravity.CENTER_VERTICAL);
        label.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
        label.setMaxLines(2);
        label.setEllipsize(TextUtils.TruncateAt.END);
        label.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        LinearLayout.LayoutParams labelLp = LayoutHelper.createLinear(0, LayoutHelper.WRAP_CONTENT, 1f);
        labelLp.setMarginEnd(dp(12));
        row.addView(label, labelLp);

        TextView badge = new TextView(context);
        badge.setText(stateLabel);
        badge.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 12.5f);
        badge.setTypeface(AndroidUtilities.bold());
        badge.setSingleLine(true);
        badge.setGravity(Gravity.CENTER);
        badge.setPadding(dp(10), dp(4), dp(10), dp(4));
        badge.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);

        int badgeFill = stateOn
                ? ColorUtils.setAlphaComponent(accent, dark ? 52 : 30)
                : ColorUtils.setAlphaComponent(dark ? Color.WHITE : Color.BLACK, dark ? 22 : 14);
        int badgeBacking = ColorUtils.compositeColors(badgeFill, bottomFill);
        int badgeStroke = stateOn
                ? ColorUtils.setAlphaComponent(CustomUiDrawHelper.readableText(accent, badgeBacking), dark ? 128 : 96)
                : hairline(dark, false);
        badge.setTextColor(stateOn
                ? CustomUiDrawHelper.readableText(accent, badgeBacking)
                : CustomUiDrawHelper.readableText(secondary, badgeBacking));
        GradientDrawable badgeBg = new GradientDrawable();
        badgeBg.setCornerRadius(dp(99));
        badgeBg.setColor(badgeFill);
        badgeBg.setStroke(Math.max(1, dp(0.75f)), badgeStroke);
        badge.setBackground(badgeBg);
        row.addView(badge, LayoutHelper.createLinear(LayoutHelper.WRAP_CONTENT, LayoutHelper.WRAP_CONTENT));
        return row;
    }

    static LinearLayout createSummaryCard(
            Context context,
            Theme.ResourcesProvider provider,
            CharSequence[] items,
            CharSequence warning
    ) {
        int dialogBg = opaqueDialogBg(provider);
        boolean dark = isDark(dialogBg);
        int accent = CustomUiConfig.getEffectiveAccent(Theme.getColor(Theme.key_featuredStickers_addButton, provider));
        int primary = CustomUiDrawHelper.readableText(Theme.getColor(Theme.key_dialogTextBlack, provider), dialogBg);
        int rawRed = Theme.getColor(Theme.key_text_RedBold, provider);
        float radius = cardRadius();

        LinearLayout wrapper = new LinearLayout(context);
        wrapper.setOrientation(LinearLayout.VERTICAL);
        wrapper.setPadding(dp(16), dp(2), dp(16), dp(6));

        if (items != null && items.length > 0) {
            LinearLayout listCard = new LinearLayout(context);
            listCard.setOrientation(LinearLayout.VERTICAL);
            listCard.setPadding(dp(14), dp(10), dp(14), dp(10));
            int topFill = ColorUtils.blendARGB(dialogBg, dark ? Color.WHITE : accent, dark ? 0.075f : 0.03f);
            int bottomFill = ColorUtils.blendARGB(dialogBg, dark ? Color.WHITE : Color.BLACK, dark ? 0.042f : 0.025f);
            GradientDrawable cardBg = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                    new int[]{topFill, bottomFill});
            cardBg.setCornerRadius(radius);
            cardBg.setStroke(Math.max(1, dp(0.75f)), hairline(dark, false));
            listCard.setBackground(cardBg);

            int dotColor = CustomUiDrawHelper.ensureContrast(accent, bottomFill, 3.0);
            for (int i = 0; i < items.length; i++) {
                LinearLayout line = new LinearLayout(context);
                line.setOrientation(LinearLayout.HORIZONTAL);
                line.setGravity(Gravity.CENTER_VERTICAL);
                line.setLayoutDirection(LocaleController.isRTL ? View.LAYOUT_DIRECTION_RTL : View.LAYOUT_DIRECTION_LTR);
                if (i > 0) line.setPadding(0, dp(7), 0, 0);

                View dot = new View(context);
                GradientDrawable dotBg = new GradientDrawable();
                dotBg.setShape(GradientDrawable.OVAL);
                dotBg.setColor(dotColor);
                dot.setBackground(dotBg);
                LinearLayout.LayoutParams dotLp = new LinearLayout.LayoutParams(dp(6), dp(6));
                dotLp.setMarginEnd(dp(10));
                line.addView(dot, dotLp);

                TextView label = new TextView(context);
                label.setText(items[i]);
                label.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 14.5f);
                label.setTextColor(primary);
                label.setGravity(leadingGravity() | Gravity.CENTER_VERTICAL);
                label.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
                line.addView(label, LayoutHelper.createLinear(0, LayoutHelper.WRAP_CONTENT, 1f));
                listCard.addView(line, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));
            }
            wrapper.addView(listCard, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));
        }

        if (!TextUtils.isEmpty(warning)) {
            TextView warn = new TextView(context);
            warn.setText(warning);
            warn.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 13.5f);
            warn.setLineSpacing(dpf2(2f), 1f);
            warn.setGravity(leadingGravity());
            warn.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
            warn.setPadding(dp(14), dp(10), dp(14), dp(10));
            int warnFill = ColorUtils.setAlphaComponent(rawRed, dark ? 34 : 20);
            int warnBacking = ColorUtils.compositeColors(warnFill, dialogBg);
            warn.setTextColor(CustomUiDrawHelper.readableText(rawRed, warnBacking));
            GradientDrawable warnBg = new GradientDrawable();
            warnBg.setCornerRadius(radius);
            warnBg.setColor(warnFill);
            warnBg.setStroke(Math.max(1, dp(0.8f)), ColorUtils.setAlphaComponent(rawRed, dark ? 116 : 84));
            warn.setBackground(warnBg);
            LinearLayout.LayoutParams wp = LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT);
            wp.topMargin = items != null && items.length > 0 ? dp(8) : 0;
            wrapper.addView(warn, wp);
        }
        return wrapper;
    }

    @SuppressLint("RtlHardcoded")
    private static int leadingGravity() {
        return LocaleController.isRTL ? Gravity.RIGHT : Gravity.LEFT;
    }

    private static int opaqueDialogBg(Theme.ResourcesProvider provider) {
        int bg = Theme.getColor(Theme.key_dialogBackground, provider);
        if (Color.alpha(bg) == 255) return bg;
        int fallback = Theme.getColor(Theme.key_windowBackgroundWhite, provider);
        return Color.alpha(bg) > 0
                ? ColorUtils.compositeColors(bg, ColorUtils.setAlphaComponent(fallback, 255))
                : ColorUtils.setAlphaComponent(fallback, 255);
    }

    private static boolean isDark(int color) {
        return ColorUtils.calculateLuminance(color | 0xFF000000) < 0.45;
    }

    private static int hairline(boolean dark, boolean stronger) {
        return ColorUtils.setAlphaComponent(dark ? Color.WHITE : Color.BLACK,
                stronger ? (dark ? 44 : 28) : (dark ? 28 : 18));
    }

    private static int safeSelector(int selector, boolean dark) {
        return Color.alpha(selector) == 0 ? (dark ? 0x1EFFFFFF : 0x16000000) : selector;
    }

    private static float cardRadius() {
        return Math.min(dp(18), Math.max(dp(10), CustomUiConfig.scaleRadiusPx(14f)));
    }

    private static Drawable roundedRipple(GradientDrawable body, float radius, int stroke, int strokePx, int ripple) {
        body.setCornerRadius(radius);
        body.setStroke(strokePx, stroke);
        GradientDrawable mask = new GradientDrawable();
        mask.setCornerRadius(radius);
        mask.setColor(Color.WHITE);
        return new RippleDrawable(ColorStateList.valueOf(ripple), body, mask);
    }

    private static Drawable pillRipple(float radius, int fill, int stroke, int strokePx, int ripple) {
        GradientDrawable body = new GradientDrawable();
        body.setColor(fill);
        return roundedRipple(body, radius, stroke, strokePx, ripple);
    }

    private static Drawable frostedCardRipple(float radius, int topFill, int bottomFill,
                                                int stroke, int strokePx, int ripple) {
        GradientDrawable body = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{topFill, bottomFill});
        return roundedRipple(body, radius, stroke, strokePx, ripple);
    }

    private static final class FrostedChoiceCell extends CheckBoxCell {
        private final Theme.ResourcesProvider provider;
        private final int[] gradColors = new int[2];
        private final GradientDrawable cardFill = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, gradColors);
        private final GradientDrawable cardMask = new GradientDrawable();
        private final RippleDrawable cardRipple;
        private final Paint haloPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF haloRect = new RectF();
        private final float radius = cardRadius();
        private boolean master;
        private boolean destructive;
        private boolean boldApplied;
        private int haloColor;
        private boolean drawHalo;

        FrostedChoiceCell(Context context, Theme.ResourcesProvider provider) {
            super(context, CheckBoxCell.TYPE_CHECK_BOX_DEFAULT, provider);
            this.provider = provider;
            // Fix upstream CheckBoxSquare constructor ordering (it reads isAlert before assigning it).
            setSquareCheckBoxColor(Theme.key_dialogCheckboxSquareUnchecked,
                    Theme.key_dialogCheckboxSquareBackground,
                    Theme.key_dialogCheckboxSquareCheck);
            cardFill.setCornerRadius(radius);
            cardMask.setCornerRadius(radius);
            cardMask.setColor(Color.WHITE);
            int bg = opaqueDialogBg(provider);
            int selector = safeSelector(Theme.getColor(Theme.key_listSelector, provider), isDark(bg));
            cardRipple = new RippleDrawable(ColorStateList.valueOf(selector), cardFill, cardMask);
            setBackground(cardRipple);
            syncVisualState();
        }

        void setMaster(boolean value) {
            master = value;
            TextView tv = getTextView();
            if (tv != null && value) tv.setTypeface(AndroidUtilities.bold());
            syncVisualState();
        }

        void setDestructive(boolean value) {
            destructive = value;
            syncVisualState();
        }

        private void syncVisualState() {
            int dialogBg = opaqueDialogBg(provider);
            boolean dark = isDark(dialogBg);
            boolean checked = isChecked();
            int rawAccent = destructive
                    ? Theme.getColor(Theme.key_text_RedBold, provider)
                    : CustomUiConfig.getEffectiveAccent(Theme.getColor(Theme.key_featuredStickers_addButton, provider));
            if (checked) {
                gradColors[0] = ColorUtils.blendARGB(dialogBg, rawAccent, dark ? 0.22f : 0.13f);
                gradColors[1] = ColorUtils.blendARGB(dialogBg, rawAccent, dark ? 0.13f : 0.075f);
                int readableTint = CustomUiDrawHelper.readableText(rawAccent, gradColors[1]);
                cardFill.setColors(gradColors);
                cardFill.setStroke(Math.max(1, dp(1f)),
                        ColorUtils.setAlphaComponent(readableTint, dark ? 152 : 124));
                haloColor = ColorUtils.setAlphaComponent(rawAccent, dark ? 68 : 44);
                drawHalo = true;
            } else {
                float topAmt = master ? (dark ? 0.095f : 0.036f) : (dark ? 0.068f : 0.022f);
                float botAmt = master ? (dark ? 0.056f : 0.048f) : (dark ? 0.038f : 0.032f);
                int tintTarget = destructive ? rawAccent : (dark ? Color.WHITE : Color.BLACK);
                gradColors[0] = ColorUtils.blendARGB(dialogBg, tintTarget,
                        destructive ? (dark ? 0.10f : 0.055f) : topAmt);
                gradColors[1] = ColorUtils.blendARGB(dialogBg, tintTarget,
                        destructive ? (dark ? 0.055f : 0.03f) : botAmt);
                int strokeColor = destructive
                        ? ColorUtils.setAlphaComponent(rawAccent, dark ? 96 : 68)
                        : hairline(dark, master);
                cardFill.setColors(gradColors);
                cardFill.setStroke(Math.max(1, dp(master ? 0.9f : 0.75f)), strokeColor);
                drawHalo = false;
            }
            TextView tv = getTextView();
            if (tv != null && getBackground() == cardRipple) {
                int baseInk = destructive && checked
                        ? rawAccent
                        : Theme.getColor(Theme.key_dialogTextBlack, provider);
                setTextColor(CustomUiDrawHelper.readableText(baseInk, gradColors[1]));
                if (!master) {
                    if (checked) {
                        tv.setTypeface(AndroidUtilities.bold());
                        boldApplied = true;
                    } else if (boldApplied) {
                        tv.setTypeface(null);
                        boldApplied = false;
                    }
                }
            }
            invalidate();
        }

        @Override
        public void setChecked(boolean checked, boolean animated) {
            super.setChecked(checked, animated);
            syncVisualState();
        }

        @Override
        public void setText(CharSequence text, String value, boolean checked, boolean divider, boolean animated) {
            super.setText(text, value, checked, divider, animated);
            syncVisualState();
        }

        @Override
        public void setPressed(boolean pressed) {
            super.setPressed(pressed);
            CustomUiDrawHelper.applyPressBounce(this, pressed);
        }

        @Override
        protected void onDraw(Canvas canvas) {
            if (getBackground() != cardRipple) {
                super.onDraw(canvas);
            }
        }

        @Override
        protected void dispatchDraw(Canvas canvas) {
            if (drawHalo && getBackground() == cardRipple) {
                View box = getCheckBoxView();
                if (box != null && box.getWidth() > 0 && box.getHeight() > 0) {
                    float pad = dpf2(5f);
                    haloRect.set(box.getLeft() - pad, box.getTop() - pad,
                            box.getRight() + pad, box.getBottom() + pad);
                    haloPaint.setColor(haloColor);
                    float r = dpf2(8.5f);
                    canvas.drawRoundRect(haloRect, r, r, haloPaint);
                }
            }
            super.dispatchDraw(canvas);
        }
    }
}
