package org.telegram.ui.Components;

import static org.telegram.messenger.AndroidUtilities.dp;

import android.app.Activity;
import android.content.Context;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.text.Layout;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.core.graphics.ColorUtils;
import androidx.core.widget.NestedScrollView;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.R;
import org.telegram.messenger.forkgram.ChatGlassStyle;
import org.telegram.messenger.forkgram.CustomUiConfig;
import org.telegram.messenger.forkgram.MainScreenBackground;
import org.telegram.ui.ActionBar.BottomSheet;
import org.telegram.ui.ActionBar.Theme;

/**
 * Native Telegram BottomSheet for chat wallpaper blur, texture overlay, and message bubble opacity.
 */
public class ChatStyleBottomSheet extends BottomSheet {

    private final Runnable onChanged;
    private final TextView blurValueText;
    private final TextView bubbleValueText;
    private final GlassBlurHelper.GlassSteppedSlider blurSlider;
    private final GlassBlurHelper.GlassSteppedSlider bubbleSlider;
    private final GlassStylePicker picker;

    public ChatStyleBottomSheet(Context context, Runnable onChanged) {
        super(context, false);
        this.onChanged = onChanged;
        DialogCapturePolicy.inherit(this, context);
        fixNavigationBar();

        boolean dark = Theme.isCurrentThemeDark();
        int dialogBg = Theme.getColor(Theme.key_dialogBackground);
        int cardSurface = dark
                ? ColorUtils.blendARGB(dialogBg, Color.WHITE, 0.048f)
                : ColorUtils.blendARGB(dialogBg, Theme.getColor(Theme.key_windowBackgroundGray), 0.68f);
        int textPrimary = Theme.getColor(Theme.key_dialogTextBlack);
        int textSecondary = CustomUiDrawHelper.readableText(Theme.getColor(Theme.key_dialogTextGray3), cardSurface);
        int rawAccent = CustomUiConfig.getEffectiveAccent(Theme.getColor(Theme.key_featuredStickers_addButton));
        int badgeFill = ColorUtils.blendARGB(cardSurface, rawAccent, dark ? 0.16f : 0.11f);
        int accent = CustomUiDrawHelper.readableText(rawAccent, cardSurface);
        int badgeInk = CustomUiDrawHelper.readableText(rawAccent, badgeFill);
        int badgeBorder = ColorUtils.setAlphaComponent(rawAccent, dark ? 60 : 40);
        boolean lightMode = !dark;
        boolean sheetDrawsHandle = CustomUiConfig.isCustomMode() && CustomUiConfig.isSheetDragHandle();

        LinearLayout root = new LinearLayout(context);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setLayoutDirection(LocaleController.isRTL ? LinearLayout.LAYOUT_DIRECTION_RTL : LinearLayout.LAYOUT_DIRECTION_LTR);
        root.setPadding(dp(16), dp(sheetDrawsHandle ? 6 : 2), dp(16), dp(18));

        if (!sheetDrawsHandle) {
            View grabber = new View(context);
            grabber.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            GradientDrawable pill = new GradientDrawable();
            pill.setCornerRadius(dp(2));
            pill.setColor(ColorUtils.setAlphaComponent(dark ? Color.WHITE : Color.BLACK, dark ? 72 : 42));
            grabber.setBackground(pill);
            root.addView(grabber, LayoutHelper.createLinear(36, 4, Gravity.CENTER_HORIZONTAL, 0, 4, 0, 8));
        }

        TextView title = new TextView(context);
        title.setText(LocaleController.getString(R.string.ChatStyleMenuItem));
        title.setTextColor(textPrimary);
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 19.5f);
        title.setTypeface(AndroidUtilities.bold());
        title.setGravity(LayoutHelper.getAbsoluteGravityStart());
        ModSheetAccessibility.bindTitle(title, this);
        root.addView(title, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 2, 0, 2, 12));

        // Sliders card
        LinearLayout slidersCard = card(context, cardSurface, dark);
        slidersCard.setPadding(dp(14), dp(12), dp(14), dp(10));

        TextView blurLabel = new TextView(context);
        blurLabel.setText(LocaleController.getString(R.string.MainBgBlur));
        blurLabel.setTextColor(textPrimary);
        blurLabel.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14.5f);

        blurValueText = createPercentBadge(context, ChatGlassStyle.getBlurStep() * 20, badgeFill, badgeInk, badgeBorder);
        addCaption(slidersCard, blurLabel, blurValueText);

        blurSlider = new GlassBlurHelper.GlassSteppedSlider(
                context, MainScreenBackground.MAX_STEP, ChatGlassStyle.getBlurStep(), step -> {
            if (!canChangeStyle()) return;
            blurValueText.setText((step * 20) + "%");
            ChatGlassStyle.setBlurStep(step);
            if (this.onChanged != null) {
                this.onChanged.run();
            }
        });
        blurSlider.setContentDescription(blurLabel.getText());
        blurSlider.setSurfaceColors(accent, cardSurface, textSecondary, lightMode);
        slidersCard.addView(blurSlider, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, 48, 0, 0, 0, 6));

        View divider = new View(context);
        divider.setBackgroundColor(ColorUtils.setAlphaComponent(dark ? Color.WHITE : Color.BLACK, dark ? 20 : 16));
        slidersCard.addView(divider, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, 1, 0, 2, 0, 12));

        TextView bubbleLabel = new TextView(context);
        bubbleLabel.setText(LocaleController.getString(R.string.ChatStyleBubbleTransparency));
        bubbleLabel.setTextColor(textPrimary);
        bubbleLabel.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14.5f);

        bubbleValueText = createPercentBadge(context, ChatGlassStyle.getBubbleTransparencyStep() * 20, badgeFill, badgeInk, badgeBorder);
        addCaption(slidersCard, bubbleLabel, bubbleValueText);

        bubbleSlider = new GlassBlurHelper.GlassSteppedSlider(
                context, MainScreenBackground.MAX_STEP, ChatGlassStyle.getBubbleTransparencyStep(), step -> {
            if (!canChangeStyle()) return;
            bubbleValueText.setText((step * 20) + "%");
            ChatGlassStyle.setBubbleTransparencyStep(step);
            if (this.onChanged != null) {
                this.onChanged.run();
            }
        });
        bubbleSlider.setContentDescription(bubbleLabel.getText());
        bubbleSlider.setSurfaceColors(accent, cardSurface, textSecondary, lightMode);
        slidersCard.addView(bubbleSlider, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, 48));

        root.addView(slidersCard, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 0, 0, 12));

        // Texture card
        LinearLayout textureCard = card(context, cardSurface, dark);
        textureCard.setPadding(dp(10), dp(12), dp(10), dp(10));

        TextView texLabel = new TextView(context);
        texLabel.setText(LocaleController.getString(R.string.MainBgStyleHeader));
        texLabel.setTextColor(textSecondary);
        texLabel.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f);
        texLabel.setTypeface(AndroidUtilities.bold());
        texLabel.setGravity(LayoutHelper.getAbsoluteGravityStart());
        texLabel.setPadding(dp(4), 0, dp(4), 0);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) texLabel.setAccessibilityHeading(true);
        textureCard.addView(texLabel, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 0, 0, 8));

        picker = new GlassStylePicker(context, ChatGlassStyle.getStyle(), accent, cardSurface, style -> {
            if (!canChangeStyle()) return;
            ChatGlassStyle.setStyle(style);
            if (this.onChanged != null) this.onChanged.run();
        });
        picker.renderSamples(null);
        textureCard.addView(picker, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));
        root.addView(textureCard, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));

        NestedScrollView scroll = new NestedScrollView(context);
        scroll.setVerticalScrollBarEnabled(false);
        scroll.addView(root, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));
        // Scroll back to the controls first; only a pull past the top can dismiss the sheet.
        setCanDismissWithSwipe(false);
        setCustomView(scroll);
    }

    private static LinearLayout card(Context context, int fill, boolean dark) {
        LinearLayout box = new LinearLayout(context);
        box.setOrientation(LinearLayout.VERTICAL);
        GradientDrawable bg = new GradientDrawable();
        bg.setCornerRadius(dp(18));
        bg.setColor(fill);
        bg.setStroke(Math.max(1, dp(0.75f)),
                ColorUtils.setAlphaComponent(dark ? Color.WHITE : Color.BLACK, dark ? 34 : 20));
        box.setBackground(bg);
        box.setClipToOutline(true);
        return box;
    }

    private static TextView createPercentBadge(Context context, int pct, int fill, int ink, int border) {
        TextView view = new TextView(context);
        view.setText(pct + "%");
        view.setTextColor(ink);
        view.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f);
        view.setTypeface(AndroidUtilities.bold());
        view.setGravity(Gravity.CENTER);
        view.setPadding(dp(8), dp(2), dp(8), dp(2));
        GradientDrawable bg = new GradientDrawable();
        bg.setCornerRadius(dp(8));
        bg.setColor(fill);
        bg.setStroke(Math.max(1, dp(0.6f)), border);
        view.setBackground(bg);
        return view;
    }

    private boolean canChangeStyle() {
        Activity owner = AndroidUtilities.findActivity(getContext());
        return isShowing() && !isDismissed() && picker.hasWindowFocus()
                && owner != null && !owner.isFinishing() && !owner.isDestroyed();
    }

    @Override
    public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        if (!hasFocus) {
            // A queued texture tap must not survive a quick switch away and back.
            blurSlider.cancelPendingInputEvents();
            bubbleSlider.cancelPendingInputEvents();
            picker.cancelPendingInputEvents();
        } else if (isShowing() && !isDismissed()) {
            // The controls update themselves before their callbacks. Restore the
            // actual values without writing or asking the host for another redraw.
            int blur = ChatGlassStyle.getBlurStep();
            int bubble = ChatGlassStyle.getBubbleTransparencyStep();
            blurSlider.setStep(blur, false);
            bubbleSlider.setStep(bubble, false);
            blurValueText.setText((blur * 20) + "%");
            bubbleValueText.setText((bubble * 20) + "%");
            picker.setSelectedStyle(ChatGlassStyle.getStyle(), false);
        }
    }

    private static void addCaption(LinearLayout root, TextView label, TextView value) {
        label.setGravity(LayoutHelper.getAbsoluteGravityStart() | Gravity.CENTER_VERTICAL);
        // Keep the track still when the percentage changes from one digit to three.
        int maxValue = (int) Math.ceil(Layout.getDesiredWidth("100%", value.getPaint())) + dp(18);
        value.setMinWidth(maxValue);
        LinearLayout row = new LinearLayout(root.getContext()) {
            @Override
            protected void onMeasure(int widthSpec, int heightSpec) {
                int width = MeasureSpec.getSize(widthSpec);
                boolean stack = MeasureSpec.getMode(widthSpec) != MeasureSpec.UNSPECIFIED
                        && width < Math.ceil(Layout.getDesiredWidth(label.getText(), label.getPaint())) + maxValue;
                setOrientation(stack ? VERTICAL : HORIZONTAL);
                LayoutParams params = (LayoutParams) label.getLayoutParams();
                params.width = stack ? LayoutHelper.MATCH_PARENT : 0;
                params.weight = stack ? 0f : 1f;
                value.getLayoutParams().width = LayoutHelper.WRAP_CONTENT;
                value.setGravity(Gravity.CENTER);
                super.onMeasure(widthSpec, heightSpec);
            }

            @Override
            protected void onLayout(boolean changed, int left, int top, int right, int bottom) {
                super.onLayout(changed, left, top, right, bottom);
                if (getOrientation() == HORIZONTAL && LocaleController.isRTL != (getLayoutDirection() == LAYOUT_DIRECTION_RTL)) {
                    label.offsetLeftAndRight(getWidth() - label.getLeft() - label.getRight());
                    value.offsetLeftAndRight(getWidth() - value.getLeft() - value.getRight());
                }
            }
        };
        row.setBaselineAligned(false);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.addView(label, new LinearLayout.LayoutParams(0, LayoutHelper.WRAP_CONTENT, 1f));
        row.addView(value, LayoutHelper.createLinear(LayoutHelper.WRAP_CONTENT, LayoutHelper.WRAP_CONTENT));
        root.addView(row, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 0, 0, 4));
    }
}
