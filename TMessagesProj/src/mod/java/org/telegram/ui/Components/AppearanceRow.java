package org.telegram.ui.Components;

import static org.telegram.messenger.AndroidUtilities.dp;
import static org.telegram.messenger.AndroidUtilities.dpf2;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.PorterDuff;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.core.graphics.ColorUtils;

import org.telegram.messenger.LocaleController;
import org.telegram.messenger.R;
import org.telegram.messenger.forkgram.CustomUiConfig;
import org.telegram.ui.ActionBar.Theme;

/** Settings shown in both the control center and the customization screen. */
public final class AppearanceRow extends FrameLayout {
    private final int titleRes;
    private final ImageView icon;
    private final TextView title;
    private final TextView detail;
    private final ImageView arrow;
    private final Switch toggle;
    private static final int ICON_WIDTH = 32, SWITCH_WIDTH = 37;
    private static final int ICON_GAP = 10, CONTROL_GAP = 8;
    private final Paint focusRing = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final GradientDrawable iconBg = new GradientDrawable();
    private final boolean rtl = LocaleController.isRTL;
    private final boolean interactive;
    private int lastSelectorColor;
    private boolean hasSelector;
    private int lastIconTint;
    private boolean hasIconTint;
    private int lastArrowTint;
    private boolean hasArrowTint;

