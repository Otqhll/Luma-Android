package org.telegram.ui.Components;

import static org.telegram.messenger.AndroidUtilities.dp;

import android.app.Activity;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.text.Layout;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.core.graphics.ColorUtils;
import androidx.core.widget.NestedScrollView;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.R;
import org.telegram.messenger.Utilities;
import org.telegram.messenger.forkgram.ChatGlassStyle;
import org.telegram.messenger.forkgram.CustomUiConfig;
import org.telegram.messenger.forkgram.MainScreenBackground;
import org.telegram.ui.ActionBar.BottomSheet;
import org.telegram.ui.ActionBar.Theme;

import java.util.concurrent.atomic.AtomicInteger;

/**
 * Native Telegram BottomSheet for chat wallpaper blur, texture overlay, and message bubble opacity.
 */
public class ChatStyleBottomSheet extends BottomSheet {

    private final Runnable onChanged;
    private final BubblePreviewView previewView;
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
        root.addView(title, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 2, 0, 2, 10));

        // Live mini chat-bubble preview strip
        previewView = new BubblePreviewView(context, dark, rawAccent, cardSurface);
        previewView.updateState(ChatGlassStyle.getBlurStep(), ChatGlassStyle.getBubbleTransparencyStep(), ChatGlassStyle.getStyle());
        root.addView(previewView, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, 116, 0, 0, 0, 12));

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
            previewView.updateState(step, ChatGlassStyle.getBubbleTransparencyStep(), ChatGlassStyle.getStyle());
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
            previewView.updateState(ChatGlassStyle.getBlurStep(), step, ChatGlassStyle.getStyle());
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
            previewView.updateState(ChatGlassStyle.getBlurStep(), ChatGlassStyle.getBubbleTransparencyStep(), style);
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
            int style = ChatGlassStyle.getStyle();
            blurSlider.setStep(blur, false);
            bubbleSlider.setStep(bubble, false);
            blurValueText.setText((blur * 20) + "%");
            bubbleValueText.setText((bubble * 20) + "%");
            picker.setSelectedStyle(style, false);
            previewView.updateState(blur, bubble, style);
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

    /** Zero-allocation live preview of incoming & outgoing glass bubbles across blur, texture, and opacity. */
    private static final class BubblePreviewView extends View {
        private static final float[] BUBBLE_ALPHAS = {1.0f, 0.89f, 0.79f, 0.69f, 0.59f, 0.50f};

        private final boolean dark;
        private final int accent;
        private final int inBaseColor;
        private final int outBaseColor;
        private final int inLineColor;
        private final int outLineColor;
        private final int inTimeColor;
        private final int outTimeColor;
        private final int outCheckColor;
        private final int rxDotBaseColor;
        private final int rxBarColor;
        private final int borderColor;

        private final AtomicInteger renderToken = new AtomicInteger();
        private final Paint bitmapPaint = new Paint(Paint.FILTER_BITMAP_FLAG | Paint.DITHER_FLAG);
        private final Paint bgPaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.DITHER_FLAG);
        private final Paint orbPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint veilPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint shadowPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint bubblePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint sheenPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint rimPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint linePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint tickPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint rxHaloPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint rxDotPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint cardStrokePaint = new Paint(Paint.ANTI_ALIAS_FLAG);

        private final Rect srcRect = new Rect();
        private final RectF dstRect = new RectF();
        private final RectF inRect = new RectF();
        private final RectF outRect = new RectF();
        private final RectF rxRect = new RectF();
        private final RectF rxRimRect = new RectF();
        private final RectF tmpRect = new RectF();
        private final Path inPath = new Path();
        private final Path outPath = new Path();
        private final Path inRimPath = new Path();
        private final Path outRimPath = new Path();
        private final float[] inRadii = new float[8];
        private final float[] outRadii = new float[8];
        private final float[] tmpRimRadii = new float[8];
        private float inRimStroke;
        private float outRimStroke;
        private float rxRimStroke;
        private final Matrix shaderMatrix = new Matrix();
        private final LinearGradient sheenShader = new LinearGradient(
                0f, 0f, 0f, 0.62f,
                new int[]{0x48FFFFFF, 0x16FFFFFF, 0x00FFFFFF},
                new float[]{0f, 0.45f, 1f},
                Shader.TileMode.CLAMP);

        private LinearGradient fallbackBg;
        private RadialGradient orb1;
        private RadialGradient orb2;
        private Bitmap baseBitmap;
        private Bitmap renderedBitmap;
        private int renderedBlur = -1;
        private int renderedStyle = -1;
        private int renderW;
        private int renderH;

        private int blurStep;
        private int bubbleStep;
        private int style = MainScreenBackground.STYLE_NORMAL;

        BubblePreviewView(Context context, boolean dark, int rawAccent, int cardSurface) {
            super(context);
            this.dark = dark;
            this.accent = rawAccent | 0xFF000000;
            this.borderColor = ColorUtils.setAlphaComponent(dark ? Color.WHITE : Color.BLACK, dark ? 34 : 20);

            int rawIn = Theme.getColor(Theme.key_chat_inBubble);
            int rawOut = Theme.getColor(Theme.key_chat_outBubble);
            int fallbackIn = dark ? 0xFF1F2A3B : 0xFFFFFFFF;
            int fallbackOut = dark
                    ? ColorUtils.blendARGB(0xFF1F2A3B, this.accent, 0.42f)
                    : ColorUtils.blendARGB(0xFFFFFFFF, this.accent, 0.24f);
            this.inBaseColor = Color.alpha(rawIn) < 24 ? fallbackIn : (rawIn | 0xFF000000);
            int resolvedOut = Color.alpha(rawOut) < 24 ? fallbackOut : (rawOut | 0xFF000000);
            if (ColorUtils.calculateContrast(resolvedOut, this.inBaseColor) < 1.18) {
                resolvedOut = ColorUtils.blendARGB(resolvedOut, this.accent, dark ? 0.34f : 0.22f);
            }
            this.outBaseColor = resolvedOut;

            int inInk = Theme.getColor(Theme.key_chat_messageTextIn);
            int outInk = Theme.getColor(Theme.key_chat_messageTextOut);
            this.inLineColor = CustomUiDrawHelper.readableText(inInk == 0 ? (dark ? Color.WHITE : 0xFF162130) : inInk, inBaseColor);
            this.outLineColor = CustomUiDrawHelper.readableText(outInk == 0 ? (dark ? Color.WHITE : 0xFF162130) : outInk, outBaseColor);
            int inTime = Theme.getColor(Theme.key_chat_inTimeText);
            int outTime = Theme.getColor(Theme.key_chat_outTimeText);
            this.inTimeColor = ColorUtils.setAlphaComponent(inTime == 0 ? inLineColor : (inTime | 0xFF000000), dark ? 156 : 140);
            this.outTimeColor = ColorUtils.setAlphaComponent(outTime == 0 ? outLineColor : (outTime | 0xFF000000), dark ? 168 : 148);
            int outCheck = Theme.getColor(Theme.key_chat_outSentCheck);
            this.outCheckColor = outCheck == 0 ? outLineColor : (outCheck | 0xFF000000);
            int rxSurface = dark
                    ? ColorUtils.blendARGB(inBaseColor, Color.WHITE, 0.08f)
                    : ColorUtils.blendARGB(Color.WHITE, inBaseColor, 0.30f);
            this.rxDotBaseColor = CustomUiDrawHelper.ensureContrast(this.accent, rxSurface, 2.8);
            this.rxBarColor = ColorUtils.setAlphaComponent(inLineColor, dark ? 168 : 148);

            setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
            GradientDrawable outline = new GradientDrawable();
            outline.setCornerRadius(dp(18));
            outline.setColor(cardSurface);
            setBackground(outline);
            setClipToOutline(true);

            rimPaint.setStyle(Paint.Style.STROKE);
            cardStrokePaint.setStyle(Paint.Style.STROKE);
            cardStrokePaint.setColor(borderColor);
            tickPaint.setStyle(Paint.Style.STROKE);
            tickPaint.setStrokeCap(Paint.Cap.ROUND);
            tickPaint.setStrokeJoin(Paint.Join.ROUND);
            tickPaint.setStrokeWidth(AndroidUtilities.dpf2(1.25f));
            shadowPaint.setColor(dark ? 0x36000000 : 0x1A000000);
        }

        void updateState(int blur, int bubble, int nextStyle) {
            int safeBlur = MainScreenBackground.clampStep(blur);
            int safeBubble = MainScreenBackground.clampStep(bubble);
            int safeStyle = Math.max(MainScreenBackground.STYLE_NORMAL, Math.min(MainScreenBackground.STYLE_LIQUID, nextStyle));
            boolean needBackdrop = safeBlur != blurStep || safeStyle != style;
            blurStep = safeBlur;
            bubbleStep = safeBubble;
            style = safeStyle;
            if (needBackdrop && renderW > 0 && renderH > 0) {
                scheduleBackdropRender();
            }
            invalidate();
        }

        @Override
        protected void onSizeChanged(int w, int h, int oldw, int oldh) {
            super.onSizeChanged(w, h, oldw, oldh);
            if (w <= 0 || h <= 0) return;

            fallbackBg = new LinearGradient(0f, 0f, w, h,
                    dark ? new int[]{0xFF131E30, 0xFF203654, 0xFF2B4A6F, 0xFF141D2C}
                            : new int[]{0xFFD7E7FA, 0xFFACCBF0, 0xFFC7DCF5, 0xFFE5EFFA},
                    new float[]{0f, 0.36f, 0.68f, 1f}, Shader.TileMode.CLAMP);
            orb1 = new RadialGradient(w * 0.78f, h * 0.24f, Math.max(w, h) * 0.56f,
                    new int[]{ColorUtils.setAlphaComponent(accent, dark ? 118 : 96),
                            ColorUtils.setAlphaComponent(accent, dark ? 44 : 30), 0x00000000},
                    new float[]{0f, 0.48f, 1f}, Shader.TileMode.CLAMP);
            int warm = CustomUiDrawHelper.shiftHue(accent, 42f);
            orb2 = new RadialGradient(w * 0.20f, h * 0.84f, Math.max(w, h) * 0.52f,
                    new int[]{ColorUtils.setAlphaComponent(warm, dark ? 86 : 74), 0x00000000},
                    new float[]{0f, 1f}, Shader.TileMode.CLAMP);

            float padH = dp(14);
            float bubbleH = dp(37);
            float inW = Math.min(w * 0.60f, Math.max(dp(122), w - padH * 2f - dp(44)));
            float outW = Math.min(w * 0.54f, Math.max(dp(112), w - padH * 2f - dp(58)));
            boolean rtl = LocaleController.isRTL;
            float inLeft = rtl ? (w - padH - inW) : padH;
            float outLeft = rtl ? padH : (w - padH - outW);
            float inTop = dp(12);
            float outTop = h - dp(12) - bubbleH;
            inRect.set(inLeft, inTop, inLeft + inW, inTop + bubbleH);
            outRect.set(outLeft, outTop, outLeft + outW, outTop + bubbleH);

            float maxR = bubbleH * 0.46f;
            float r = CustomUiConfig.isCustomMode()
                    ? Math.min(maxR, Math.max(dp(7), CustomUiConfig.scaleRadiusPx(CustomUiConfig.getBubbleRadiusDp()) * 0.82f))
                    : Math.min(maxR, AndroidUtilities.dpf2(14.5f));
            float tailR = Math.min(r * 0.42f, AndroidUtilities.dpf2(5f));
            setBubbleRadii(inRadii, r, tailR, rtl ? 2 : 3);
            setBubbleRadii(outRadii, r, tailR, rtl ? 3 : 2);
            inRimStroke = Math.max(1f, AndroidUtilities.dpf2(0.75f));
            outRimStroke = Math.max(1f, AndroidUtilities.dpf2(0.9f));
            setBubblePath(inPath, inRect, inRadii, 0f);
            setBubblePath(inRimPath, inRect, inRadii, inRimStroke * 0.5f);
            setBubblePath(outPath, outRect, outRadii, 0f);
            setBubblePath(outRimPath, outRect, outRadii, outRimStroke * 0.5f);

            float rxW = dp(34);
            float rxH = dp(16);
            float rxLeft = rtl ? (inRect.right - dp(12) - rxW) : (inRect.left + dp(12));
            float rxTop = inRect.bottom - AndroidUtilities.dpf2(5.5f);
            rxRect.set(rxLeft, rxTop, rxLeft + rxW, rxTop + rxH);
            rxRimStroke = Math.max(1f, AndroidUtilities.dpf2(0.75f));
            float rxHalf = rxRimStroke * 0.5f;
            rxRimRect.set(rxRect.left + rxHalf, rxRect.top + rxHalf, rxRect.right - rxHalf, rxRect.bottom - rxHalf);

            float scale = Math.min(1f, 300f / Math.max(1, w));
            renderW = Math.max(96, Math.round(w * scale));
            renderH = Math.max(48, Math.round(h * scale));
            if (isAttachedToWindow()) {
                scheduleBackdropRender();
            }
        }

        private static void setBubbleRadii(float[] radii, float r, float tailR, int tailCorner) {
            for (int c = 0; c < 4; c++) {
                float cr = c == tailCorner ? tailR : r;
                radii[c * 2] = cr;
                radii[c * 2 + 1] = cr;
            }
        }

        private void setBubblePath(Path dst, RectF rect, float[] baseRadii, float inset) {
            if (inset <= 0f) {
                dst.rewind();
                dst.addRoundRect(rect, baseRadii, Path.Direction.CW);
                return;
            }
            tmpRect.set(rect);
            tmpRect.inset(inset, inset);
            for (int i = 0; i < 8; i++) {
                tmpRimRadii[i] = Math.max(0f, baseRadii[i] - inset);
            }
            dst.rewind();
            dst.addRoundRect(tmpRect, tmpRimRadii, Path.Direction.CW);
        }

        @Override
        protected void onAttachedToWindow() {
            super.onAttachedToWindow();
            if (renderW > 0 && renderH > 0 && (renderedBitmap == null || renderedBlur != blurStep || renderedStyle != style)) {
                scheduleBackdropRender();
            }
        }

        @Override
        protected void onDetachedFromWindow() {
            renderToken.incrementAndGet();
            if (renderedBitmap != null && renderedBitmap != baseBitmap && !renderedBitmap.isRecycled()) {
                renderedBitmap.recycle();
            }
            renderedBitmap = null;
            // Let GC reclaim baseBitmap safely in case globalQueue is still reading cachedBase.
            baseBitmap = null;
            renderedBlur = -1;
            renderedStyle = -1;
            super.onDetachedFromWindow();
        }

        private void scheduleBackdropRender() {
            final int token = renderToken.incrementAndGet();
            final int targetW = renderW;
            final int targetH = renderH;
            final int targetBlur = blurStep;
            final int targetStyle = style;
            final int wpSource = MainScreenBackground.getSource();
            final Bitmap cachedBase = baseBitmap != null && !baseBitmap.isRecycled()
                    && baseBitmap.getWidth() == targetW && baseBitmap.getHeight() == targetH
                    ? baseBitmap : null;

            Utilities.globalQueue.postRunnable(() -> {
                if (renderToken.get() != token) return;
                Bitmap nextBase = cachedBase;
                boolean createdBase = false;
                try {
                    if (nextBase == null) {
                        Bitmap raw = wpSource != MainScreenBackground.SOURCE_NONE
                                ? MainScreenBackground.loadBaseBitmap(wpSource, false, targetW, targetH)
                                : null;
                        if (raw == null || raw.isRecycled()) {
                            raw = MainScreenBackground.createNeutralStyleSampleBitmap(targetW, targetH);
                        }
                        if (raw.getWidth() == targetW && raw.getHeight() == targetH && raw.isMutable()) {
                            nextBase = raw;
                        } else {
                            nextBase = MainScreenBackground.renderWallpaperBase(raw, targetW, targetH, 0,
                                    MainScreenBackground.STYLE_NORMAL, false);
                            if (raw != nextBase && !raw.isRecycled()) raw.recycle();
                        }
                        createdBase = true;
                    }
                    if (renderToken.get() != token || nextBase == null || nextBase.isRecycled()) {
                        if (createdBase && nextBase != null && !nextBase.isRecycled()) nextBase.recycle();
                        return;
                    }
                    Bitmap nextRendered = (targetBlur == 0 && targetStyle == MainScreenBackground.STYLE_NORMAL)
                            ? nextBase
                            : MainScreenBackground.renderWallpaperBase(nextBase, targetW, targetH, targetBlur, targetStyle, false);
                    final Bitmap finalBase = nextBase;
                    final boolean finalCreatedBase = createdBase;
                    final Bitmap finalRendered = nextRendered != null ? nextRendered : nextBase;
                    AndroidUtilities.runOnUIThread(() -> {
                        if (renderToken.get() != token) {
                            if (finalRendered != finalBase && !finalRendered.isRecycled()) finalRendered.recycle();
                            if (finalCreatedBase && !finalBase.isRecycled()) finalBase.recycle();
                            return;
                        }
                        if (renderedBitmap != null && renderedBitmap != baseBitmap
                                && renderedBitmap != finalRendered && !renderedBitmap.isRecycled()) {
                            renderedBitmap.recycle();
                        }
                        baseBitmap = finalBase;
                        renderedBitmap = finalRendered;
                        renderedBlur = targetBlur;
                        renderedStyle = targetStyle;
                        invalidate();
                    });
                } catch (Throwable ignored) {
                    if (createdBase && nextBase != null && !nextBase.isRecycled()) {
                        nextBase.recycle();
                    }
                }
            });
        }

        @Override
        protected void onDraw(@NonNull Canvas canvas) {
            int w = getWidth();
            int h = getHeight();
            if (w <= 0 || h <= 0) return;

            if (renderedBitmap != null && !renderedBitmap.isRecycled()) {
                int bw = renderedBitmap.getWidth();
                int bh = renderedBitmap.getHeight();
                srcRect.set(0, 0, bw, bh);
                dstRect.set(0f, 0f, w, h);
                canvas.drawBitmap(renderedBitmap, srcRect, dstRect, bitmapPaint);
            } else if (fallbackBg != null) {
                bgPaint.setShader(fallbackBg);
                canvas.drawRect(0f, 0f, w, h, bgPaint);
                if (orb1 != null) {
                    orbPaint.setShader(orb1);
                    canvas.drawRect(0f, 0f, w, h, orbPaint);
                }
                if (orb2 != null) {
                    orbPaint.setShader(orb2);
                    canvas.drawRect(0f, 0f, w, h, orbPaint);
                }
            }

            // Instant material sheen + live blur frost veil while worker renders updated pixels.
            MainScreenBackground.drawGlassMaterialOverlay(canvas, w, h, style);
            float blurFrac = blurStep / (float) MainScreenBackground.MAX_STEP;
            boolean pendingBlur = renderedBitmap == null || renderedBlur != blurStep;
            int veilAlpha = Math.round((pendingBlur ? 42f : 12f) * blurFrac + (dark ? 18f : 10f));
            veilPaint.setColor(ColorUtils.setAlphaComponent(dark ? 0xFF0E1624 : 0xFFEAF2FC, Math.min(120, veilAlpha)));
            canvas.drawRect(0f, 0f, w, h, veilPaint);

            float inAlpha = resolvePreviewBubbleAlpha(false);
            float outAlpha = resolvePreviewBubbleAlpha(true);
            float frostMist = blurFrac * (dark ? 0.11f : 0.14f) + (style == MainScreenBackground.STYLE_LIQUID ? 0.05f : 0f);
            int styleTint = style == MainScreenBackground.STYLE_LIGHT ? 0xFFFFF3DC
                    : (style == MainScreenBackground.STYLE_LIQUID ? ColorUtils.blendARGB(Color.WHITE, accent, 0.35f) : Color.WHITE);

            drawGlassBubble(canvas, inRect, inPath, inRimPath, inRimStroke,
                    ColorUtils.blendARGB(inBaseColor, styleTint, frostMist * 0.85f),
                    inAlpha, false, blurFrac);
            drawReactionPill(canvas, inAlpha, styleTint, blurFrac);
            drawGlassBubble(canvas, outRect, outPath, outRimPath, outRimStroke,
                    ColorUtils.blendARGB(outBaseColor, styleTint, frostMist),
                    outAlpha, true, blurFrac);

            float stroke = Math.max(1f, AndroidUtilities.dpf2(0.75f));
            float half = stroke * 0.5f;
            cardStrokePaint.setStrokeWidth(stroke);
            tmpRect.set(half, half, w - half, h - half);
            float cardR = Math.max(0f, dp(18) - half);
            canvas.drawRoundRect(tmpRect, cardR, cardR, cardStrokePaint);
        }

        private float resolvePreviewBubbleAlpha(boolean isOut) {
            float base = BUBBLE_ALPHAS[Math.max(0, Math.min(BUBBLE_ALPHAS.length - 1, bubbleStep))];
            if (!CustomUiConfig.isCustomMode()) return base;
            int customPct = isOut ? CustomUiConfig.getBubbleOutgoingAlphaPct() : CustomUiConfig.getBubbleIncomingAlphaPct();
            return Math.max(0.32f, Math.min(1f, base * (customPct / 100f)));
        }

        private void drawGlassBubble(Canvas canvas, RectF rect, Path path, Path rimPath, float rimStroke,
                                     int fillColor, float alphaFactor, boolean isOut, float blurFrac) {
            int save = canvas.save();
            canvas.translate(0f, AndroidUtilities.dpf2(1.25f));
            canvas.drawPath(path, shadowPaint);
            canvas.restoreToCount(save);

            bubblePaint.setColor(ColorUtils.setAlphaComponent(fillColor, Math.round(255 * alphaFactor)));
            canvas.drawPath(path, bubblePaint);

            shaderMatrix.setScale(rect.width(), rect.height());
            shaderMatrix.postTranslate(rect.left, rect.top);
            sheenShader.setLocalMatrix(shaderMatrix);
            sheenPaint.setShader(sheenShader);
            sheenPaint.setColor(Color.WHITE);
            int sheenAlpha = Math.round((dark ? 115f : 148f) + blurFrac * 42f
                    + (style == MainScreenBackground.STYLE_LIGHT || style == MainScreenBackground.STYLE_LIQUID ? 28f : 0f));
            sheenPaint.setAlpha(Math.min(220, sheenAlpha));
            canvas.drawPath(path, sheenPaint);

            rimPaint.setStrokeWidth(rimStroke);
            boolean accentedRim = isOut && (CustomUiConfig.isBubbleGlassRim() || style == MainScreenBackground.STYLE_LIQUID);
            int rimBase = accentedRim ? ColorUtils.blendARGB(Color.WHITE, accent, 0.40f) : Color.WHITE;
            int rimAlpha = Math.round((dark ? 68f : 92f) + blurFrac * 34f
                    + (style != MainScreenBackground.STYLE_NORMAL ? 24f : 0f));
            rimPaint.setColor(ColorUtils.setAlphaComponent(rimBase, Math.min(168, rimAlpha)));
            canvas.drawPath(rimPath, rimPaint);

            // Language-neutral skeleton message bars + timestamp/checks
            boolean rtl = LocaleController.isRTL;
            float barH = dp(4);
            float barR = barH * 0.5f;
            float padX = dp(12);
            float startX = rtl ? rect.right - padX : rect.left + padX;
            float topBarY = rect.top + AndroidUtilities.dpf2(10.5f);
            float botBarY = topBarY + AndroidUtilities.dpf2(8.5f);
            float w1 = rect.width() * (isOut ? 0.62f : 0.70f);
            float w2 = rect.width() * (isOut ? 0.36f : 0.44f);
            linePaint.setColor(ColorUtils.setAlphaComponent(isOut ? outLineColor : inLineColor, dark ? 156 : 138));
            setDirectionalRect(tmpRect, startX, topBarY, w1, barH, rtl);
            canvas.drawRoundRect(tmpRect, barR, barR, linePaint);
            setDirectionalRect(tmpRect, startX, botBarY, w2, barH, rtl);
            canvas.drawRoundRect(tmpRect, barR, barR, linePaint);

            float timeW = dp(isOut ? 14 : 18);
            float timeH = dp(3);
            float endX = rtl ? rect.left + padX : rect.right - padX;
            float timeOffset = isOut ? dp(15) : 0f;
            linePaint.setColor(isOut ? outTimeColor : inTimeColor);
            setDirectionalRect(tmpRect, rtl ? endX + timeOffset : endX - timeOffset, botBarY + dp(1), timeW, timeH, !rtl);
            canvas.drawRoundRect(tmpRect, timeH * 0.5f, timeH * 0.5f, linePaint);

            if (isOut) {
                float cx = rtl ? endX + dp(0.6f) : endX - dp(10);
                float cy = botBarY + dp(3.2f);
                tickPaint.setColor(outCheckColor);
                drawCheckMark(canvas, cx, cy);
                drawCheckMark(canvas, cx + dp(3.8f), cy);
            }
        }

        private void drawReactionPill(Canvas canvas, float inAlpha, int styleTint, float blurFrac) {
            if (rxRect.width() <= 0f || rxRect.height() <= 0f) return;
            float rxR = rxRect.height() * 0.5f;
            float shadowDy = AndroidUtilities.dpf2(1.0f);
            tmpRect.set(rxRect.left, rxRect.top + shadowDy, rxRect.right, rxRect.bottom + shadowDy);
            canvas.drawRoundRect(tmpRect, rxR, rxR, shadowPaint);

            int baseFill = dark
                    ? ColorUtils.blendARGB(inBaseColor, Color.WHITE, 0.08f)
                    : ColorUtils.blendARGB(Color.WHITE, inBaseColor, 0.30f);
            float mist = Math.min(0.45f, blurFrac * (dark ? 0.14f : 0.18f)
                    + (style == MainScreenBackground.STYLE_LIQUID ? 0.08f : 0f));
            int frostedFill = ColorUtils.blendARGB(baseFill, styleTint, mist);
            float pillAlpha = Math.min(0.96f, inAlpha * 0.72f + 0.28f);
            bubblePaint.setColor(ColorUtils.setAlphaComponent(frostedFill, Math.round(255f * pillAlpha)));
            canvas.drawRoundRect(rxRect, rxR, rxR, bubblePaint);

            shaderMatrix.setScale(rxRect.width(), rxRect.height());
            shaderMatrix.postTranslate(rxRect.left, rxRect.top);
            sheenShader.setLocalMatrix(shaderMatrix);
            sheenPaint.setShader(sheenShader);
            sheenPaint.setColor(Color.WHITE);
            sheenPaint.setAlpha(Math.min(210, Math.round((dark ? 110f : 142f) + blurFrac * 36f)));
            canvas.drawRoundRect(rxRect, rxR, rxR, sheenPaint);

            boolean accented = CustomUiConfig.isBubbleGlassRim() || style == MainScreenBackground.STYLE_LIQUID;
            int rimBase = accented ? ColorUtils.blendARGB(Color.WHITE, accent, 0.38f) : Color.WHITE;
            int rimAlpha = Math.min(185, Math.round((dark ? 82f : 108f) + blurFrac * 32f
                    + (style != MainScreenBackground.STYLE_NORMAL ? 22f : 0f)));
            rimPaint.setStrokeWidth(rxRimStroke);
            rimPaint.setColor(ColorUtils.setAlphaComponent(rimBase, rimAlpha));
            float innerR = Math.max(0f, rxR - rxRimStroke * 0.5f);
            canvas.drawRoundRect(rxRimRect, innerR, innerR, rimPaint);

            boolean rtl = LocaleController.isRTL;
            float cy = rxRect.centerY();
            float dotCx = rtl ? rxRect.right - dp(10) : rxRect.left + dp(10);
            rxHaloPaint.setColor(ColorUtils.setAlphaComponent(rxDotBaseColor, dark ? 72 : 52));
            canvas.drawCircle(dotCx, cy, AndroidUtilities.dpf2(4.9f), rxHaloPaint);
            rxDotPaint.setColor(rxDotBaseColor);
            canvas.drawCircle(dotCx, cy, AndroidUtilities.dpf2(2.9f), rxDotPaint);

            float barW = AndroidUtilities.dpf2(10.5f);
            float barH = AndroidUtilities.dpf2(3.2f);
            float barAnchor = rtl ? rxRect.right - AndroidUtilities.dpf2(16.2f) : rxRect.left + AndroidUtilities.dpf2(16.2f);
            linePaint.setColor(rxBarColor);
            setDirectionalRect(tmpRect, barAnchor, cy - barH * 0.5f, barW, barH, rtl);
            canvas.drawRoundRect(tmpRect, barH * 0.5f, barH * 0.5f, linePaint);
        }

        private static void setDirectionalRect(RectF out, float anchorX, float top, float width, float height, boolean fromRight) {
            if (fromRight) out.set(anchorX - width, top, anchorX, top + height);
            else out.set(anchorX, top, anchorX + width, top + height);
        }

        private void drawCheckMark(Canvas canvas, float x, float y) {
            float dx1 = AndroidUtilities.dpf2(2.2f);
            float dy1 = AndroidUtilities.dpf2(2.1f);
            float dx2 = AndroidUtilities.dpf2(5.6f);
            float dy2 = AndroidUtilities.dpf2(-2.2f);
            canvas.drawLine(x, y, x + dx1, y + dy1, tickPaint);
            canvas.drawLine(x + dx1, y + dy1, x + dx2, y + dy2, tickPaint);
        }
    }
}
