package org.telegram.ui;

import static org.telegram.messenger.AndroidUtilities.dp;
import static org.telegram.messenger.AndroidUtilities.dpf2;
import static org.telegram.messenger.LocaleController.getString;

import android.animation.ValueAnimator;
import android.app.Activity;
import android.content.Context;
import android.content.DialogInterface;
import android.content.res.Configuration;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorFilter;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.PorterDuff;
import android.graphics.RadialGradient;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.InsetDrawable;
import android.graphics.drawable.LayerDrawable;
import android.os.Build;
import android.text.Editable;
import android.text.InputType;
import android.text.Layout;
import android.text.Spannable;
import android.text.style.BackgroundColorSpan;
import android.text.style.ForegroundColorSpan;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.ViewConfiguration;
import android.view.View;
import android.view.ViewParent;
import android.view.WindowManager;
import android.view.accessibility.AccessibilityNodeInfo;
import android.view.animation.DecelerateInterpolator;
import android.view.inputmethod.EditorInfo;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.graphics.ColorUtils;

import org.telegram.lumamotion.LumaMotion;
import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.R;
import org.telegram.messenger.utils.TextWatcherImpl;
import org.telegram.ui.ActionBar.AlertDialog;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Components.CustomUiDrawHelper;
import org.telegram.ui.Components.DialogCapturePolicy;
import org.telegram.ui.Components.LayoutHelper;

/** A single local reading session, reached only through the existing MessageTools eligibility checks. */
final class MessageReader {
    private static final DecelerateInterpolator FOCUS_DECEL = new DecelerateInterpolator(2f);

    private final ChatActivity host;
    private final String text;
    private final TextView body;
    private int availableWidth, availableHeight;
    private final ReaderMatches matches = new ReaderMatches();
    private final BackgroundColorSpan highlight;
    private final ForegroundColorSpan ink;
    private final int dialogBg;
    private final int accentColor;
    private final int idleIconColor;
    private final int progressTrackColor;
    private final int counterActiveFill;
    private final int counterActiveStroke;
    private final int counterActiveText;
    private final int counterEmptyFill;
    private final int counterEmptyStroke;
    private final int counterEmptyText;
    private final int counterStrokePx;
    private final boolean darkSurface;
    private final int[] windowLocation = new int[2];
    private EditText query;
    private ImageView searchIcon;
    private SearchPillDrawable searchPill;
    private GradientDrawable counterBg;
    private TextView counter;
    private FrameLayout navigation;
    private ActionIconButton clear, previous, next;
    private ValueAnimator focusAnimator;
    private ValueAnimator counterAnimator;
    private float focusFraction;
    private float counterState;
    private float counterFromState;
    private float counterToState;
    private boolean counterStateInitialized;
    private boolean counterVeryShort;
    private AlertDialog dialog;
    private int sizeSp = 26;
    private int beforeSearch = -1;
    private int pendingAnchor = -1;
    private boolean scrollQueued;
    private boolean centerPending;
    private int enterKey;
    private int enterDevice;
    private long enterDownTime;
    private int enterModifiers;

    MessageReader(ChatActivity host, String text) {
        this.host = host;
        this.text = text;
        dialogBg = host.getThemedColor(Theme.key_dialogBackground);
        darkSurface = ColorUtils.calculateLuminance(ColorUtils.setAlphaComponent(dialogBg, 255)) < 0.45;
        int rawAccent = host.getThemedColor(Theme.key_dialogButton);
        accentColor = CustomUiDrawHelper.readableText(rawAccent, dialogBg);
        idleIconColor = CustomUiDrawHelper.readableText(host.getThemedColor(Theme.key_dialogSearchHint), dialogBg);
        progressTrackColor = ColorUtils.setAlphaComponent(darkSurface ? Color.WHITE : Color.BLACK, darkSurface ? 28 : 18);
        int solidDialogBg = ColorUtils.setAlphaComponent(dialogBg, 255);
        counterActiveFill = ColorUtils.setAlphaComponent(accentColor, darkSurface ? 56 : 34);
        counterActiveStroke = ColorUtils.setAlphaComponent(accentColor, darkSurface ? 112 : 82);
        counterActiveText = CustomUiDrawHelper.readableText(
                accentColor, ColorUtils.compositeColors(counterActiveFill, solidDialogBg));
        counterEmptyFill = ColorUtils.setAlphaComponent(darkSurface ? Color.WHITE : Color.BLACK, darkSurface ? 24 : 14);
        counterEmptyStroke = ColorUtils.setAlphaComponent(darkSurface ? Color.WHITE : Color.BLACK, darkSurface ? 40 : 24);
        counterEmptyText = CustomUiDrawHelper.readableText(
                host.getThemedColor(Theme.key_dialogTextGray),
                ColorUtils.compositeColors(counterEmptyFill, solidDialogBg));
        counterStrokePx = Math.max(1, dp(0.6f));

        int selection = resolveHighlightFill(rawAccent, accentColor, dialogBg, darkSurface);
        int textInk = resolveHighlightInk(selection, host.getThemedColor(Theme.key_dialogTextBlack));
        highlight = new BackgroundColorSpan(selection);
        ink = new ForegroundColorSpan(textInk);

        body = new TextView(host.getParentActivity());
        body.setTextColor(host.getThemedColor(Theme.key_dialogTextBlack));
        body.setText(text, TextView.BufferType.SPANNABLE);
        body.setSaveEnabled(false);
        body.setTextSize(TypedValue.COMPLEX_UNIT_SP, sizeSp);
    }

    private static int resolveHighlightFill(int rawAccent, int readableAccent, int bg, boolean dark) {
        int baseBg = ColorUtils.setAlphaComponent(bg, 255);
        int solidAccent = ColorUtils.setAlphaComponent(dark ? readableAccent : rawAccent, 255);
        float blend = dark ? 0.54f : 0.28f;
        int fill = ColorUtils.blendARGB(baseBg, solidAccent, blend);
        if (ColorUtils.calculateContrast(fill, baseBg) < (dark ? 1.8 : 1.25)) {
            fill = ColorUtils.blendARGB(baseBg, ColorUtils.setAlphaComponent(readableAccent, 255), dark ? 0.78f : 0.45f);
        }
        return fill;
    }

    private static int resolveHighlightInk(int fill, int bodyInk) {
        int solidFill = ColorUtils.setAlphaComponent(fill, 255);
        int solidBody = ColorUtils.setAlphaComponent(bodyInk, 255);
        if (ColorUtils.calculateContrast(solidBody, solidFill) >= 5.0) return solidBody;
        return CustomUiDrawHelper.contrastText(solidFill);
    }

