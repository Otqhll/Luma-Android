package org.telegram.ui.Components;

import static org.telegram.messenger.AndroidUtilities.dp;

import android.app.Activity;
import android.content.Context;
import android.os.Build;
import android.text.Layout;
import android.util.TypedValue;
import android.view.Gravity;
import android.widget.LinearLayout;
import android.widget.TextView;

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

        int textPrimary = Theme.getColor(Theme.key_dialogTextBlack);
        int surface = Theme.getColor(Theme.key_dialogBackground);
        int textSecondary = CustomUiDrawHelper.readableText(Theme.getColor(Theme.key_dialogTextGray3), surface);
        int accent = CustomUiDrawHelper.readableText(CustomUiConfig.getEffectiveAccent(
                Theme.getColor(Theme.key_featuredStickers_addButton)), surface);
        boolean lightMode = !Theme.isCurrentThemeDark();

        LinearLayout root = new LinearLayout(context);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setLayoutDirection(LocaleController.isRTL ? LinearLayout.LAYOUT_DIRECTION_RTL : LinearLayout.LAYOUT_DIRECTION_LTR);
        root.setPadding(dp(18), dp(12), dp(18), dp(18));

        TextView title = new TextView(context);
        title.setText(LocaleController.getString(R.string.ChatStyleMenuItem));
        title.setTextColor(textPrimary);
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 19);
        title.setTypeface(AndroidUtilities.bold());
        title.setGravity(LayoutHelper.getAbsoluteGravityStart());
        ModSheetAccessibility.bindTitle(title, this);
        root.addView(title, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 0, 0, 14));

        // Blur Slider
        TextView blurLabel = new TextView(context);
        blurLabel.setText(LocaleController.getString(R.string.MainBgBlur));
        blurLabel.setTextColor(textPrimary);
        blurLabel.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14.5f);

        blurValueText = new TextView(context);
        blurValueText.setText((ChatGlassStyle.getBlurStep() * 20) + "%");
        blurValueText.setTextColor(accent);
        blurValueText.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f);
        blurValueText.setTypeface(AndroidUtilities.bold());
        addCaption(root, blurLabel, blurValueText);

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
        blurSlider.setAccentColor(accent);
        blurSlider.setLightMode(lightMode);
        root.addView(blurSlider, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, 48, 0, 0, 0, 6));

        // Bubble Transparency Slider
        TextView bubbleLabel = new TextView(context);
        bubbleLabel.setText(LocaleController.getString(R.string.ChatStyleBubbleTransparency));
        bubbleLabel.setTextColor(textPrimary);
        bubbleLabel.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14.5f);

        bubbleValueText = new TextView(context);
        bubbleValueText.setText((ChatGlassStyle.getBubbleTransparencyStep() * 20) + "%");
        bubbleValueText.setTextColor(accent);
        bubbleValueText.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f);
        bubbleValueText.setTypeface(AndroidUtilities.bold());
        addCaption(root, bubbleLabel, bubbleValueText);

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
        bubbleSlider.setAccentColor(accent);
        bubbleSlider.setLightMode(lightMode);
        root.addView(bubbleSlider, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, 48, 0, 0, 0, 8));

        // Texture Strip (rendered over neutral theme gradient)
        TextView texLabel = new TextView(context);
        texLabel.setText(LocaleController.getString(R.string.MainBgStyleHeader));
        texLabel.setTextColor(textSecondary);
        texLabel.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f);
        texLabel.setGravity(LayoutHelper.getAbsoluteGravityStart());
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) texLabel.setAccessibilityHeading(true);
        root.addView(texLabel, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 0, 0, 8));

        picker = new GlassStylePicker(context, ChatGlassStyle.getStyle(), accent, surface, style -> {
            if (!canChangeStyle()) return;
            ChatGlassStyle.setStyle(style);
            if (this.onChanged != null) this.onChanged.run();
        });
        picker.renderSamples(null);
        root.addView(picker, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));

        NestedScrollView scroll = new NestedScrollView(context);
        scroll.setVerticalScrollBarEnabled(false);
        scroll.addView(root, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));
        // Scroll back to the controls first; only a pull past the top can dismiss the sheet.
        setCanDismissWithSwipe(false);
        setCustomView(scroll);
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
        int maxValue = (int) Math.ceil(Layout.getDesiredWidth("100%", value.getPaint())) + dp(8);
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
                value.getLayoutParams().width = stack ? LayoutHelper.MATCH_PARENT : LayoutHelper.WRAP_CONTENT;
                value.setGravity((stack ? LayoutHelper.getAbsoluteGravityStart() : LayoutHelper.getAbsoluteGravityEnd())
                        | Gravity.CENTER_VERTICAL);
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
        root.addView(row, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 0, 0, 6));
    }
}
