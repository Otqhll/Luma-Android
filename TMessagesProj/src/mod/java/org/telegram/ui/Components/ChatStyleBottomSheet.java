package org.telegram.ui.Components;

import static org.telegram.messenger.AndroidUtilities.dp;

import android.content.Context;
import android.util.TypedValue;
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

    public ChatStyleBottomSheet(Context context, Runnable onChanged) {
        super(context, false);
        this.onChanged = onChanged;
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
        title.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 19);
        title.setTypeface(AndroidUtilities.bold());
        root.addView(title, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 0, 0, 14));

        // Blur Slider
        LinearLayout blurHeader = new LinearLayout(context);
        blurHeader.setOrientation(LinearLayout.HORIZONTAL);
        TextView blurLabel = new TextView(context);
        blurLabel.setText(LocaleController.getString(R.string.MainBgBlur));
        blurLabel.setTextColor(textPrimary);
        blurLabel.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 14.5f);
        blurHeader.addView(blurLabel, new LinearLayout.LayoutParams(0, LayoutHelper.WRAP_CONTENT, 1f));

        blurValueText = new TextView(context);
        blurValueText.setText((ChatGlassStyle.getBlurStep() * 20) + "%");
        blurValueText.setTextColor(accent);
        blurValueText.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 14f);
        blurValueText.setTypeface(AndroidUtilities.bold());
        blurHeader.addView(blurValueText);
        root.addView(blurHeader, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 0, 0, 6));

        GlassBlurHelper.GlassSteppedSlider blurSlider = new GlassBlurHelper.GlassSteppedSlider(
                context, MainScreenBackground.MAX_STEP, ChatGlassStyle.getBlurStep(), step -> {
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
        LinearLayout bubbleHeader = new LinearLayout(context);
        bubbleHeader.setOrientation(LinearLayout.HORIZONTAL);
        TextView bubbleLabel = new TextView(context);
        bubbleLabel.setText(LocaleController.getString(R.string.ChatStyleBubbleTransparency));
        bubbleLabel.setTextColor(textPrimary);
        bubbleLabel.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 14.5f);
        bubbleHeader.addView(bubbleLabel, new LinearLayout.LayoutParams(0, LayoutHelper.WRAP_CONTENT, 1f));

        bubbleValueText = new TextView(context);
        bubbleValueText.setText((ChatGlassStyle.getBubbleTransparencyStep() * 20) + "%");
        bubbleValueText.setTextColor(accent);
        bubbleValueText.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 14f);
        bubbleValueText.setTypeface(AndroidUtilities.bold());
        bubbleHeader.addView(bubbleValueText);
        root.addView(bubbleHeader, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 0, 0, 6));

        GlassBlurHelper.GlassSteppedSlider bubbleSlider = new GlassBlurHelper.GlassSteppedSlider(
                context, MainScreenBackground.MAX_STEP, ChatGlassStyle.getBubbleTransparencyStep(), step -> {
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
        texLabel.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 13f);
        root.addView(texLabel, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 0, 0, 8));

        GlassStylePicker picker = new GlassStylePicker(context, ChatGlassStyle.getStyle(), accent, surface, style -> {
            ChatGlassStyle.setStyle(style);
            if (this.onChanged != null) this.onChanged.run();
        });
        picker.renderSamples(null);
        root.addView(picker, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));

        NestedScrollView scroll = new NestedScrollView(context);
        scroll.setVerticalScrollBarEnabled(false);
        scroll.addView(root, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));
        setCustomView(scroll);
    }
}