    void show() {
        LinearLayout search = searchBar(body.getContext());
        AlertDialog.Builder builder = new AlertDialog.Builder(host.getParentActivity(), host.getResourceProvider())
                .setTopView(search)
                .setView(body)
                .setNeutralButton("A−", (d, i) -> resize(-2))
                .setNegativeButton(getString(R.string.Close), (d, i) -> d.dismiss())
                .setPositiveButton("A+", (d, i) -> resize(2));
        // A fixed header keeps the controls reachable when the message scrolls.
        builder.setTopViewAspectRatio(-1);
        // Keep the 16dp gap above a standalone custom view inside the search header,
        // so it can disappear if the user later shrinks the same window.
        builder.setItems(new String[0], null);
        dialog = builder.create();
        dialog.setDismissDialogByButtons(false);
        dialog.setOnKeyListener((d, key, event) -> shortcut(key, event));
        DialogCapturePolicy.inherit(dialog, host.getParentActivity());
        if (host.showDialog(dialog) == null) return;
        ModActionKeys.enableButtons(dialog);
        dialog.setFocusable(true);
        ScrollView scroll = viewport();
        if (scroll != null) {
            scroll.setOnTouchListener(new PinchZoom());
            scroll.setOnScrollChangeListener((v, x, y, oldX, oldY) -> search.invalidate());
            View.OnLayoutChangeListener reflow = (v, l, t, r, b, ll, tt, rr, bb) -> search.invalidate();
            scroll.addOnLayoutChangeListener(reflow);
            body.addOnLayoutChangeListener(reflow);
        }
        View buttons = dialog.getButtonsLayout();
        if (buttons != null && body.getResources().getConfiguration().screenHeightDp < 260) {
            buttons.setPadding(dp(8), 0, dp(8), 0);
        }
        if (dialog.getWindow() != null) {
            dialog.getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE
                    | WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN);
        }
        View smaller = dialog.getButton(DialogInterface.BUTTON_NEUTRAL);
        if (smaller != null) smaller.setContentDescription(getString(R.string.ModFontSmaller));
        View larger = dialog.getButton(DialogInterface.BUTTON_POSITIVE);
        if (larger != null) larger.setContentDescription(getString(R.string.ModFontLarger));
    }

    private boolean shortcut(int key, KeyEvent event) {
        boolean find = key == KeyEvent.KEYCODE_F && event.hasModifiers(KeyEvent.META_CTRL_ON);
        boolean repeat = key == KeyEvent.KEYCODE_F3 && (event.hasNoModifiers() || event.hasModifiers(KeyEvent.META_SHIFT_ON));
        if (!find && !repeat) return false;
        if (event.getAction() == KeyEvent.ACTION_DOWN && !event.isCanceled() && event.getRepeatCount() == 0
                && dialog.isShowing() && !dialog.isDismissed() && !host.isFinished && !host.isPaused()) {
            enterKey = KeyEvent.KEYCODE_UNKNOWN;
            if (find || matches.count() == 0) {
                query.requestFocus();
                query.selectAll();
            } else {
                navigate(!event.isShiftPressed());
            }
        }
        return true;
    }

    private LinearLayout searchBar(Context context) {
        LinearLayout input = new LinearLayout(context);
        searchPill = new SearchPillDrawable(
                host.getThemedColor(Theme.key_dialogSearchBackground),
                dialogBg,
                accentColor,
                darkSurface);
        LinearLayout bar = new LinearLayout(context) {
            private final Paint strip = new Paint(Paint.ANTI_ALIAS_FLAG);
            private final Paint fillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
            private final Paint tipGlowPaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.DITHER_FLAG);
            private final Paint tipCorePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
            private final Matrix fillMatrix = new Matrix();
            private final Matrix tipMatrix = new Matrix();
            private final int solidAccent = ColorUtils.setAlphaComponent(accentColor, 255);
            private final int tipAccent = ColorUtils.blendARGB(solidAccent, Color.WHITE, darkSurface ? 0.42f : 0.24f);
            private final int tipCoreColor = ColorUtils.blendARGB(solidAccent, Color.WHITE, darkSurface ? 0.68f : 0.44f);
            private final LinearGradient fillShader = new LinearGradient(
                    0f, 0f, 1f, 0f,
                    new int[]{ColorUtils.setAlphaComponent(solidAccent, darkSurface ? 218 : 228), solidAccent, tipAccent},
                    new float[]{0f, 0.72f, 1f}, Shader.TileMode.CLAMP);
            private final RadialGradient tipGlowShader = new RadialGradient(
                    0f, 0f, 1f,
                    new int[]{
                            ColorUtils.setAlphaComponent(tipAccent, darkSurface ? 168 : 124),
                            ColorUtils.setAlphaComponent(solidAccent, darkSurface ? 68 : 44),
                            0x00000000
                    },
                    new float[]{0f, 0.44f, 1f}, Shader.TileMode.CLAMP);

            {
                fillPaint.setShader(fillShader);
                tipGlowPaint.setShader(tipGlowShader);
                tipCorePaint.setColor(tipCoreColor);
            }

            @Override
            public void onDrawForeground(Canvas canvas) {
                super.onDrawForeground(canvas);
                ScrollView scroll = viewport();
                if (scroll == null || scroll.getChildCount() == 0) return;
                int visible = scroll.getHeight() - scroll.getPaddingTop() - scroll.getPaddingBottom();
                int range = scroll.getChildAt(0).getHeight() - visible;
                if (range <= 0 || visible <= 0) return;
                float inset = dp(12);
                float width = getWidth() - 2f * inset;
                if (width <= 0f) return;
                float fraction = Math.max(0f, Math.min(1f, (float) scroll.getScrollY() / range));
                float barH = dpf2(2.5f);
                float r = barH * 0.5f;
                float bottomGap = counterVeryShort ? dpf2(1f) : dpf2(3.5f);
                float top = getHeight() - barH - bottomGap;
                float cy = top + r;
                strip.setColor(progressTrackColor);
                canvas.drawRoundRect(inset, top, inset + width, top + barH, r, r, strip);
                float amount = fraction * width;
                if (amount <= 0.05f) return;
                boolean rtl = LocaleController.isRTL;
                float fillW = Math.max(barH, amount);
                float left = rtl ? inset + width - fillW : inset;

                fillMatrix.setScale(fillW, 1f);
                if (rtl) {
                    fillMatrix.postRotate(180f, fillW * 0.5f, 0f);
                }
                fillMatrix.postTranslate(left, 0f);
                fillShader.setLocalMatrix(fillMatrix);
                canvas.drawRoundRect(left, top, left + fillW, top + barH, r, r, fillPaint);

                float fadeIn = Math.min(1f, amount / dpf2(6f));
                float endSoften = fraction >= 0.995f ? 0.80f : 1f;
                float glowStrength = fadeIn * endSoften;
                float tipX = rtl ? left + r : left + fillW - r;
                float glowRx = dpf2(counterVeryShort ? 9.5f : 11.8f);
                float glowRy = Math.min(getHeight() - cy, dpf2(counterVeryShort ? 2.25f : 4.75f));
                if (glowRy > 0.5f && glowStrength > 0.01f) {
                    tipMatrix.setScale(glowRx, glowRy);
                    tipMatrix.postTranslate(tipX, cy);
                    tipGlowShader.setLocalMatrix(tipMatrix);
                    tipGlowPaint.setAlpha(Math.round(255f * glowStrength));
                    canvas.drawOval(tipX - glowRx, cy - glowRy, tipX + glowRx, cy + glowRy, tipGlowPaint);
                }
                float coreR = counterVeryShort ? r : r * 1.22f;
                tipCorePaint.setAlpha(Math.round((darkSurface ? 235f : 210f) * fadeIn));
                canvas.drawCircle(tipX, cy, coreR, tipCorePaint);
            }

            @Override
            protected void onDetachedFromWindow() {
                if (focusAnimator != null && focusAnimator.isRunning()) focusAnimator.cancel();
                if (counterAnimator != null && counterAnimator.isRunning()) counterAnimator.cancel();
                if (previous != null) previous.cancelFocusAnimation();
                if (next != null) next.cancelFocusAnimation();
                super.onDetachedFromWindow();
            }

            @Override
            protected void onConfigurationChanged(Configuration configuration) {
                // TextView discards its Layout on a configuration change.
                preserveLocation();
                super.onConfigurationChanged(configuration);
            }

            @Override
            protected void onMeasure(int widthSpec, int heightSpec) {
                // AlertDialog measures the top view including its own shadow padding.
                if (getParent() instanceof View frame) {
                    int width = MeasureSpec.getSize(widthSpec) - frame.getPaddingLeft() - frame.getPaddingRight();
                    widthSpec = MeasureSpec.makeMeasureSpec(Math.max(0, width), MeasureSpec.EXACTLY);
                }
                adjustViewport(this, input, MeasureSpec.getSize(widthSpec), MeasureSpec.getSize(heightSpec));
                super.onMeasure(widthSpec, heightSpec);
            }
        };
        bar.setWillNotDraw(false);
        bar.setClipChildren(false);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setLayoutDirection(LocaleController.isRTL ? View.LAYOUT_DIRECTION_RTL : View.LAYOUT_DIRECTION_LTR);
        bar.setFocusableInTouchMode(true);
        bar.requestFocus();
        input.setGravity(Gravity.CENTER_VERTICAL);
        input.setBackground(searchPill);
        LinearLayout.LayoutParams inputLp = LayoutHelper.createLinear(0, LayoutHelper.WRAP_CONTENT, 1f);
        inputLp.setMarginStart(dp(10));
        inputLp.setMarginEnd(dp(6));
        bar.addView(input, inputLp);

        searchIcon = new ImageView(context);
        searchIcon.setImageResource(R.drawable.msg_search);
        searchIcon.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
        searchIcon.setColorFilter(idleIconColor, PorterDuff.Mode.SRC_IN);
        searchIcon.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        LinearLayout.LayoutParams iconLp = LayoutHelper.createLinear(18, 18);
        iconLp.setMarginStart(dp(12));
        iconLp.setMarginEnd(dp(2));
        input.addView(searchIcon, iconLp);

        query = new EditText(context) {
            @Override public void onWindowFocusChanged(boolean hasWindowFocus) {
                super.onWindowFocusChanged(hasWindowFocus);
                if (!hasWindowFocus) enterKey = KeyEvent.KEYCODE_UNKNOWN;
            }
        };
        query.setHint(getString(R.string.ModReaderFind));
        query.setTextColor(host.getThemedColor(Theme.key_dialogSearchText));
        query.setHintTextColor(idleIconColor);
        query.setSingleLine(true);
        query.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        query.setMinHeight(dp(48));
        query.setBackground(null);
        query.setPaddingRelative(dp(8), dp(4), dp(4), dp(4));
        query.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        query.setSaveEnabled(false);
        int options = EditorInfo.IME_ACTION_SEARCH | EditorInfo.IME_FLAG_NO_FULLSCREEN | EditorInfo.IME_FLAG_NO_EXTRACT_UI;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            options |= EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING;
            query.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO);
        }
        query.setImeOptions(options);
        input.addView(query, LayoutHelper.createLinear(0, LayoutHelper.WRAP_CONTENT, 1f));
        clear = iconButton(input, R.drawable.msg_close, R.string.ModReaderClear, false, v -> {
            CustomUiDrawHelper.performHaptic(v, false);
            query.setText("");
        });
        ModActionKeys.bind(clear);
        clear.setVisibility(View.GONE);
        navigation = new FrameLayout(context);
        navigation.setClipChildren(false);
        LinearLayout.LayoutParams navLp = LayoutHelper.createLinear(96, 48);
        navLp.setMarginEnd(dp(8));
        bar.addView(navigation, navLp);
        LinearLayout arrows = new LinearLayout(context);
        arrows.setClipChildren(false);
        navigation.addView(arrows);
        previous = iconButton(arrows, R.drawable.caption_arrow_up, R.string.ModReaderPrevious, true, v -> {
            CustomUiDrawHelper.performHaptic(v, false);
            navigate(false);
        });
        next = iconButton(arrows, R.drawable.caption_arrow_down, R.string.ModReaderNext, true, v -> {
            CustomUiDrawHelper.performHaptic(v, false);
            navigate(true);
        });
        edgeAction(previous, false, R.string.ModReaderFirst);
        edgeAction(next, true, R.string.ModReaderLast);

        counterBg = new GradientDrawable();
        counterBg.setCornerRadius(dp(8));
        counter = new TextView(context);
        counter.setMaxLines(1);
        counter.setIncludeFontPadding(false);
        counter.setTextDirection(View.TEXT_DIRECTION_LTR);
        counter.setTypeface(AndroidUtilities.bold());
        counter.setFontFeatureSettings("tnum");
        counter.setGravity(Gravity.CENTER);
        counter.setPadding(dp(7), dp(1.5f), dp(7), dp(1.5f));
        counter.setBackground(counterBg);
        counter.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        FrameLayout.LayoutParams counterLp = new FrameLayout.LayoutParams(
                LayoutHelper.WRAP_CONTENT, LayoutHelper.WRAP_CONTENT, Gravity.TOP | Gravity.CENTER_HORIZONTAL);
        navigation.addView(counter, counterLp);
        navigation.setVisibility(View.GONE);
        setNavigationEnabled(false);
        query.addTextChangedListener(new TextWatcherImpl() {
            @Override public void afterTextChanged(Editable s) { search(s); }
        });
        // A hardware Shift+Enter would otherwise insert a newline, and older platforms
        // do not forward numpad Enter to the editor action listener.
        query.setOnFocusChangeListener((v, focused) -> {
            if (!focused) enterKey = KeyEvent.KEYCODE_UNKNOWN;
            animateFocus(focused);
        });
        query.setOnKeyListener((v, key, event) -> enter(event));
        query.setOnEditorActionListener((v, action, event) -> {
            if (event != null) return enter(event);
            if (action != EditorInfo.IME_ACTION_SEARCH && action != EditorInfo.IME_ACTION_DONE) return false;
            enterKey = KeyEvent.KEYCODE_UNKNOWN;
            AndroidUtilities.hideKeyboard(query);
            if (matches.count() > 0) reveal(matches.start(), true);
            return true;
        });
        return bar;
    }

    private void animateFocus(boolean focused) {
        float target = focused ? 1f : 0f;
        if (focusAnimator != null && focusAnimator.isRunning()) focusAnimator.cancel();
        if (!LumaMotion.canAnimateInteraction() || !query.isAttachedToWindow()) {
            applyFocusFraction(target);
            return;
        }
        if (focusAnimator == null) {
            focusAnimator = new ValueAnimator();
            focusAnimator.setDuration(170L);
            focusAnimator.setInterpolator(LumaMotion.transition(FOCUS_DECEL, true));
            focusAnimator.addUpdateListener(anim -> applyFocusFraction((float) anim.getAnimatedValue()));
        }
        focusAnimator.setFloatValues(focusFraction, target);
        focusAnimator.start();
    }

    private void applyFocusFraction(float fraction) {
        focusFraction = Math.max(0f, Math.min(1f, fraction));
        if (searchPill != null) searchPill.setFocus(focusFraction);
        if (searchIcon != null) {
            int tint = ColorUtils.blendARGB(idleIconColor, accentColor, focusFraction);
            searchIcon.setColorFilter(tint, PorterDuff.Mode.SRC_IN);
        }
    }

    /** Frosted pill surface with crisp hairline rim and smooth accent focus ring, zero draw allocations. */
    private static final class SearchPillDrawable extends Drawable {
        private final Paint fillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint sheenPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint strokePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint haloPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF pillRect = new RectF();
        private final RectF haloRect = new RectF();
        private final Matrix sheenMatrix = new Matrix();
        private final LinearGradient sheenShader;
        private final int idleFill;
        private final int focusedFill;
        private final int idleBorder;
        private final int focusedBorder;
        private final int haloColor;
        private final float idleStrokePx;
        private final float focusedStrokePx;
        private final float haloStrokePx;
        private final boolean dark;
        private float focus;
        private boolean bottomInset;

        SearchPillDrawable(int searchBg, int dialogBg, int accent, boolean dark) {
            this.dark = dark;
            int baseSearch = ColorUtils.compositeColors(searchBg, ColorUtils.setAlphaComponent(dialogBg, 255));
            idleFill = dark
                    ? ColorUtils.blendARGB(baseSearch, Color.WHITE, 0.055f)
                    : ColorUtils.blendARGB(baseSearch, Color.WHITE, 0.36f);
            focusedFill = dark
                    ? ColorUtils.blendARGB(baseSearch, Color.WHITE, 0.095f)
                    : ColorUtils.blendARGB(baseSearch, Color.WHITE, 0.62f);
            idleBorder = ColorUtils.setAlphaComponent(dark ? Color.WHITE : Color.BLACK, dark ? 34 : 24);
            focusedBorder = ColorUtils.setAlphaComponent(accent, dark ? 196 : 168);
            haloColor = ColorUtils.setAlphaComponent(accent, dark ? 52 : 34);
            idleStrokePx = Math.max(1f, dpf2(0.75f));
            focusedStrokePx = Math.max(1.5f, dpf2(1.3f));
            haloStrokePx = dpf2(2.6f);
            strokePaint.setStyle(Paint.Style.STROKE);
            haloPaint.setStyle(Paint.Style.STROKE);
            haloPaint.setStrokeWidth(haloStrokePx);
            sheenShader = new LinearGradient(
                    0f, 0f, 0f, 0.45f,
                    dark ? new int[]{0x18FFFFFF, 0x05FFFFFF, 0x00FFFFFF}
                            : new int[]{0x42FFFFFF, 0x10FFFFFF, 0x00FFFFFF},
                    new float[]{0f, 0.55f, 1f}, Shader.TileMode.CLAMP);
            sheenPaint.setShader(sheenShader);
        }

        void setFocus(float fraction) {
            if (Math.abs(focus - fraction) < 0.002f) return;
            focus = fraction;
            invalidateSelf();
        }

        void setBottomInset(boolean veryShort) {
            if (bottomInset == veryShort) return;
            bottomInset = veryShort;
            invalidateSelf();
        }

        @Override
        public void draw(@NonNull Canvas canvas) {
            Rect b = getBounds();
            if (b.isEmpty()) return;
            float strokeW = idleStrokePx + (focusedStrokePx - idleStrokePx) * focus;
            float outerPad = dpf2(2.4f);
            float bottomPad = bottomInset ? dp(4) : outerPad;
            pillRect.set(b.left + outerPad, b.top + outerPad, b.right - outerPad, b.bottom - bottomPad);
            if (pillRect.width() <= 0f || pillRect.height() <= 0f) return;
            float rad = Math.min(dp(18), pillRect.height() * 0.5f);

            if (focus > 0.01f) {
                haloRect.set(pillRect);
                float expand = haloStrokePx * 0.35f;
                haloRect.inset(-expand, -expand);
                haloPaint.setColor(haloColor);
                haloPaint.setAlpha(Math.round(Color.alpha(haloColor) * focus));
                canvas.drawRoundRect(haloRect, rad + expand, rad + expand, haloPaint);
            }

            fillPaint.setColor(ColorUtils.blendARGB(idleFill, focusedFill, focus));
            canvas.drawRoundRect(pillRect, rad, rad, fillPaint);

            sheenMatrix.setScale(1f, pillRect.height());
            sheenMatrix.postTranslate(0f, pillRect.top);
            sheenShader.setLocalMatrix(sheenMatrix);
            sheenPaint.setAlpha(dark ? 220 : 255);
            canvas.drawRoundRect(pillRect, rad, rad, sheenPaint);

            float inset = strokeW * 0.5f;
            strokePaint.setStrokeWidth(strokeW);
            strokePaint.setColor(ColorUtils.blendARGB(idleBorder, focusedBorder, focus));
            canvas.drawRoundRect(
                    pillRect.left + inset, pillRect.top + inset,
                    pillRect.right - inset, pillRect.bottom - inset,
                    Math.max(0f, rad - inset), Math.max(0f, rad - inset), strokePaint);
        }

        @Override public void setAlpha(int alpha) {}
        @Override public void setColorFilter(@Nullable ColorFilter colorFilter) {}
        @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
    }

    /** Inset chip surface with unclipped internal accent focus ring and zero draw allocations. */
    private static final class NavChipDrawable extends Drawable {
        private final Paint fillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint rimPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint haloPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF chipRect = new RectF();
        private final RectF ringRect = new RectF();
        private final int idleFill;
        private final int focusedFill;
        private final int idleBorder;
        private final int focusedBorder;
        private final int haloColor;
        private final float idleStrokePx;
        private final float focusedStrokePx;
        private final float haloStrokePx;
        private final float sideInsetPx;
        private final float topInsetPx;
        private float bottomInsetPx;
        private float focus;

        NavChipDrawable(int accent, boolean dark) {
            idleFill = ColorUtils.setAlphaComponent(dark ? Color.WHITE : Color.BLACK, dark ? 20 : 12);
            focusedFill = ColorUtils.blendARGB(
                    idleFill, ColorUtils.setAlphaComponent(accent, dark ? 68 : 42), 0.72f);
            idleBorder = ColorUtils.setAlphaComponent(dark ? Color.WHITE : Color.BLACK, dark ? 34 : 22);
            focusedBorder = ColorUtils.setAlphaComponent(accent, dark ? 230 : 205);
            haloColor = ColorUtils.setAlphaComponent(accent, dark ? 64 : 42);
            idleStrokePx = Math.max(1f, dpf2(0.65f));
            focusedStrokePx = Math.max(1.5f, dpf2(1.5f));
            haloStrokePx = dpf2(2.6f);
            sideInsetPx = dpf2(2.5f);
            topInsetPx = dpf2(19.5f);
            bottomInsetPx = dp(3);
            rimPaint.setStyle(Paint.Style.STROKE);
            haloPaint.setStyle(Paint.Style.STROKE);
            haloPaint.setStrokeWidth(haloStrokePx);
        }

        void setFocus(float fraction) {
            float clamped = Math.max(0f, Math.min(1f, fraction));
            if (Math.abs(focus - clamped) < 0.002f) return;
            focus = clamped;
            invalidateSelf();
        }

        void setBottomInset(int bottomPx) {
            if (Math.abs(bottomInsetPx - bottomPx) < 0.5f) return;
            bottomInsetPx = bottomPx;
            invalidateSelf();
        }

        @Override
        public void draw(@NonNull Canvas canvas) {
            Rect b = getBounds();
            if (b.isEmpty()) return;
            chipRect.set(b.left + sideInsetPx, b.top + topInsetPx, b.right - sideInsetPx, b.bottom - bottomInsetPx);
            if (chipRect.width() <= 0f || chipRect.height() <= 0f) return;
            float rad = Math.min(dp(10), chipRect.height() * 0.5f);

            fillPaint.setColor(ColorUtils.blendARGB(idleFill, focusedFill, focus));
            canvas.drawRoundRect(chipRect, rad, rad, fillPaint);

            if (focus > 0.01f) {
                // Keep both soft halo and crisp focus ring strictly inside chipRect so nothing clips against SearchPillDrawable.
                float haloInset = haloStrokePx * 0.5f + dpf2(0.4f);
                ringRect.set(chipRect);
                ringRect.inset(haloInset, haloInset);
                haloPaint.setColor(haloColor);
                haloPaint.setAlpha(Math.round(Color.alpha(haloColor) * focus));
                float hr = Math.max(0f, rad - haloInset);
                canvas.drawRoundRect(ringRect, hr, hr, haloPaint);
            }

            float strokeW = idleStrokePx + (focusedStrokePx - idleStrokePx) * focus;
            float inset = strokeW * 0.5f;
            ringRect.set(chipRect);
            ringRect.inset(inset, inset);
            rimPaint.setStrokeWidth(strokeW);
            rimPaint.setColor(ColorUtils.blendARGB(idleBorder, focusedBorder, focus));
            float rr = Math.max(0f, rad - inset);
            canvas.drawRoundRect(ringRect, rr, rr, rimPaint);
        }

        @Override public void setAlpha(int alpha) {}
        @Override public void setColorFilter(@Nullable ColorFilter colorFilter) {}
        @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
    }

    /** Tactile reader toolbar button with press bounce and animated unclipped focus ring. */
    private static final class ActionIconButton extends ImageButton {
        private NavChipDrawable chipDrawable;
        private LayerDrawable chipLayers;
        private ValueAnimator chipFocusAnim;
        private float chipFocus;

        ActionIconButton(Context context) {
            super(context);
        }

        void attachChipChrome(NavChipDrawable chip, LayerDrawable layers) {
            this.chipDrawable = chip;
            this.chipLayers = layers;
            setBackground(layers);
            updateBottomInset(false);
        }

        void updateBottomInset(boolean veryShort) {
            int bottomPx = veryShort ? dp(5) : dp(3);
            if (chipDrawable != null) chipDrawable.setBottomInset(bottomPx);
            if (chipLayers != null) {
                chipLayers.setLayerInset(1, Math.round(dpf2(2.5f)), Math.round(dpf2(19.5f)),
                        Math.round(dpf2(2.5f)), bottomPx);
            }
            setPadding(0, dp(19), 0, bottomPx);
        }

        void cancelFocusAnimation() {
            if (chipFocusAnim != null && chipFocusAnim.isRunning()) chipFocusAnim.cancel();
        }

        private void applyChipFocus(float value) {
            chipFocus = Math.max(0f, Math.min(1f, value));
            if (chipDrawable != null) chipDrawable.setFocus(chipFocus);
        }

        @Override
        protected void onFocusChanged(boolean gainFocus, int direction, @Nullable Rect previouslyFocusedRect) {
            super.onFocusChanged(gainFocus, direction, previouslyFocusedRect);
            if (chipDrawable == null) return;
            float target = gainFocus && isEnabled() ? 1f : 0f;
            cancelFocusAnimation();
            if (!LumaMotion.canAnimateInteraction() || !isAttachedToWindow()) {
                applyChipFocus(target);
                return;
            }
            if (chipFocusAnim == null) {
                chipFocusAnim = new ValueAnimator();
                chipFocusAnim.setDuration(160L);
                chipFocusAnim.addUpdateListener(anim -> applyChipFocus((float) anim.getAnimatedValue()));
            }
            chipFocusAnim.setInterpolator(LumaMotion.transition(FOCUS_DECEL, gainFocus));
            chipFocusAnim.setFloatValues(chipFocus, target);
            chipFocusAnim.start();
        }

        @Override
        public void setEnabled(boolean enabled) {
            super.setEnabled(enabled);
            if (!enabled && chipFocus > 0f) {
                cancelFocusAnimation();
                applyChipFocus(0f);
            }
        }

        @Override
        protected void onDetachedFromWindow() {
            cancelFocusAnimation();
            super.onDetachedFromWindow();
        }

        @Override
        public void setPressed(boolean pressed) {
            super.setPressed(pressed);
            CustomUiDrawHelper.applyPressBounce(this, isEnabled() && pressed);
        }
    }

    // Telegram measures the search header before the scrolling text. Capture a text
    // offset here, while it still belongs to the old line wrapping, not a pixel scroll.
    private void adjustViewport(LinearLayout bar, View input, int width, int height) {
        if (width <= 0 || height <= 0 || width == availableWidth && height == availableHeight) return;
        preserveLocation();
        int oldHeight = availableHeight;
        availableWidth = width;
        availableHeight = height;
        // The clear button and two 48dp targets can leave no editable pixels
        // in a narrow split pane. Stack navigation only if a line still fits.
        boolean stack = width < dp(224) && height >= dp(224);
        boolean moved = stack != (bar.getOrientation() == LinearLayout.VERTICAL);
        if (moved) {
            bar.setOrientation(stack ? LinearLayout.VERTICAL : LinearLayout.HORIZONTAL);
            LinearLayout.LayoutParams field = (LinearLayout.LayoutParams) input.getLayoutParams();
            field.width = stack ? LayoutHelper.MATCH_PARENT : 0;
            field.weight = stack ? 0f : 1f;
            field.setMarginEnd(stack ? dp(10) : dp(6));
            ((LinearLayout.LayoutParams) navigation.getLayoutParams()).gravity = stack ? Gravity.CENTER_HORIZONTAL : -1;
        }
        if (searchIcon != null) {
            boolean showIcon = width >= dp(260);
            searchIcon.setVisibility(showIcon ? View.VISIBLE : View.GONE);
            query.setPaddingRelative(dp(showIcon ? 8 : 14), dp(4), dp(4), dp(4));
        }
        boolean compact = height < dp(260);
        if (oldHeight == 0 || moved || compact != (oldHeight < dp(260))) {
            int gap = compact ? 0 : dp(8);
            ((LinearLayout.LayoutParams) input.getLayoutParams()).topMargin = gap;
            ((LinearLayout.LayoutParams) navigation.getLayoutParams()).topMargin = stack ? dp(4) : gap;
            View buttons = dialog.getButtonsLayout();
            if (buttons != null && buttons.getPaddingTop() != gap) {
                buttons.setPadding(dp(8), gap, dp(8), gap);
                // The button row was already measured during this pass.
                buttons.post(buttons::requestLayout);
            }
        }
        boolean veryShort = height < dp(stack ? 256 : 208);
        if (oldHeight == 0 || moved || veryShort != (oldHeight < dp(stack ? 256 : 208))) {
            counterVeryShort = veryShort;
            body.setPadding(dp(24), veryShort ? 0 : dp(8), dp(24), dp(12));
            body.setLineSpacing(0, veryShort ? 1f : 1.1f);
            // In tiny windows keep the progress strip inside the field's touch area.
            bar.setPadding(0, 0, 0, veryShort ? 0 : dp(20));
            if (searchPill != null) searchPill.setBottomInset(veryShort);
            if (previous != null) previous.updateBottomInset(veryShort);
            if (next != null) next.updateBottomInset(veryShort);
            input.setPadding(0, 0, 0, 0);
        }
    }

    private void preserveLocation() {
        if (availableWidth > 0 && pendingAnchor < 0 && body.getLayout() != null) {
            pendingAnchor = resizeAnchor();
            centerPending = pendingAnchor == matches.start();
            queueReveal();
        }
    }

    private boolean enter(KeyEvent event) {
        int key = event.getKeyCode();
        if (key != KeyEvent.KEYCODE_ENTER && key != KeyEvent.KEYCODE_NUMPAD_ENTER) return false;
        if (event.getAction() == KeyEvent.ACTION_DOWN && event.getRepeatCount() == 0) {
            enterModifiers = event.isShiftPressed() ? KeyEvent.META_SHIFT_ON : 0;
            enterKey = canNavigate() && !event.isCanceled() && event.hasModifiers(enterModifiers)
                    ? key : KeyEvent.KEYCODE_UNKNOWN;
            enterDevice = event.getDeviceId();
            enterDownTime = event.getDownTime();
        } else if (event.getAction() == KeyEvent.ACTION_UP && key == enterKey
                && event.getDeviceId() == enterDevice && event.getDownTime() == enterDownTime) {
            enterKey = KeyEvent.KEYCODE_UNKNOWN;
            if (!event.isCanceled() && event.hasModifiers(enterModifiers)) navigate(enterModifiers == 0);
        }
        return true;
    }

    private ActionIconButton iconButton(LinearLayout parent, int icon, int label, boolean navChip, View.OnClickListener action) {
        ActionIconButton button = new ActionIconButton(parent.getContext());
        button.setImageResource(icon);
        button.setColorFilter(navChip ? accentColor : idleIconColor, PorterDuff.Mode.SRC_IN);
        button.setContentDescription(getString(label));
        if (navChip) {
            NavChipDrawable chip = new NavChipDrawable(accentColor, darkSurface);
            Drawable selector = Theme.getRoundRectSelectorDrawable(dp(10), host.getThemedColor(Theme.key_dialogButtonSelector));
            LayerDrawable layered = new LayerDrawable(new Drawable[]{chip, selector});
            button.attachChipChrome(chip, layered);
        } else {
            Drawable selector = Theme.getRoundRectSelectorDrawable(dp(18), host.getThemedColor(Theme.key_dialogButtonSelector));
            button.setBackground(new InsetDrawable(selector, dp(6)));
        }
        button.setOnClickListener(action);
        parent.addView(button, LayoutHelper.createLinear(48, 48));
        return button;
    }

    private void edgeAction(ImageButton button, boolean last, int label) {
        // The click may still be queued when a hardware key-up arrives.
        button.setOnTouchListener((v, event) -> {
            if (event.getActionMasked() == MotionEvent.ACTION_UP && v.isPressed()) {
                enterKey = KeyEvent.KEYCODE_UNKNOWN;
            }
            return false;
        });
        button.setOnLongClickListener(v -> {
            if (canNavigate()) {
                matches.edge(last);
                displayMatch();
            }
            return true;
        });
        ModActionKeys.bindLongPress(button);
        button.setAccessibilityDelegate(new View.AccessibilityDelegate() {
            @Override public void onInitializeAccessibilityNodeInfo(View host, AccessibilityNodeInfo info) {
                super.onInitializeAccessibilityNodeInfo(host, info);
                if (host.isEnabled()) {
                    info.addAction(new AccessibilityNodeInfo.AccessibilityAction(
                            AccessibilityNodeInfo.ACTION_LONG_CLICK, getString(label)));
                }
            }
        });
    }

    private void setNavigationEnabled(boolean enabled) {
        previous.setEnabled(enabled);
        next.setEnabled(enabled);
        previous.setAlpha(enabled ? 1f : .36f);
        next.setAlpha(enabled ? 1f : .36f);
    }

    private static void cancelTap(View button) {
        button.cancelPendingInputEvents();
        button.setPressed(false);
    }

    private void search(Editable input) {
        // Queued taps from the previous query must not erase the new text or skip the first hit.
        enterKey = KeyEvent.KEYCODE_UNKNOWN;
        cancelTap(clear);
        cancelTap(previous);
        cancelTap(next);
        boolean empty = input == null || input.length() == 0;
        if (!empty) {
            // An IME may clear and replace the query before the old reading position is restored.
            if (beforeSearch < 0) beforeSearch = pendingAnchor >= 0 ? pendingAnchor : firstVisible();
            pendingAnchor = -1;
        }
        clear.setVisibility(empty ? View.GONE : View.VISIBLE);
        matches.find(text, input);
        query.setError(matches.tooLong()
                ? LocaleController.formatString(R.string.ModReaderLong, ReaderMatches.MAX_QUERY) : null);
        if (empty) {
            if (counterAnimator != null && counterAnimator.isRunning()) counterAnimator.cancel();
            counterStateInitialized = false;
            counter.setScaleX(1f);
            counter.setScaleY(1f);
        }
        navigation.setVisibility(empty ? View.GONE : View.VISIBLE);
        setNavigationEnabled(matches.count() != 0);
        displayMatch();
        if (empty && beforeSearch >= 0) {
            reveal(beforeSearch, false);
            beforeSearch = -1;
        }
    }

    private boolean canNavigate() {
        return matches.count() > 0 && dialog.isShowing() && !dialog.isDismissed()
                && !host.isFinished && !host.isPaused();
    }

    private void navigate(boolean forward) {
        if (!canNavigate()) return;
        matches.move(forward);
        displayMatch();
    }

    private void displayMatch() {
        // A touch, mouse or accessibility action supersedes a pending Enter.
        enterKey = KeyEvent.KEYCODE_UNKNOWN;
        Spannable rendered = (Spannable) body.getText();
        rendered.removeSpan(highlight);
        rendered.removeSpan(ink);
        if (matches.count() == 0) {
            position("0", false);
            counter.setContentDescription(getString(R.string.ModReaderEmpty));
            return;
        }
        rendered.setSpan(highlight, matches.start(), matches.end(), Spannable.SPAN_EXCLUSIVE_EXCLUSIVE);
        rendered.setSpan(ink, matches.start(), matches.end(), Spannable.SPAN_EXCLUSIVE_EXCLUSIVE);
        position(matches.number() + "/" + matches.count(), true);
        counter.setContentDescription(LocaleController.formatString(R.string.ModReaderMatch, matches.number(), matches.count()));
        reveal(matches.start(), true);
    }

    private void applyCounterState(float state) {
        counterState = Math.max(0f, Math.min(1f, state));
        counterBg.setColor(ColorUtils.blendARGB(counterEmptyFill, counterActiveFill, counterState));
        counterBg.setStroke(counterStrokePx, ColorUtils.blendARGB(counterEmptyStroke, counterActiveStroke, counterState));
        counter.setTextColor(ColorUtils.blendARGB(counterEmptyText, counterActiveText, counterState));
    }

    private void transitionCounterState(boolean hasMatches) {
        float target = hasMatches ? 1f : 0f;
        if (!counterStateInitialized || !LumaMotion.canAnimateInteraction() || !counter.isAttachedToWindow()) {
            if (counterAnimator != null && counterAnimator.isRunning()) counterAnimator.cancel();
            counterStateInitialized = true;
            counterFromState = target;
            counterToState = target;
            counter.setScaleX(1f);
            counter.setScaleY(1f);
            applyCounterState(target);
            return;
        }
        if (Math.abs(counterToState - target) < 0.001f
                && ((counterAnimator != null && counterAnimator.isRunning())
                || Math.abs(counterState - target) < 0.001f)) {
            return;
        }
        if (counterAnimator != null && counterAnimator.isRunning()) counterAnimator.cancel();
        counterFromState = counterState;
        counterToState = target;
        if (counterAnimator == null) {
            counterAnimator = ValueAnimator.ofFloat(0f, 1f);
            counterAnimator.setDuration(180L);
            counterAnimator.addUpdateListener(anim -> {
                float t = (float) anim.getAnimatedValue();
                applyCounterState(counterFromState + (counterToState - counterFromState) * t);
                float pulse = 1f + 0.06f * (float) Math.sin(t * Math.PI);
                counter.setScaleX(pulse);
                counter.setScaleY(pulse);
            });
            counterAnimator.addListener(new android.animation.AnimatorListenerAdapter() {
                @Override
                public void onAnimationEnd(android.animation.Animator animation) {
                    counter.setScaleX(1f);
                    counter.setScaleY(1f);
                }
            });
        }
        counterAnimator.setInterpolator(LumaMotion.transition(FOCUS_DECEL, hasMatches));
        counterAnimator.start();
    }

    private void position(String label, boolean hasMatches) {
        counter.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f);
        float maxTextW = dp(78);
        float width = counter.getPaint().measureText(label);
        if (width > maxTextW) {
            counter.setTextSize(TypedValue.COMPLEX_UNIT_PX, (float) Math.floor(counter.getTextSize() * maxTextW / width));
        }
        transitionCounterState(hasMatches);
        counter.setText(label);
        int bottomPad = counterVeryShort ? dp(5) : dp(3);
        previous.setPadding(0, dp(19), 0, bottomPad);
        next.setPadding(0, dp(19), 0, bottomPad);
    }

    /** Leave one-finger scrolling and touch exploration to Android. The platform scale detector
     * needs a wide span in both directions, which leaves almost no travel in a narrow dialog. */
    private final class PinchZoom implements View.OnTouchListener {
        private final int slop = 2 * ViewConfiguration.get(body.getContext()).getScaledTouchSlop();
        private float start;
        private int size, anchor;
        private boolean claimed;

        private boolean canZoom() {
            Activity activity = host.getParentActivity();
            return activity != null && activity == body.getContext() && !activity.isFinishing() && !activity.isDestroyed()
                    && dialog.isShowing() && !dialog.isDismissed() && !host.isFinished && !host.isPaused()
                    && !AndroidUtilities.isAccessibilityScreenReaderEnabled();
        }

        @Override public boolean onTouch(View view, MotionEvent event) {
            int action = event.getActionMasked();
            if (action == MotionEvent.ACTION_DOWN) claimed = false;
            if (event.getPointerCount() != 2 || action == MotionEvent.ACTION_CANCEL
                    || action == MotionEvent.ACTION_POINTER_UP || !canZoom()) {
                start = 0;
                return claimed;
            }
            float span = (float) Math.hypot(event.getX(1) - event.getX(0), event.getY(1) - event.getY(0));
            if (action == MotionEvent.ACTION_POINTER_DOWN && !claimed
                    && event.getToolType(0) == MotionEvent.TOOL_TYPE_FINGER
                    && event.getToolType(1) == MotionEvent.TOOL_TYPE_FINGER) {
                start = span;
                size = sizeSp;
            } else if (action == MotionEvent.ACTION_MOVE && start > 0) {
                float delta = span - start;
                if (!claimed) {
                    if (Math.abs(delta) <= slop) return false;
                    claimed = true;
                    anchor = resizeAnchor();
                    // End ScrollView's drag without flinging as the last finger lifts.
                    MotionEvent cancel = MotionEvent.obtain(event);
                    cancel.setAction(MotionEvent.ACTION_CANCEL);
                    try {
                        view.onTouchEvent(cancel);
                    } finally {
                        cancel.recycle();
                    }
                }
                float distance = Math.copySign(Math.max(0, Math.abs(delta) - slop), delta);
                int value = 2 * Math.round(size * (1f + distance / Math.max(1f, Math.max(dp(72), start))) / 2f);
                applySize(Math.max(18, Math.min(48, value)), anchor);
            }
            return claimed;
        }
    }

    private int resizeAnchor() {
        ScrollView scroll = viewport();
        Layout layout = body.getLayout();
        if (matches.count() > 0 && layout != null && scroll != null) {
            int y = textTop(scroll) + layout.getLineTop(layout.getLineForOffset(matches.start())) - scroll.getScrollY();
            if (y >= 0 && y < scroll.getHeight()) return matches.start();
        }
        return firstVisible();
    }

    private void resize(int delta) {
        applySize(Math.max(18, Math.min(48, sizeSp + delta)), resizeAnchor());
    }

    private void applySize(int value, int anchor) {
        if (value == sizeSp) return;
        sizeSp = value;
        body.setTextSize(TypedValue.COMPLEX_UNIT_SP, sizeSp);
        View smaller = dialog.getButton(DialogInterface.BUTTON_NEUTRAL);
        View larger = dialog.getButton(DialogInterface.BUTTON_POSITIVE);
        if (smaller != null) {
            if (sizeSp == 18) cancelTap(smaller);
            smaller.setEnabled(sizeSp > 18);
        }
        if (larger != null) {
            if (sizeSp == 48) cancelTap(larger);
            larger.setEnabled(sizeSp < 48);
        }
        reveal(anchor, anchor == matches.start());
    }

    private ScrollView viewport() {
        for (ViewParent p = body.getParent(); p != null; p = p.getParent()) {
            if (p instanceof ScrollView scroll) return scroll;
        }
        return null;
    }

    private int textTop(ScrollView scroll) {
        body.getLocationInWindow(windowLocation);
        int top = windowLocation[1] + body.getTotalPaddingTop();
        scroll.getLocationInWindow(windowLocation);
        return top - windowLocation[1] + scroll.getScrollY();
    }

    private int firstVisible() {
        ScrollView scroll = viewport();
        Layout layout = body.getLayout();
        if (scroll == null || layout == null) return Math.max(0, pendingAnchor);
        int line = layout.getLineForVertical(Math.max(0, scroll.getScrollY() - textTop(scroll)));
        return layout.getLineStart(line);
    }

    private void reveal(int offset, boolean centered) {
        pendingAnchor = offset;
        centerPending = centered;
        ScrollView scroll = viewport();
        if (scroll != null && !scroll.isLayoutRequested() && !body.isLayoutRequested() && body.getLayout() != null) {
            scrollToAnchor();
        } else {
            queueReveal();
        }
    }

    private void queueReveal() {
        if (!scrollQueued) {
            // Coalesce rapid typing, font and keyboard geometry changes into the final request.
            scrollQueued = true;
            AndroidUtilities.doOnPreDraw(body, () -> {
                scrollQueued = false;
                scrollToAnchor();
            });
            body.getRootView().invalidate();
        }
    }

    private void scrollToAnchor() {
        if (pendingAnchor < 0 || !body.isAttachedToWindow() || dialog.isDismissed()) return;
        ScrollView scroll = viewport();
        Layout layout = body.getLayout();
        if (scroll == null || layout == null) return;
        int line = layout.getLineForOffset(Math.min(pendingAnchor, layout.getText().length()));
        int y = textTop(scroll) + layout.getLineTop(line);
        if (centerPending) {
            int room = scroll.getHeight() - layout.getLineBottom(line) + layout.getLineTop(line);
            y -= Math.max(0, room) / 3;
        }
        scroll.scrollTo(0, pendingAnchor == 0 ? 0 : Math.max(0, y));
        pendingAnchor = -1;
    }
}