    public AppearanceRow(Context context, int iconRes, int titleRes, Switch toggle, Runnable action) {
        super(context);
        this.titleRes = titleRes;
        this.toggle = toggle;
        this.interactive = action != null;
        setPadding(dp(12), dp(8), dp(12), dp(8));
        setMinimumHeight(dp(54));
        setFocusable(true);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) setDefaultFocusHighlightEnabled(false);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) setScreenReaderFocusable(true);
        focusRing.setStyle(Paint.Style.STROKE);
        focusRing.setStrokeWidth(dpf2(1.75f));
        if (action != null) setOnClickListener(v -> action.run());
        icon = new ImageView(context);
        icon.setImageResource(iconRes);
        icon.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
        icon.setPadding(dp(5), dp(5), dp(5), dp(5));
        addView(icon, LayoutHelper.createFrame(ICON_WIDTH, ICON_WIDTH, LayoutHelper.getAbsoluteGravityStart() | Gravity.CENTER_VERTICAL));

        LinearLayout column = new LinearLayout(context);
        column.setOrientation(LinearLayout.VERTICAL);
        title = new TextView(context);
        title.setGravity(LayoutHelper.getAbsoluteGravityStart());
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15.5f);
        title.setText(LocaleController.getString(titleRes));
        column.addView(title);
        detail = new TextView(context);
        detail.setGravity(LayoutHelper.getAbsoluteGravityStart());
        detail.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        detail.setVisibility(GONE);
        column.addView(detail, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 2, 0, 0));
        addView(column, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, Gravity.CENTER_VERTICAL));

        if (toggle == null) {
            arrow = new ImageView(context);
            arrow.setImageResource(R.drawable.msg_arrowright);
            if (rtl) arrow.setScaleX(-1);
            addView(arrow, LayoutHelper.createFrame(20, 20));
        } else {
            arrow = null;
            toggle.setColors(Theme.key_switchTrack, Theme.key_switchTrackChecked,
                    Theme.key_windowBackgroundWhite, Theme.key_windowBackgroundWhite);
            toggle.setClickable(false);
            toggle.setFocusable(false);
            toggle.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
            addView(toggle, LayoutHelper.createFrame(SWITCH_WIDTH, 20));
        }
    }

    @Override
    protected void onMeasure(int widthSpec, int heightSpec) {
        // At large font sizes, give the hint the whole row instead of squeezing it into
        // a few letters per line. Keep the action beside the first line of the title.
        int innerWidth = MeasureSpec.getSize(widthSpec) - getPaddingLeft() - getPaddingRight();
        // Use the same threshold for switches and links so icons line up within a card.
        int reserved = dp(ICON_WIDTH + ICON_GAP + SWITCH_WIDTH + CONTROL_GAP);
        boolean compact = MeasureSpec.getMode(widthSpec) != MeasureSpec.UNSPECIFIED
                && innerWidth - reserved < 7 * title.getTextSize();
        icon.getLayoutParams().width = compact ? 0 : dp(ICON_WIDTH);
        icon.setVisibility(compact ? GONE : VISIBLE);
        LayoutParams control = (LayoutParams) (toggle == null ? arrow : toggle).getLayoutParams();
        boolean besideTitle = compact && detail.getVisibility() == VISIBLE;
        control.gravity = LayoutHelper.getAbsoluteGravityEnd() | (besideTitle ? Gravity.TOP : Gravity.CENTER_VERTICAL);
        control.topMargin = besideTitle ? Math.max(0, (title.getLineHeight() - control.height) / 2) : 0;
        int start = compact ? 0 : dp(ICON_WIDTH + ICON_GAP);
        int end = control.width + dp(CONTROL_GAP);
        setInsets(title, start, end);
        setInsets(detail, start, compact ? 0 : end);
        super.onMeasure(widthSpec, heightSpec);
    }

    private void setInsets(TextView text, int start, int end) {
        // Telegram handles RTL itself, even when framework layout mirroring is disabled.
        MarginLayoutParams params = (MarginLayoutParams) text.getLayoutParams();
        params.leftMargin = rtl ? end : start;
        params.rightMargin = rtl ? start : end;
    }

    @Override
    public void setPressed(boolean pressed) {
        super.setPressed(pressed);
        if (interactive && icon.getVisibility() == VISIBLE) {
            CustomUiDrawHelper.applyPressBounce(icon, pressed);
        }
    }

    @Override
    protected void dispatchDraw(Canvas canvas) {
        super.dispatchDraw(canvas);
        if (!isFocused() || isInTouchMode() || getWidth() <= dp(6) || getHeight() <= dp(6)) return;
        float inset = dpf2(2.5f);
        focusRing.setColor(title.getCurrentTextColor());
        canvas.drawRoundRect(inset, inset, getWidth() - inset, getHeight() - inset,
                dpf2(12), dpf2(12), focusRing);
    }

    public String getSearchTitle() {
        CharSequence text = title.getText();
        return text == null ? "" : text.toString();
    }

    public int getSearchTitleRes() {
        return titleRes;
    }

    public void setDetail(CharSequence value) {
        if (TextUtils.equals(detail.getText(), value)) return;
        detail.setText(value);
        detail.setVisibility(TextUtils.isEmpty(value) ? GONE : VISIBLE);
    }

    public void refresh(int accent, int surface, int primary, int secondary) {
        if (interactive) {
            int selectorColor = Theme.getColor(Theme.key_listSelector);
            if (!hasSelector || lastSelectorColor != selectorColor) {
                hasSelector = true;
                lastSelectorColor = selectorColor;
                setBackground(Theme.createSelectorDrawable(selectorColor, Theme.RIPPLE_MASK_ALL));
            }
        } else if (getBackground() != null) {
            setBackground(null);
            hasSelector = false;
        }
        int style = CustomUiConfig.isCustomMode() ? CustomUiConfig.getSettingsIconStyle() : CustomUiConfig.SETTINGS_ICON_NATIVE;
        boolean dark = ColorUtils.calculateLuminance(surface | 0xFF000000) <= 0.18;
        int fill;
        if (style == CustomUiConfig.SETTINGS_ICON_NATIVE) {
            fill = surface;
            if (icon.getBackground() != null) icon.setBackground(null);
        } else {
            boolean soft = style == CustomUiConfig.SETTINGS_ICON_SOFT_TINT;
            fill = ColorUtils.blendARGB(surface, accent, soft ? (dark ? 0.14f : 0.10f) : (dark ? 0.18f : 0.16f));
            iconBg.setCornerRadius(dpf2(style == CustomUiConfig.SETTINGS_ICON_CIRCLE ? 16f : 10.5f));
            iconBg.setColor(fill);
            iconBg.setStroke(Math.max(1, dp(0.6f)),
                    ColorUtils.setAlphaComponent(accent, soft ? (dark ? 44 : 30) : (dark ? 68 : 48)));
            if (icon.getBackground() != iconBg) icon.setBackground(iconBg);
        }
        int iconTint = CustomUiDrawHelper.readableText(accent, fill);
        if (!hasIconTint || lastIconTint != iconTint) {
            hasIconTint = true;
            lastIconTint = iconTint;
            icon.setColorFilter(iconTint, PorterDuff.Mode.SRC_IN);
        }
        title.setTextColor(primary);
        detail.setTextColor(secondary);
        if (arrow != null && (!hasArrowTint || lastArrowTint != secondary)) {
            hasArrowTint = true;
            lastArrowTint = secondary;
            arrow.setColorFilter(secondary, PorterDuff.Mode.SRC_IN);
        }
        if (toggle != null) toggle.invalidate();
    }

    @Override
    public void onInitializeAccessibilityNodeInfo(AccessibilityNodeInfo info) {
        super.onInitializeAccessibilityNodeInfo(info);
        if (toggle != null) {
            info.setClassName("android.widget.Switch");
            info.setCheckable(true);
            info.setChecked(toggle.isChecked());
        }
    }
}
