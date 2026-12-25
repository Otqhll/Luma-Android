package org.telegram.lumaassistant;

import static android.view.ViewGroup.LayoutParams.MATCH_PARENT;
import static android.view.ViewGroup.LayoutParams.WRAP_CONTENT;
import static org.telegram.messenger.AndroidUtilities.dp;
import static org.telegram.messenger.AndroidUtilities.dpf2;
import static org.telegram.messenger.LocaleController.getString;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.TimeInterpolator;
import android.animation.ValueAnimator;
import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.LayerDrawable;
import android.graphics.drawable.RippleDrawable;
import android.os.Build;
import android.text.Editable;
import android.text.InputFilter;
import android.text.InputType;
import android.text.SpannableString;
import android.text.Spanned;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.text.style.ForegroundColorSpan;
import android.text.style.LeadingMarginSpan;
import android.text.style.RelativeSizeSpan;
import android.text.style.StyleSpan;
import android.util.TypedValue;
import android.view.DragEvent;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.accessibility.AccessibilityNodeInfo;
import android.view.animation.LinearInterpolator;
import android.view.inputmethod.EditorInfo;
import android.view.textclassifier.TextClassifier;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import androidx.core.graphics.ColorUtils;

import org.telegram.lumamotion.LumaMotion;
import org.telegram.lumamotion.MotionCurves;
import org.telegram.lumamotion.PressMotion;
import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.R;
import org.telegram.messenger.forkgram.CustomUiConfig;
import org.telegram.ui.ActionBar.AlertDialog;
import org.telegram.ui.Components.CustomUiDrawHelper;
import org.telegram.ui.LumaScreenPalette;

import java.util.ArrayList;
import java.util.List;

/** A single scrolling conversation with a fixed, keyboard-aware composer. */
final class AssistantChatView extends LinearLayout {
    private static final int SEND_STATE_NONE = -1, SEND_STATE_DISABLED = 0, SEND_STATE_READY = 1, SEND_STATE_BUSY = 2;
    private static final long ENTRANCE_MS = 190L;
    private static final float ENTRANCE_ALPHA_START = 0.78f;
    private static final TimeInterpolator ENTRANCE_EASE = MotionCurves::enter;

    private static final class BubbleSlot {
        final TextView speaker, body;
        final boolean user, receipt, firstInGroup;
        final int receiptHeadingEnd;

        BubbleSlot(TextView speaker, TextView body, boolean user, boolean receipt, boolean firstInGroup,
                   int receiptHeadingEnd) {
            this.speaker = speaker;
            this.body = body;
            this.user = user;
            this.receipt = receipt;
            this.firstInGroup = firstInGroup;
            this.receiptHeadingEnd = receiptHeadingEnd;
        }
    }

    private final AssistantActivity host;
    private final View topDivider;
    private final ScrollView scroll;
    private final LinearLayout column, modes, thread, composer, scrollContent, notices, undoCard, readingPane;
    private final TextView chat, setup, status, undo, diffSummary, catchUp, ideas;
    private final ArrayList<TextView> starters = new ArrayList<>(2);
    private final ArrayList<BubbleSlot> bubbleSlots = new ArrayList<>();
    private final View[] settlingViews = new View[4];
    private ValueAnimator entranceAnimator;
    private int settlingCount;
    private float entranceProgress = 1f;
    private boolean hasRenderedState, prevBusy;
    private String prevPending;
    private WorkerAssistantClient.Message prevTail;
    // View-only state; no prompts or settings are persisted.
    private View lastSpeaker, lastReply;
    private LinearLayout welcomeCard;
    private FrameLayout welcomeBadge;
    private ImageView welcomeBadgeIcon;
    private View welcomeDivider;
    private TextView welcomeTitle, welcomeSubtitle, welcomeExamples;
    private TextView thinkingSpeaker;
    private ThinkingDotsView thinkingView;
    private String chosenStarter; // Only the localized preset, never a copy of user input.
    private long shownIdentity, shownConversation;
    private final ImageButton send;
    private final EditText prompt;
    private final ArrayList<Runnable> colors = new ArrayList<>();
    private final AssistantViewport viewport = new AssistantViewport();
    private final Runnable catchUpTask = () -> {
        catchUpQueued = false;
        updateCatchUp();
    };
    private boolean settings, busy, compact, shortLabels, catchUpQueued, hasHistory, composerFocused;
    private boolean darkTheme, sheenEnabled, wallpaperVisible;
    private int page, ink, muted, accent, panel, edge, surfaceText, surfaceSecondary, accentFill, onAccent;
    private int floatingInk, floatingMuted, floatingAccent;
    private int lastSendState = SEND_STATE_NONE;
    private int lastComposerKey = Integer.MIN_VALUE;

    AssistantChatView(Context context, AssistantActivity host) {
        super(context);
        this.host = host;
        setOrientation(VERTICAL);
        setLayoutDirection(LocaleController.isRTL ? LAYOUT_DIRECTION_RTL : LAYOUT_DIRECTION_LTR);
        setSaveEnabled(false);
        // Telegram renders its own app language with android:supportsRtl="false" in release.
        boolean reverseRows = LocaleController.isRTL && (context.getApplicationInfo().flags
                & android.content.pm.ApplicationInfo.FLAG_SUPPORTS_RTL) == 0;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            setImportantForContentCapture(IMPORTANT_FOR_CONTENT_CAPTURE_NO_EXCLUDE_DESCENDANTS);
        }

        // Crisp hairline seam between the ActionBar and the page or wallpaper scrim.
        topDivider = new View(context);
        topDivider.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        addView(topDivider, new LayoutParams(MATCH_PARENT, Math.max(1, dp(0.75f))));

        // Keep long answers and the two tabs readable on tablets and in landscape.
        setGravity(Gravity.CENTER_HORIZONTAL);
        column = new LinearLayout(context) {
            @Override protected void onMeasure(int width, int height) {
                if (MeasureSpec.getMode(width) != MeasureSpec.UNSPECIFIED && MeasureSpec.getSize(width) > dp(680)) {
                    width = MeasureSpec.makeMeasureSpec(dp(680), MeasureSpec.EXACTLY);
                }
                if (MeasureSpec.getMode(height) != MeasureSpec.UNSPECIFIED) fitControls(MeasureSpec.getSize(width), MeasureSpec.getSize(height));
                super.onMeasure(width, height);
            }
        };
        column.setOrientation(VERTICAL);
        addView(column, new LayoutParams(MATCH_PARENT, 0, 1));

        modes = new LinearLayout(context);
        modes.setPadding(dp(3), dp(3), dp(3), dp(3));
        chat = button(R.string.LumaCloudAssistantChatMode, () -> host.selectMode(false));
        setup = button(R.string.LumaCloudAssistantSettingsMode, () -> host.selectMode(true));
        attachPressBounce(chat);
        attachPressBounce(setup);
        modes.addView(chat, new LayoutParams(0, MATCH_PARENT, 1));
        modes.addView(setup, reverseRows ? 0 : modes.getChildCount(), new LayoutParams(0, MATCH_PARENT, 1));
        chat.setId(View.generateViewId());
        setup.setId(View.generateViewId());
        chat.setAccessibilityTraversalBefore(setup.getId());
        chat.setNextFocusForwardId(setup.getId());
        modes.setGravity(Gravity.CENTER_VERTICAL);
        column.addView(modes, margins(MATCH_PARENT, 16, 10, 16, 4));

        scroll = new ScrollView(context) {
            @Override protected void onScrollChanged(int x, int y, int oldX, int oldY) {
                super.onScrollChanged(x, y, oldX, oldY);
                updateCatchUp();
            }
        };
        scroll.setSaveEnabled(false);
        scroll.setFillViewport(true);
        scroll.setVerticalScrollBarEnabled(false);
        scroll.setClipToPadding(false);
        thread = new LinearLayout(context) {
            @Override protected boolean drawChild(Canvas canvas, View child, long drawingTime) {
                if (entranceProgress >= 1f || settlingCount == 0 || !isSettlingChild(child)) {
                    return super.drawChild(canvas, child, drawingTime);
                }
                float eased = entranceProgress;
                float dy = dpf2(6f) * (1f - eased);
                int alpha = Math.max(0, Math.min(255, Math.round(
                        (ENTRANCE_ALPHA_START + (1f - ENTRANCE_ALPHA_START) * eased) * 255f)));
                int save = canvas.save();
                canvas.translate(0f, dy);
                if (alpha < 255 && child.getRight() > child.getLeft() && child.getBottom() > child.getTop()) {
                    canvas.saveLayerAlpha(child.getLeft(), child.getTop(), child.getRight(), child.getBottom(), alpha);
                }
                boolean result = super.drawChild(canvas, child, drawingTime);
                canvas.restoreToCount(save);
                return result;
            }
        };
        thread.setOrientation(VERTICAL);
        thread.setPadding(dp(16), dp(12), dp(16), dp(14));
        scrollContent = new LinearLayout(context);
        scrollContent.setOrientation(VERTICAL);
        scrollContent.addView(thread, new LayoutParams(MATCH_PARENT, WRAP_CONTENT, 1));
        scroll.addView(scrollContent, new ScrollView.LayoutParams(MATCH_PARENT, WRAP_CONTENT));
        readingPane = new LinearLayout(context);
        readingPane.setOrientation(VERTICAL);
        readingPane.addView(scroll, new LayoutParams(MATCH_PARENT, 0, 1));
        catchUp = button(R.string.LumaCloudAssistantLatestReply, this::jumpToReply);
        catchUp.setVisibility(GONE);
        catchUp.setCompoundDrawablePadding(dp(6));
        catchUp.setPadding(dp(14), dp(6), dp(14), dp(6));
        attachPressBounce(catchUp);
        LayoutParams cue = margins(WRAP_CONTENT, 12, 2, 12, 4);
        cue.gravity = endEdge();
        readingPane.addView(catchUp, cue);
        readingPane.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> updateCatchUp());
        column.addView(readingPane, new LayoutParams(MATCH_PARENT, 0, 1));

        notices = new LinearLayout(context);
        notices.setOrientation(VERTICAL);
        column.addView(notices, new LayoutParams(MATCH_PARENT, WRAP_CONTENT));
        status = text(13.5f);
        status.setAccessibilityLiveRegion(ACCESSIBILITY_LIVE_REGION_POLITE);
        status.setPaddingRelative(dp(13), dp(8), dp(13), dp(8));
        status.setCompoundDrawablePadding(dp(8));
        status.setVisibility(GONE);
        notices.addView(status, margins(MATCH_PARENT, 16, 2, 16, 4));

        // Group diff preview and Undo action inside one crisp accent-rimmed proposal/undo card.
        undoCard = new LinearLayout(context);
        undoCard.setOrientation(VERTICAL);
        undoCard.setPaddingRelative(dp(18), dp(10), dp(12), dp(10));
        undoCard.setVisibility(GONE);
        diffSummary = text(12.5f);
        diffSummary.setMaxLines(2);
        diffSummary.setLineSpacing(dp(2), 1f);
        diffSummary.setEllipsize(TextUtils.TruncateAt.END);
        diffSummary.setVisibility(GONE);
        undoCard.addView(diffSummary, margins(MATCH_PARENT, 0, 0, 0, 8));
        undo = button(R.string.LumaCloudAssistantUndo, host::undo);
        undo.setVisibility(GONE);
        undo.setMinHeight(dp(40));
        undo.setPadding(dp(14), dp(6), dp(14), dp(6));
        undo.setCompoundDrawablePadding(dp(8));
        attachPressBounce(undo);
        LayoutParams undoLp = new LayoutParams(WRAP_CONTENT, WRAP_CONTENT);
        undoLp.gravity = startEdge();
        undoCard.addView(undo, undoLp);
        notices.addView(undoCard, margins(MATCH_PARENT, 16, 2, 16, 4));

        composer = new LinearLayout(context);
        composer.setGravity(Gravity.BOTTOM);
        inlinePadding(composer, dp(16), dp(5), dp(5), dp(5));
        prompt = new EditText(context) {
            @Override public boolean onTextContextMenuItem(int id) {
                if (id == android.R.id.paste || id == android.R.id.pasteAsPlainText) return false;
                return super.onTextContextMenuItem(id);
            }

            @Override public boolean onDragEvent(DragEvent event) { return false; }
        };
        prompt.setBackground(null);
        prompt.setMinHeight(dp(48));
        inlinePadding(prompt, 0, dp(10), dp(8), dp(10));
        prompt.setTextSize(16);
        prompt.setMaxLines(4);
        prompt.setGravity(Gravity.CENTER_VERTICAL | startEdge());
        prompt.setFilters(new InputFilter[]{new InputFilter.LengthFilter(4000)});
        prompt.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE
                | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        prompt.setImeOptions(EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING | EditorInfo.IME_FLAG_NO_EXTRACT_UI);
        prompt.setSaveEnabled(false);
        prompt.setFreezesText(false);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            prompt.setImportantForAutofill(IMPORTANT_FOR_AUTOFILL_NO);
            prompt.setTextClassifier(TextClassifier.NO_OP);
        }
        prompt.setOnFocusChangeListener((v, hasFocus) -> {
            composerFocused = hasFocus;
            updateComposerBackground(false);
        });
        composer.addView(prompt, new LayoutParams(0, WRAP_CONTENT, 1));
        ideas = button(R.string.LumaCloudAssistantIdeasButton, this::showExamples);
        ideas.setVisibility(GONE);
        ideas.setContentDescription(getString(R.string.LumaCloudAssistantIdeasTitle));
        ideas.setPadding(dp(14), dp(6), dp(14), dp(6));
        attachPressBounce(ideas);
        composer.addView(ideas, reverseRows ? 0 : composer.getChildCount(), new LayoutParams(WRAP_CONTENT, WRAP_CONTENT));
        send = new ImageButton(context);
        send.setPadding(dp(12), dp(12), dp(12), dp(12));
        send.setOnClickListener(v -> host.sendOrStop());
        attachPressBounce(send);
        composer.addView(send, reverseRows ? 0 : composer.getChildCount(), new LayoutParams(dp(48), dp(48)));
        column.addView(composer, margins(MATCH_PARENT, 12, 6, 12, 12));

        // An ordinary Enter keeps the newline; a physical keyboard may explicitly send with Ctrl/⌘+Enter.
        prompt.setOnKeyListener((v, key, event) -> {
            boolean shortcut = key == KeyEvent.KEYCODE_ENTER && (event.isCtrlPressed() || event.isMetaPressed());
            if (!shortcut) return false;
            if (event.getAction() == KeyEvent.ACTION_DOWN && event.getRepeatCount() == 0 && !busy && send.isEnabled()) {
                send.performClick();
            }
            return true;
        });
        prompt.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) {
                if (chosenStarter != null && !TextUtils.equals(chosenStarter, s)) chosenStarter = null;
                if (!busy) host.draftChanged(s.toString());
                updateSend();
            }
            @Override public void afterTextChanged(Editable s) {}
        });
        repaint();
    }

    private void fitControls(int widthPx, int heightPx) {
        // With the IME open, a multiline draft or a translated error must not push the send button off-screen.
        int maxLines = heightPx < dp(250) ? 1 : heightPx < dp(430) ? 2 : 4;
        if (prompt.getMaxLines() != maxLines) prompt.setMaxLines(maxLines);
        int verticalInset = dp(maxLines == 1 ? 6 : 10);
        if (prompt.getPaddingTop() != verticalInset) inlinePadding(prompt, 0, verticalInset, dp(8), verticalInset);
        LayoutParams fieldSize = (LayoutParams) prompt.getLayoutParams();
        if (maxLines == 1) {
            Paint.FontMetricsInt font = prompt.getPaint().getFontMetricsInt();
            fieldSize.height = Math.max(dp(48), Math.max(prompt.getLineHeight(), font.bottom - font.top) + 2 * verticalInset);
        } else {
            fieldSize.height = WRAP_CONTENT;
        }
        float fontScale = getResources().getConfiguration().fontScale;
        boolean showScrollHint = fontScale >= 1.5f || heightPx < dp(430);
        if (scroll.isVerticalScrollBarEnabled() != showScrollHint) scroll.setVerticalScrollBarEnabled(showScrollHint);
        boolean narrow = widthPx < dp(410) && fontScale >= 1.5f;
        if (shortLabels != narrow) {
            shortLabels = narrow;
            updatePromptHint();
            setup.setText(getString(narrow ? R.string.LumaCloudAssistantSetupCompact : R.string.LumaCloudAssistantSettingsMode));
            setup.setContentDescription(narrow ? getString(R.string.LumaCloudAssistantSettingsMode) : null);
            ((LayoutParams) chat.getLayoutParams()).weight = narrow ? .7f : 1f;
            ((LayoutParams) setup.getLayoutParams()).weight = narrow ? 1.3f : 1f;
        }
        boolean nextCompact = heightPx < dp(fontScale >= 1.5f ? 350 : 260);
        if (compact == nextCompact) return;
        compact = nextCompact;
        if (compact) {
            column.removeView(notices);
            scrollContent.addView(notices, new LayoutParams(MATCH_PARENT, WRAP_CONTENT));
        } else {
            scrollContent.removeView(notices);
            column.addView(notices, column.indexOfChild(composer), new LayoutParams(MATCH_PARENT, WRAP_CONTENT));
        }
    }

    private static int startEdge() { return LocaleController.isRTL ? Gravity.RIGHT : Gravity.LEFT; }
    private static int endEdge() { return LocaleController.isRTL ? Gravity.LEFT : Gravity.RIGHT; }

    private static void inlinePadding(View v, int start, int top, int end, int bottom) {
        v.setPadding(LocaleController.isRTL ? end : start, top, LocaleController.isRTL ? start : end, bottom);
    }

    private static void inlineIcons(TextView v, Drawable leading, Drawable trailing) {
        v.setCompoundDrawables(LocaleController.isRTL ? trailing : leading, null,
                LocaleController.isRTL ? leading : trailing, null);
    }

    private static LayoutParams margins(int width, int start, int top, int end, int bottom) {
        LayoutParams p = new LayoutParams(width, WRAP_CONTENT);
        p.leftMargin = dp(LocaleController.isRTL ? end : start);
        p.rightMargin = dp(LocaleController.isRTL ? start : end);
        p.topMargin = dp(top);
        p.bottomMargin = dp(bottom);
        return p;
    }

    private static void attachPressBounce(View view) {
        view.setOnTouchListener((v, event) -> {
            int action = event.getActionMasked();
            if (action == MotionEvent.ACTION_DOWN) {
                if (v.isEnabled()) PressMotion.update(v, true);
            } else if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
                PressMotion.update(v, false);
            }
            return false;
        });
    }

    private TextView text(float size) {
        TextView view = new TextView(getContext());
        view.setTextSize(size);
        view.setSaveEnabled(false);
        return view;
    }

    private TextView button(int label, Runnable callback) {
        TextView view = text(14);
        view.setText(getString(label));
        view.setGravity(Gravity.CENTER);
        view.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        view.setMinHeight(dp(48));
        view.setPadding(dp(12), dp(6), dp(12), dp(6));
        view.setOnClickListener(v -> callback.run());
        view.setFocusable(true);
        view.setAccessibilityDelegate(new View.AccessibilityDelegate() {
            @Override public void onInitializeAccessibilityNodeInfo(View v, AccessibilityNodeInfo info) {
                super.onInitializeAccessibilityNodeInfo(v, info);
                boolean mode = v == chat || v == setup;
                info.setClassName(mode ? android.widget.RadioButton.class.getName() : android.widget.Button.class.getName());
                if (mode) {
                    info.setCheckable(true);
                    info.setChecked(v.isSelected());
                }
            }
        });
        return view;
    }

    private static GradientDrawable pill(int color, int radius) {
        GradientDrawable fill = new GradientDrawable();
        fill.setCornerRadius(dp(radius));
        fill.setColor(color);
        return fill;
    }

    private GradientDrawable outlined(int color, int radius, int stroke) {
        GradientDrawable fill = pill(color, radius);
        fill.setStroke(Math.max(1, dp(0.65f)), stroke);
        return fill;
    }

    private Drawable frostedCard(int fillStart, int fillEnd, float tl, float tr, float br, float bl,
                                 int stroke, float strokeDp, int sheenAlpha) {
        return frostedCardLayers(fillStart, fillEnd, tl, tr, br, bl, stroke, strokeDp, sheenAlpha, null);
    }

    private Drawable frostedCardLayers(int fillStart, int fillEnd, float tl, float tr, float br, float bl,
                                       int stroke, float strokeDp, int sheenAlpha, Drawable extra) {
        int strokePx = Math.max(1, dp(strokeDp));
        GradientDrawable base = new GradientDrawable(GradientDrawable.Orientation.TL_BR, new int[]{fillStart, fillEnd});
        base.setCornerRadii(new float[]{tl, tl, tr, tr, br, br, bl, bl});
        base.setStroke(strokePx, stroke);
        boolean hasSheen = sheenAlpha > 0;
        if (!hasSheen && extra == null) return base;
        Drawable[] drawables = new Drawable[1 + (hasSheen ? 1 : 0) + (extra != null ? 1 : 0)];
        drawables[0] = base;
        int next = 1;
        int sheenIndex = -1;
        if (hasSheen) {
            GradientDrawable sheen = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                    new int[]{Color.argb(sheenAlpha, 255, 255, 255),
                            Color.argb(sheenAlpha / 5, 255, 255, 255), 0x00FFFFFF});
            float innerTl = Math.max(0f, tl - strokePx);
            float innerTr = Math.max(0f, tr - strokePx);
            sheen.setCornerRadii(new float[]{innerTl, innerTl, innerTr, innerTr, 0f, 0f, 0f, 0f});
            sheenIndex = next;
            drawables[next++] = sheen;
        }
        if (extra != null) drawables[next] = extra;
        LayerDrawable layer = new LayerDrawable(drawables);
        if (sheenIndex >= 0) layer.setLayerInset(sheenIndex, strokePx, strokePx, strokePx, 0);
        return layer;
    }

    private Drawable frostedCard(int fillStart, int fillEnd, int radiusDp, int stroke, float strokeDp, int sheenAlpha) {
        float r = dp(radiusDp);
        return frostedCard(fillStart, fillEnd, r, r, r, r, stroke, strokeDp, sheenAlpha);
    }

    private Drawable railCard(int fillStart, int fillEnd, int radiusDp, int stroke, float strokeDp,
                              int railColor, int sheenAlpha) {
        float r = dp(radiusDp);
        GradientDrawable rail = new GradientDrawable();
        rail.setColor(railColor);
        rail.setCornerRadius(dp(2));
        LayerDrawable layer = (LayerDrawable) frostedCardLayers(fillStart, fillEnd, r, r, r, r,
                stroke, strokeDp, sheenAlpha, rail);
        int railIndex = layer.getNumberOfLayers() - 1;
        int railW = Math.max(dp(3), dp(3.5f));
        int side = dp(7);
        int vert = dp(11);
        layer.setLayerWidth(railIndex, railW);
        layer.setLayerGravity(railIndex, (LocaleController.isRTL ? Gravity.RIGHT : Gravity.LEFT) | Gravity.FILL_VERTICAL);
        layer.setLayerInset(railIndex, LocaleController.isRTL ? 0 : side, vert, LocaleController.isRTL ? side : 0, vert);
        return layer;
    }

    private int sheenAlpha(float factor) {
        int base = darkTheme ? (sheenEnabled ? 34 : 16) : (sheenEnabled ? 88 : 42);
        return Math.max(0, Math.min(255, Math.round(base * factor)));
    }

    private Drawable control(int fill, int radius, int stroke, int rippleInk) {
        int end = ColorUtils.blendARGB(fill, page, darkTheme ? 0.14f : 0.08f);
        Drawable surface = frostedCard(fill, end, radius, stroke, 0.75f, sheenAlpha(0.75f));
        return new RippleDrawable(ColorStateList.valueOf(ColorUtils.setAlphaComponent(rippleInk, 46)),
                surface, pill(Color.WHITE, radius));
    }

    private Drawable icon(int resource, int size, int tint) {
        Drawable result = getContext().getDrawable(resource);
        if (result == null) return null;
        result = result.mutate();
        result.setBounds(0, 0, dp(size), dp(size));
        result.setTint(tint);
        return result;
    }

    void setWallpaperVisible(boolean visible) {
        if (visible == wallpaperVisible) return;
        wallpaperVisible = visible;
        repaint();
    }

    void repaint() {
        LumaScreenPalette palette = LumaScreenPalette.from(host.getResourceProvider());
        page = palette.page();
        ink = palette.text();
        muted = palette.secondary();
        accent = palette.accent();
        panel = palette.surface();
        surfaceText = palette.surfaceText();
        surfaceSecondary = palette.surfaceSecondary();
        accentFill = palette.accentFill();
        onAccent = palette.onAccent();
        darkTheme = ColorUtils.calculateLuminance(page) < 0.25;
        sheenEnabled = CustomUiConfig.isEffectiveGlassSheen();
        edge = ColorUtils.blendARGB(panel, surfaceText, darkTheme ? 0.14f : 0.10f);

        int scrim = wallpaperVisible ? AssistantWallpaperInk.scrim(page) : page;
        // Precompute three floating roles once per repaint, not once for every message.
        floatingInk = wallpaperVisible ? AssistantWallpaperInk.onScrim(ink, scrim) : ink;
        floatingMuted = wallpaperVisible ? AssistantWallpaperInk.onScrim(muted, scrim) : muted;
        floatingAccent = wallpaperVisible ? AssistantWallpaperInk.onScrim(accent, scrim) : accent;
        setBackgroundColor(scrim);
        topDivider.setBackgroundColor(ColorUtils.blendARGB(edge, accent, darkTheme ? 0.14f : 0.08f));

        int modesStart = ColorUtils.blendARGB(panel, surfaceText, darkTheme ? 0.03f : 0.0f);
        int modesEnd = ColorUtils.blendARGB(panel, page, darkTheme ? 0.18f : 0.12f);
        modes.setBackground(frostedCard(modesStart, modesEnd, 20, edge, 0.8f, sheenAlpha(0.70f)));
        styleTab(chat, !settings);
        styleTab(setup, settings);

        int tint = ColorUtils.blendARGB(panel, palette.rawAccent(), darkTheme ? 0.16f : 0.10f);
        int tintStroke = ColorUtils.blendARGB(panel, accent, darkTheme ? 0.34f : 0.24f);
        undo.setBackground(control(tint, 12, tintStroke, accent));
        int undoInk = CustomUiDrawHelper.readableText(accent, tint);
        undo.setTextColor(undoInk);
        Drawable back = icon(R.drawable.chats_undo, 17, undoInk);
        if (back != null) back.setAutoMirrored(true);
        inlineIcons(undo, back, null);
        paintUndoCard();

        int cueStart = ColorUtils.blendARGB(panel, accent, darkTheme ? 0.10f : 0.06f);
        int cueRim = ColorUtils.blendARGB(panel, accent, darkTheme ? 0.36f : 0.26f);
        int cueInk = CustomUiDrawHelper.readableText(accent, cueStart);
        catchUp.setTextColor(cueInk);
        catchUp.setBackground(control(cueStart, 24, cueRim, accent));
        inlineIcons(catchUp, icon(R.drawable.msg_go_down, 17, cueInk), null);

        paintStatus();
        updateComposerBackground(true);
        prompt.setTextColor(surfaceText);
        prompt.setHintTextColor(surfaceSecondary);
        ideas.setBackground(control(tint, 20, tintStroke, accent));
        ideas.setTextColor(CustomUiDrawHelper.readableText(accent, tint));
        paintSendButton(true);

        for (Runnable painter : colors) painter.run();
        paintWelcome();
        paintBubbles();
        paintThinking();
    }

    private void paintStatus() {
        int statusFill = busy ? ColorUtils.blendARGB(panel, accent, darkTheme ? 0.14f : 0.08f) : panel;
        int statusEnd = ColorUtils.blendARGB(statusFill, page, darkTheme ? 0.16f : 0.08f);
        int statusRim = busy ? ColorUtils.blendARGB(panel, accent, darkTheme ? 0.38f : 0.28f) : edge;
        status.setBackground(frostedCard(statusFill, statusEnd, 14, statusRim, 0.75f, sheenAlpha(0.65f)));
        int textColor = CustomUiDrawHelper.readableText(busy ? accent : surfaceSecondary, statusFill);
        status.setTextColor(textColor);
        inlineIcons(status, icon(busy ? R.drawable.msg_recent : R.drawable.msg_info, 16, textColor), null);
    }

    private void paintUndoCard() {
        int fillStart = ColorUtils.blendARGB(panel, accent, darkTheme ? 0.08f : 0.04f);
        int fillEnd = ColorUtils.blendARGB(panel, page, darkTheme ? 0.16f : 0.08f);
        int rim = ColorUtils.blendARGB(panel, accent, darkTheme ? 0.34f : 0.26f);
        int rail = ColorUtils.blendARGB(accent, surfaceText, darkTheme ? 0.12f : 0.0f);
        undoCard.setBackground(railCard(fillStart, fillEnd, 16, rim, 0.85f, rail, sheenAlpha(0.75f)));
        diffSummary.setTextColor(CustomUiDrawHelper.readableText(ink, fillStart));
    }

    private void syncUndoCardVisibility() {
        boolean showDiff = diffSummary.getVisibility() == VISIBLE;
        boolean showUndo = undo.getVisibility() == VISIBLE;
        LayoutParams diffLp = (LayoutParams) diffSummary.getLayoutParams();
        diffLp.bottomMargin = showUndo ? dp(8) : 0;
        int next = (showDiff || showUndo) ? VISIBLE : GONE;
        if (undoCard.getVisibility() != next) undoCard.setVisibility(next);
    }

    private void updateComposerBackground(boolean force) {
        int key = (composerFocused ? 1 : 0) ^ (darkTheme ? 2 : 0) ^ (sheenEnabled ? 4 : 0)
                ^ (panel * 31) ^ (accent * 17) ^ (edge * 13);
        if (!force && key == lastComposerKey) return;
        lastComposerKey = key;
        int liftStart = ColorUtils.blendARGB(panel, surfaceText, darkTheme ? (composerFocused ? 0.06f : 0.03f) : 0.0f);
        int liftEnd = ColorUtils.blendARGB(panel, page, darkTheme ? 0.14f : 0.06f);
        int rim = composerFocused ? ColorUtils.blendARGB(panel, accent, darkTheme ? 0.72f : 0.74f) : edge;
        float rimDp = composerFocused ? 1.35f : 0.85f;
        composer.setBackground(frostedCard(liftStart, liftEnd, 28, rim, rimDp, sheenAlpha(composerFocused ? 0.95f : 0.72f)));
    }

    private void paintSendButton(boolean force) {
        int state = busy ? SEND_STATE_BUSY
                : AssistantConversations.hasPromptContent(prompt.getText()) ? SEND_STATE_READY : SEND_STATE_DISABLED;
        if (!force && state == lastSendState) return;
        lastSendState = state;
        send.setAlpha(1f);
        if (state == SEND_STATE_BUSY) {
            int stopFill = ColorUtils.blendARGB(panel, 0xFFD94A53, darkTheme ? 0.28f : 0.14f);
            int stopEnd = ColorUtils.blendARGB(stopFill, 0xFFB02A37, darkTheme ? 0.18f : 0.06f);
            int stopRim = ColorUtils.blendARGB(stopFill, 0xFFD94A53, darkTheme ? 0.56f : 0.42f);
            int stopInk = CustomUiDrawHelper.readableText(darkTheme ? 0xFFFF868D : 0xFFB4232C, stopFill);
            send.setBackground(new RippleDrawable(
                    ColorStateList.valueOf(ColorUtils.setAlphaComponent(stopInk, 48)),
                    frostedCard(stopFill, stopEnd, 24, stopRim, 0.85f, sheenAlpha(0.7f)),
                    pill(Color.WHITE, 24)));
            send.setColorFilter(stopInk);
        } else if (state == SEND_STATE_READY) {
            int start = ColorUtils.blendARGB(accentFill, Color.WHITE, darkTheme ? 0.10f : 0.14f);
            int end = ColorUtils.blendARGB(accentFill, Color.BLACK, darkTheme ? 0.10f : 0.08f);
            int rim = ColorUtils.blendARGB(start, Color.WHITE, darkTheme ? 0.24f : 0.18f);
            send.setBackground(new RippleDrawable(
                    ColorStateList.valueOf(ColorUtils.setAlphaComponent(onAccent, 56)),
                    frostedCard(start, end, 24, rim, 0.7f, sheenAlpha(0.9f)),
                    pill(Color.WHITE, 24)));
            send.setColorFilter(onAccent);
        } else {
            int idleFill = ColorUtils.blendARGB(panel, surfaceText, darkTheme ? 0.08f : 0.06f);
            int idleRim = ColorUtils.blendARGB(panel, surfaceText, darkTheme ? 0.14f : 0.10f);
            send.setBackground(frostedCard(idleFill, idleFill, 24, idleRim, 0.65f, 0));
            send.setColorFilter(ColorUtils.setAlphaComponent(surfaceSecondary, 160));
        }
    }

    private void styleTab(TextView tab, boolean active) {
        tab.setSelected(active);
        int bgStart = active ? ColorUtils.blendARGB(panel, accent, darkTheme ? 0.24f : 0.15f) : Color.TRANSPARENT;
        int bgEnd = active ? ColorUtils.blendARGB(panel, accent, darkTheme ? 0.15f : 0.09f) : Color.TRANSPARENT;
        Drawable surface = active
                ? frostedCard(bgStart, bgEnd, 17, ColorUtils.blendARGB(bgStart, accent, darkTheme ? 0.42f : 0.30f),
                        0.75f, sheenAlpha(0.85f))
                : null;
        tab.setBackground(new RippleDrawable(ColorStateList.valueOf(ColorUtils.setAlphaComponent(accent, 42)),
                surface, pill(Color.WHITE, 17)));
        tab.setTextColor(CustomUiDrawHelper.readableText(active ? accent : surfaceSecondary, active ? bgStart : panel));
        tab.setTypeface(Typeface.DEFAULT, active ? Typeface.BOLD : Typeface.NORMAL);
    }

    void render(boolean settings, long conversationId, long identity, List<WorkerAssistantClient.Message> messages, String draft,
                String pending, boolean canUndo) {
        // Do not pull a person out of an older turn they chose to read while Qwen was working.
        // Never carry this scroll target across an account, chat or mode switch.
        boolean sameContext = hasRenderedState && this.settings == settings
                && identity == shownIdentity && conversationId == shownConversation;
        boolean wasBusy = prevBusy;
        String oldPending = prevPending;
        WorkerAssistantClient.Message oldTail = prevTail;
        boolean keepReading = sameContext
                && busy && pending == null && !messages.isEmpty() && belowVisiblePane(lastSpeaker);
        int readingY = scroll.getScrollY();
        if (keepReading) {
            // At the in-memory history cap a whole old turn can disappear as the reply arrives.
            // Keep the surviving words in place, rather than jumping ahead by that turn's height.
            int dropped = viewport.droppedPrefix(messages.get(0));
            View survivor = dropped == 0 ? null : thread.getChildAt(dropped * 2);
            if (survivor != null) readingY = Math.max(0, readingY - (survivor.getTop() - thread.getChildAt(0).getTop()));
        }
        if (settings != this.settings || identity != shownIdentity || conversationId != shownConversation || pending != null) {
            chosenStarter = null;
        }
        this.settings = settings;
        shownIdentity = identity;
        shownConversation = conversationId;
        busy = pending != null;
        hasHistory = !messages.isEmpty();
        chat.setEnabled(!busy);
        setup.setEnabled(!busy);
        undo.setVisibility(settings && canUndo && !busy ? VISIBLE : GONE);
        if (!settings || !canUndo || busy) diffSummary.setVisibility(GONE);
        syncUndoCardVisibility();
        updatePromptHint();
        prompt.setEnabled(!busy);
        send.setImageResource(busy ? R.drawable.msg_close : R.drawable.msg_send);
        String sendAction = getString(busy ? R.string.LumaCloudAssistantStop : R.string.LumaCloudAssistantSend);
        send.setContentDescription(sendAction);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) send.setTooltipText(sendAction);
        String content = busy ? "" : draft;
        if (!content.contentEquals(prompt.getText())) {
            prompt.setText(content);
            prompt.setSelection(prompt.length());
        }
        updateSend();
        AssistantViewport.Change viewportChange = viewport.change(identity, settings, conversationId, messages, pending,
                scroll.getScrollY());
        if (!viewportChange.rebuild()) {
            // In particular, resuming the same view must not discard text selection or TalkBack focus.
            repaint();
            return;
        }
        Integer restore = keepReading ? Integer.valueOf(readingY) : viewportChange.restoreY();
        hasRenderedState = true;
        prevBusy = busy;
        prevPending = pending;
        prevTail = messages.isEmpty() ? null : messages.get(messages.size() - 1);
        stopEntrance();
        stopThinking();
        lastSpeaker = lastReply = null;
        catchUp.setVisibility(GONE);
        thread.removeAllViews();
        colors.clear();
        starters.clear();
        bubbleSlots.clear();
        welcomeCard = null;
        welcomeBadge = null;
        welcomeBadgeIcon = null;
        welcomeDivider = null;
        welcomeTitle = null;
        welcomeSubtitle = null;
        welcomeExamples = null;
        thinkingSpeaker = null;
        thinkingView = null;

        boolean empty = messages.isEmpty() && !busy;
        thread.setGravity(empty ? Gravity.CENTER : Gravity.BOTTOM);
        if (empty) {
            welcome();
            wrapWelcomeCard();
        } else {
            String diffTitle = settings ? getString(R.string.LumaDiffTitle) : null;
            String receiptTitle = settings ? getString(R.string.LumaCloudAssistantSettingApplied) : null;
            Boolean previousUser = null;
            for (WorkerAssistantClient.Message message : messages) {
                boolean fromUser = "user".equals(message.role());
                boolean firstInGroup = previousUser == null || previousUser != fromUser;
                previousUser = fromUser;
                bubble(fromUser, message.content());
                if (!colors.isEmpty()) colors.remove(colors.size() - 1);
                int end = thread.getChildCount();
                TextView speaker = (TextView) thread.getChildAt(end - 2);
                TextView body = (TextView) thread.getChildAt(end - 1);
                String matchedTitle = null;
                if (!fromUser && diffTitle != null && message.content().startsWith(diffTitle)
                        && message.content().startsWith("\n• ", diffTitle.length())) {
                    matchedTitle = diffTitle;
                } else if (!fromUser && receiptTitle != null && message.content().startsWith(receiptTitle)
                        && message.content().startsWith("\n• ", receiptTitle.length())) {
                    matchedTitle = receiptTitle;
                }
                if (matchedTitle != null) {
                    int count = styleReceipt(body, message.content(), matchedTitle.length());
                    // Count the entries shown, not the number of preference values that actually changed.
                    speaker.setText(LocaleController.formatString(R.string.LumaCloudAssistantReceiptCount, count));
                    bubbleSlots.add(new BubbleSlot(speaker, body, false, true, firstInGroup, matchedTitle.length()));
                } else {
                    bubbleSlots.add(new BubbleSlot(speaker, body, fromUser, false, firstInGroup, 0));
                }
            }
            if (busy) {
                boolean firstUser = previousUser == null || !previousUser;
                bubble(true, pending);
                if (!colors.isEmpty()) colors.remove(colors.size() - 1);
                int end = thread.getChildCount();
                bubbleSlots.add(new BubbleSlot((TextView) thread.getChildAt(end - 2),
                        (TextView) thread.getChildAt(end - 1), true, false, firstUser, 0));
                appendThinkingBubble();
            }
        }
        boolean animatePending = false;
        int animateFromMessage = -1;
        if (sameContext && !empty) {
            if (busy && !wasBusy) {
                animatePending = true;
            } else if (!busy && !keepReading && !messages.isEmpty()) {
                int size = messages.size();
                WorkerAssistantClient.Message tail = messages.get(size - 1);
                if (tail != oldTail) {
                    boolean matchedPending = wasBusy && oldPending != null && size >= 2
                            && "user".equals(messages.get(size - 2).role())
                            && oldPending.equals(messages.get(size - 2).content());
                    if (matchedPending) {
                        animateFromMessage = size - 1;
                    } else if (oldTail != null && size >= 2 && messages.get(size - 2) == oldTail) {
                        animateFromMessage = size - 1;
                    } else if (oldTail != null && size >= 3 && messages.get(size - 3) == oldTail) {
                        animateFromMessage = size - 2;
                    } else if (oldTail == null && size <= 2) {
                        animateFromMessage = 0;
                    }
                }
            }
        }
        repaint();
        if (animatePending) {
            startEntranceRange(thread.getChildCount() - 4);
        } else if (animateFromMessage >= 0) {
            startEntranceRange(animateFromMessage * 2);
        }
        // Anchor long replies at their speaker label rather than halfway through the text.
        View anchor = thread.getChildAt(empty ? 0 : thread.getChildCount() - 2);
        if (!empty) lastSpeaker = anchor;
        if (!busy && !messages.isEmpty() && "assistant".equals(messages.get(messages.size() - 1).role())) lastReply = anchor;
        scroll.post(() -> {
            if (anchor == null || anchor.getParent() != thread) return;
            scroll.scrollTo(0, empty ? 0 : restore != null ? restore : Math.max(0, anchor.getTop() - dp(8)));
            updateCatchUp();
        });
    }

    private void wrapWelcomeCard() {
        int count = thread.getChildCount();
        if (count < 3) return;
        View[] created = new View[count];
        for (int i = 0; i < count; i++) created[i] = thread.getChildAt(i);
        thread.removeAllViews();

        welcomeTitle = (TextView) created[0];
        welcomeSubtitle = (TextView) created[1];
        welcomeExamples = (TextView) created[2];
        inlineIcons(welcomeTitle, null, null);
        welcomeTitle.setTextSize(TypedValue.COMPLEX_UNIT_SP, 23f);
        welcomeSubtitle.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14.5f);
        welcomeSubtitle.setLineSpacing(dp(3), 1f);
        welcomeExamples.setGravity(startEdge());
        welcomeExamples.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
        welcomeExamples.setLetterSpacing(0.03f);

        welcomeCard = new LinearLayout(getContext());
        welcomeCard.setOrientation(VERTICAL);
        welcomeCard.setPadding(dp(20), dp(22), dp(20), dp(20));

        welcomeBadge = new FrameLayout(getContext());
        welcomeBadge.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        welcomeBadgeIcon = new ImageView(getContext());
        welcomeBadgeIcon.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
        FrameLayout.LayoutParams iconLp = new FrameLayout.LayoutParams(dp(26), dp(26), Gravity.CENTER);
        welcomeBadge.addView(welcomeBadgeIcon, iconLp);
        LayoutParams badgeLp = margins(dp(52), 0, 0, 0, 14);
        badgeLp.height = dp(52);
        badgeLp.gravity = startEdge();
        welcomeCard.addView(welcomeBadge, badgeLp);

        welcomeCard.addView(welcomeTitle, margins(MATCH_PARENT, 0, 0, 0, 6));
        welcomeCard.addView(welcomeSubtitle, margins(MATCH_PARENT, 0, 0, 0, 16));

        welcomeDivider = new View(getContext());
        welcomeDivider.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        LayoutParams divLp = margins(MATCH_PARENT, 0, 0, 0, 14);
        divLp.height = Math.max(1, dp(0.75f));
        welcomeCard.addView(welcomeDivider, divLp);

        welcomeExamples.setCompoundDrawablePadding(dp(7));
        welcomeCard.addView(welcomeExamples, margins(MATCH_PARENT, 0, 0, 0, 4));
        for (int i = 3; i < count; i++) {
            welcomeCard.addView(created[i], margins(MATCH_PARENT, 0, i == 3 ? 5 : 9, 0, 0));
        }
        thread.addView(welcomeCard, margins(MATCH_PARENT, 2, 10, 2, 10));
    }

    private void paintWelcome() {
        if (welcomeCard == null || welcomeCard.getParent() != thread) return;
        int fillStart = ColorUtils.blendARGB(panel, accent, darkTheme ? 0.06f : 0.03f);
        int fillEnd = ColorUtils.blendARGB(panel, page, darkTheme ? 0.22f : 0.10f);
        int rim = ColorUtils.blendARGB(panel, accent, darkTheme ? 0.28f : 0.20f);
        welcomeCard.setBackground(frostedCard(fillStart, fillEnd, 24, rim, 0.85f, sheenAlpha(0.95f)));

        int badgeStart = ColorUtils.blendARGB(accentFill, Color.WHITE, darkTheme ? 0.12f : 0.16f);
        int badgeEnd = ColorUtils.blendARGB(accentFill, Color.BLACK, darkTheme ? 0.12f : 0.08f);
        int badgeRim = ColorUtils.blendARGB(badgeStart, Color.WHITE, darkTheme ? 0.28f : 0.22f);
        welcomeBadge.setBackground(frostedCard(badgeStart, badgeEnd, 16, badgeRim, 0.75f, sheenAlpha(1.0f)));
        Drawable glyph = icon(settings ? R.drawable.msg_theme : R.drawable.msg_msgbubble, 26, onAccent);
        welcomeBadgeIcon.setImageDrawable(glyph);

        welcomeTitle.setTextColor(CustomUiDrawHelper.readableText(ink, fillStart));
        inlineIcons(welcomeTitle, null, null);
        welcomeSubtitle.setTextColor(CustomUiDrawHelper.readableText(muted, fillStart));
        welcomeDivider.setBackgroundColor(ColorUtils.blendARGB(fillStart, surfaceText, darkTheme ? 0.12f : 0.08f));
        int examplesInk = CustomUiDrawHelper.readableText(accent, fillEnd);
        welcomeExamples.setTextColor(examplesInk);
        GradientDrawable examplesDot = new GradientDrawable();
        examplesDot.setShape(GradientDrawable.OVAL);
        examplesDot.setColor(ColorUtils.setAlphaComponent(examplesInk, 210));
        examplesDot.setBounds(0, 0, dp(6), dp(6));
        inlineIcons(welcomeExamples, examplesDot, null);
    }

    private void appendThinkingBubble() {
        thinkingSpeaker = text(12);
        thinkingSpeaker.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        thinkingSpeaker.setText(getString(R.string.LumaCloudAssistantTitle));
        thinkingSpeaker.setCompoundDrawablePadding(dp(5));
        LayoutParams name = margins(WRAP_CONTENT, 4, 12, 0, 0);
        name.gravity = startEdge();
        thread.addView(thinkingSpeaker, name);

        thinkingView = new ThinkingDotsView(getContext());
        LayoutParams dotsLp = margins(WRAP_CONTENT, 0, 4, 0, 6);
        dotsLp.gravity = startEdge();
        thread.addView(thinkingView, dotsLp);
    }

    private void paintThinking() {
        if (thinkingSpeaker == null || thinkingView == null || thinkingView.getParent() != thread) return;
        thinkingSpeaker.setTextColor(floatingAccent);
        inlineIcons(thinkingSpeaker, icon(settings ? R.drawable.msg_theme : R.drawable.msg_msgbubble, 13, floatingAccent), null);
        int fillStart = ColorUtils.blendARGB(panel, surfaceText, darkTheme ? 0.035f : 0.0f);
        int fillEnd = ColorUtils.blendARGB(panel, page, darkTheme ? 0.18f : 0.10f);
        int rim = ColorUtils.blendARGB(panel, surfaceText, darkTheme ? 0.16f : 0.11f);
        thinkingView.setStyle(fillStart, fillEnd, rim, CustomUiDrawHelper.readableText(accent, fillStart),
                sheenAlpha(0.75f), LocaleController.isRTL);
        thinkingView.start();
    }

    private void stopThinking() {
        if (thinkingView != null) thinkingView.stop();
    }

    private void paintBubbles() {
        for (BubbleSlot slot : bubbleSlots) {
            if (slot.body.getParent() != thread) continue;
            slot.speaker.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f);
            slot.speaker.setCompoundDrawablePadding(dp(5));
            LayoutParams nameLp = (LayoutParams) slot.speaker.getLayoutParams();
            nameLp.topMargin = dp(slot.firstInGroup ? 12 : 6);
            if (slot.user) {
                slot.speaker.setTextColor(floatingMuted);
                inlineIcons(slot.speaker, null, null);
            } else {
                slot.speaker.setTextColor(floatingAccent);
                inlineIcons(slot.speaker, icon(settings ? R.drawable.msg_theme : R.drawable.msg_msgbubble, 13, floatingAccent), null);
            }
            if (slot.receipt) {
                int fillStart = ColorUtils.blendARGB(panel, accent, darkTheme ? 0.09f : 0.045f);
                int fillEnd = ColorUtils.blendARGB(panel, page, darkTheme ? 0.18f : 0.08f);
                int rim = ColorUtils.blendARGB(panel, accent, darkTheme ? 0.36f : 0.28f);
                int rail = ColorUtils.blendARGB(accent, surfaceText, darkTheme ? 0.14f : 0.0f);
                slot.body.setBackground(railCard(fillStart, fillEnd, 18, rim, 0.9f, rail, sheenAlpha(0.85f)));
                int bodyInk = CustomUiDrawHelper.readableText(ink, fillStart);
                slot.body.setTextColor(bodyInk);
                recolorReceiptSpans(slot.body, slot.receiptHeadingEnd,
                        CustomUiDrawHelper.readableText(muted, fillStart),
                        CustomUiDrawHelper.readableText(accent, fillStart));
                continue;
            }
            float outer = dp(20);
            float tail = dp(7);
            boolean rtl = LocaleController.isRTL;
            if (slot.user) {
                int start = ColorUtils.blendARGB(panel, accent, darkTheme ? 0.26f : 0.16f);
                int end = ColorUtils.blendARGB(panel, accent, darkTheme ? 0.17f : 0.10f);
                int rim = ColorUtils.blendARGB(end, accent, darkTheme ? 0.44f : 0.34f);
                float br = rtl ? outer : tail;
                float bl = rtl ? tail : outer;
                slot.body.setBackground(frostedCard(start, end, outer, outer, br, bl, rim, 0.8f, sheenAlpha(0.75f)));
                slot.body.setPadding(dp(14), dp(10), dp(14), dp(10));
                int marginSide = dp(44);
                LayoutParams lp = (LayoutParams) slot.body.getLayoutParams();
                lp.leftMargin = rtl ? 0 : marginSide;
                lp.rightMargin = rtl ? marginSide : 0;
                lp.topMargin = dp(3);
                lp.bottomMargin = dp(4);
                slot.body.setTextColor(CustomUiDrawHelper.readableText(ink, start));
            } else {
                int start = ColorUtils.blendARGB(panel, surfaceText, darkTheme ? 0.035f : 0.0f);
                int end = ColorUtils.blendARGB(panel, page, darkTheme ? 0.18f : 0.10f);
                int rim = ColorUtils.blendARGB(panel, surfaceText, darkTheme ? 0.15f : 0.10f);
                float tl = (slot.firstInGroup && !rtl) ? tail : outer;
                float tr = (slot.firstInGroup && rtl) ? tail : outer;
                slot.body.setBackground(frostedCard(start, end, tl, tr, outer, outer, rim, 0.75f, sheenAlpha(0.78f)));
                slot.body.setPadding(dp(15), dp(10), dp(15), dp(10));
                int marginSide = dp(30);
                LayoutParams lp = (LayoutParams) slot.body.getLayoutParams();
                lp.leftMargin = rtl ? marginSide : 0;
                lp.rightMargin = rtl ? 0 : marginSide;
                lp.topMargin = dp(3);
                lp.bottomMargin = dp(5);
                slot.body.setTextColor(CustomUiDrawHelper.readableText(ink, darkTheme ? start : end));
            }
        }
    }

    private void updatePromptHint() {
        int key = settings
                ? (shortLabels ? R.string.LumaCloudAssistantGoalShort : R.string.LumaCloudAssistantSettingsHint)
                : (shortLabels ? R.string.LumaCloudAssistantAskShort : R.string.LumaCloudAssistantAsk);
        String hint = getString(key);
        if (!TextUtils.equals(prompt.getHint(), hint)) prompt.setHint(hint);
    }

    private boolean belowVisiblePane(View label) {
        return label != null && label.getParent() == thread && label.isLaidOut() && scroll.getHeight() > 0
                && label.getTop() + thread.getTop() >= scroll.getScrollY() + scroll.getHeight();
    }

    private void updateCatchUp() {
        if (catchUp == null) return;
        // A visibility change during ScrollView.onLayout can be swallowed by the parent traversal.
        if (isInLayout()) {
            if (!catchUpQueued) {
                catchUpQueued = true;
                postOnAnimation(catchUpTask);
            }
            return;
        }
        // Reserve a separate line: the shortcut never covers selectable message text.
        // If a software keyboard leaves little space, keep that space for the transcript.
        boolean roomy = readingPane.getHeight() >= Math.max(dp(150), catchUp.getMeasuredHeight() * 2 + dp(36));
        int visibility = roomy && belowVisiblePane(lastReply) ? VISIBLE : GONE;
        if (catchUp.getVisibility() != visibility) catchUp.setVisibility(visibility);
    }

    private boolean isSettlingChild(View child) {
        for (int i = 0; i < settlingCount; i++) {
            if (settlingViews[i] == child) return true;
        }
        return false;
    }

    private void startEntranceRange(int firstChild) {
        if (!isAttachedToWindow() || getWindowVisibility() != VISIBLE || !LumaMotion.canAnimateInteraction()) {
            return;
        }
        int total = thread.getChildCount();
        int start = Math.max(0, firstChild);
        if (start >= total) return;
        stopEntrance();
        int count = 0;
        for (int i = start; i < total && count < settlingViews.length; i++) {
            settlingViews[count++] = thread.getChildAt(i);
        }
        if (count == 0) return;
        settlingCount = count;
        entranceProgress = 0f;
        if (entranceAnimator == null) {
            entranceAnimator = ValueAnimator.ofFloat(0f, 1f);
            entranceAnimator.setDuration(ENTRANCE_MS);
            entranceAnimator.setInterpolator(ENTRANCE_EASE);
            entranceAnimator.addUpdateListener(anim -> {
                entranceProgress = (float) anim.getAnimatedValue();
                thread.invalidate();
            });
            entranceAnimator.addListener(new AnimatorListenerAdapter() {
                @Override public void onAnimationEnd(Animator animation) {
                    clearEntrance();
                }

                @Override public void onAnimationCancel(Animator animation) {
                    clearEntrance();
                }
            });
        }
        entranceAnimator.start();
    }

    private void stopEntrance() {
        if (entranceAnimator != null && entranceAnimator.isRunning()) {
            entranceAnimator.cancel();
        } else {
            clearEntrance();
        }
    }

    private void clearEntrance() {
        for (int i = 0; i < settlingCount; i++) settlingViews[i] = null;
        settlingCount = 0;
        entranceProgress = 1f;
        thread.invalidate();
    }

    @Override protected void onWindowVisibilityChanged(int visibility) {
        super.onWindowVisibilityChanged(visibility);
        if (visibility != VISIBLE) stopEntrance();
    }

    @Override protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        if (busy && thinkingView != null) thinkingView.start();
    }

    @Override protected void onDetachedFromWindow() {
        removeCallbacks(catchUpTask);
        catchUpQueued = false;
        stopEntrance();
        stopThinking();
        super.onDetachedFromWindow();
    }

    private void jumpToReply() {
        View label = lastReply;
        if (label == null || label.getParent() != thread) return;
        if (catchUp.hasFocus() && !isInTouchMode()) {
            int index = thread.indexOfChild(label);
            View answer = index >= 0 ? thread.getChildAt(index + 1) : null;
            if (answer != null) answer.requestFocus();
        }
        scroll.scrollTo(0, Math.max(0, thread.getTop() + label.getTop() - dp(8)));
        android.view.accessibility.AccessibilityManager accessibility =
                (android.view.accessibility.AccessibilityManager) getContext().getSystemService(Context.ACCESSIBILITY_SERVICE);
        if (accessibility != null && accessibility.isTouchExplorationEnabled()) {
            label.performAccessibilityAction(AccessibilityNodeInfo.ACTION_ACCESSIBILITY_FOCUS, null);
        }
    }

    private void updateSend() {
        boolean enabled = busy || AssistantConversations.hasPromptContent(prompt.getText());
        send.setEnabled(enabled);
        boolean offerIdeas = settings && hasHistory && !enabled;
        ideas.setVisibility(offerIdeas ? VISIBLE : GONE);
        send.setVisibility(offerIdeas ? GONE : VISIBLE);
        paintSendButton(false);
        boolean canStart = !busy && (!enabled || chosenStarter != null);
        for (TextView starter : starters) {
            boolean chosen = chosenStarter != null && TextUtils.equals(chosenStarter, starter.getText());
            if (starter.isEnabled() != canStart || starter.isSelected() != chosen) {
                starter.setEnabled(canStart);
                starter.setSelected(chosen);
                paintStarter(starter);
            }
        }
    }

    void showDiffSummary(String summary) {
        if (summary == null || summary.isEmpty()) {
            diffSummary.setVisibility(GONE);
            diffSummary.setText(null);
            syncUndoCardVisibility();
            return;
        }
        diffSummary.setText(summary);
        diffSummary.setVisibility(VISIBLE);
        paintUndoCard();
        syncUndoCardVisibility();
    }

    void status(CharSequence message) {
        CharSequence next = message == null ? "" : message;
        int visibility = TextUtils.isEmpty(next) ? GONE : VISIBLE;
        if (status.getVisibility() == visibility && TextUtils.equals(status.getText(), next)) return;
        status.setText(next);
        status.setVisibility(visibility);
        paintStatus();
        if (compact && visibility == VISIBLE) {
            status.post(() -> {
                if (compact && status.getVisibility() == VISIBLE && TextUtils.equals(status.getText(), next)) {
                    scroll.scrollTo(0, notices.getTop());
                }
            });
        }
    }

    private void welcome() {
        TextView title = text(25);
        title.setGravity(startEdge() | Gravity.CENTER_VERTICAL);
        title.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        title.setText(getString(settings ? R.string.LumaCloudAssistantSettingsTitle : R.string.LumaCloudAssistantEmptyChat));
        thread.addView(title, margins(MATCH_PARENT, 4, 12, 4, 8));
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) title.setAccessibilityHeading(true);
        title.setCompoundDrawablePadding(dp(10));

        TextView subtitle = text(15);
        subtitle.setGravity(startEdge());
        subtitle.setLineSpacing(dp(2), 1f);
        subtitle.setText(getString(settings ? R.string.LumaCloudAssistantSettingsNote : R.string.LumaCloudAssistantChatNote));
        thread.addView(subtitle, margins(MATCH_PARENT, 4, 0, 4, 16));

        TextView examples = text(13);
        examples.setText(getString(R.string.LumaCloudAssistantExamples));
        examples.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) examples.setAccessibilityHeading(true);
        thread.addView(examples, margins(MATCH_PARENT, 4, 4, 4, 2));
        sample(settings ? R.string.LumaCloudAssistantSampleSettings : R.string.LumaCloudAssistantSampleChat);
        sample(settings ? R.string.LumaCloudAssistantSampleStyle : R.string.LumaCloudAssistantSampleIdeas);
    }

    /** A local editor shortcut, including for chats that no longer show the welcome card. */
    private void showExamples() {
        if (!settings || busy || !hasHistory || AssistantConversations.hasPromptContent(prompt.getText())
                || !isAttachedToWindow() || host.getParentActivity() == null) return;
        long user = shownIdentity, conversation = shownConversation;
        String[] samples = {getString(R.string.LumaCloudAssistantSampleSettings), getString(R.string.LumaCloudAssistantSampleStyle)};
        host.showDialog(new AlertDialog.Builder(host.getParentActivity(), host.getResourceProvider())
                .setTitle(getString(R.string.LumaCloudAssistantIdeasTitle))
                .setItems(samples, (dialog, index) -> {
                    if (index >= 0 && index < samples.length && settings && !busy && isAttachedToWindow()
                            && user == shownIdentity && conversation == shownConversation
                            && !AssistantConversations.hasPromptContent(prompt.getText())) {
                        fillStarter(samples[index]);
                    }
                }).setNegativeButton(getString(R.string.Cancel), null).create());
    }

    private void fillStarter(String text) {
        if (busy) return;
        if (!AssistantConversations.hasPromptContent(prompt.getText()) || chosenStarter != null) {
            chosenStarter = text;
            prompt.setText(chosenStarter);
            prompt.setSelection(prompt.length());
        }
        prompt.requestFocus();
        AndroidUtilities.showKeyboard(prompt);
    }

    private void sample(int label) {
        TextView suggestion = button(label, () -> fillStarter(getString(label)));
        starters.add(suggestion);
        suggestion.setEnabled(!busy && (chosenStarter != null || !AssistantConversations.hasPromptContent(prompt.getText())));
        suggestion.setSelected(chosenStarter != null && TextUtils.equals(chosenStarter, suggestion.getText()));
        suggestion.setGravity(startEdge() | Gravity.CENTER_VERTICAL);
        suggestion.setTypeface(Typeface.DEFAULT, Typeface.NORMAL);
        suggestion.setMinHeight(dp(50));
        suggestion.setLineSpacing(dp(2.5f), 1f);
        suggestion.setPaddingRelative(dp(15), dp(12), dp(12), dp(12));
        suggestion.setCompoundDrawablePadding(dp(11));
        attachPressBounce(suggestion);
        thread.addView(suggestion, margins(MATCH_PARENT, 0, 6, 0, 0));
        colors.add(() -> paintStarter(suggestion));
    }

    private void paintStarter(TextView suggestion) {
        boolean enabled = suggestion.isEnabled(), chosen = suggestion.isSelected();
        int fill = chosen ? ColorUtils.blendARGB(panel, accent, darkTheme ? 0.19f : 0.13f)
                : ColorUtils.blendARGB(panel, surfaceText, darkTheme ? 0.035f : 0.015f);
        int fillEnd = ColorUtils.blendARGB(fill, page, darkTheme ? 0.16f : 0.06f);
        int stroke = chosen ? ColorUtils.blendARGB(panel, accent, darkTheme ? 0.48f : 0.36f)
                : ColorUtils.blendARGB(edge, accent, darkTheme ? 0.12f : 0.08f);
        Drawable card = frostedCard(fill, fillEnd, 16, stroke, chosen ? 1.1f : 0.75f, sheenAlpha(0.75f));
        suggestion.setBackground(new RippleDrawable(
                ColorStateList.valueOf(ColorUtils.setAlphaComponent(accent, 44)), card, pill(Color.WHITE, 16)));
        suggestion.setTextColor(CustomUiDrawHelper.readableText(enabled ? ink : muted, fill));
        int accentInk = CustomUiDrawHelper.readableText(accent, fill);
        int dotColor = enabled
                ? ColorUtils.setAlphaComponent(accentInk, chosen ? 235 : 155)
                : ColorUtils.setAlphaComponent(muted, 76);
        GradientDrawable dot = new GradientDrawable();
        dot.setShape(GradientDrawable.OVAL);
        dot.setColor(dotColor);
        dot.setBounds(0, 0, dp(6), dp(6));

        int haloColor = chosen
                ? ColorUtils.setAlphaComponent(accent, darkTheme ? 64 : 44)
                : enabled
                ? ColorUtils.setAlphaComponent(accent, darkTheme ? 34 : 22)
                : ColorUtils.setAlphaComponent(surfaceText, darkTheme ? 16 : 12);
        int haloSurface = ColorUtils.compositeColors(haloColor, fill);
        int badgeInk = enabled ? CustomUiDrawHelper.readableText(accent, haloSurface)
                : ColorUtils.setAlphaComponent(muted, 115);
        Drawable glyph = icon(chosen ? R.drawable.msg_edit : R.drawable.msg_add, 15, badgeInk);
        Drawable trailing = null;
        if (glyph != null) {
            GradientDrawable halo = new GradientDrawable();
            halo.setShape(GradientDrawable.OVAL);
            halo.setColor(haloColor);
            LayerDrawable badge = new LayerDrawable(new Drawable[]{halo, glyph});
            badge.setLayerInset(1, dp(6), dp(6), dp(6), dp(6));
            badge.setBounds(0, 0, dp(27), dp(27));
            trailing = badge;
        }
        inlineIcons(suggestion, dot, trailing);
    }

    /** Format a locally generated setup diff inside a glass card. Copied and spoken text remains identical. */
    private int styleReceipt(TextView body, String message, int headingEnd) {
        SpannableString text = new SpannableString(message);
        int flags = Spanned.SPAN_EXCLUSIVE_EXCLUSIVE;
        text.setSpan(new StyleSpan(Typeface.BOLD), 0, headingEnd, flags);
        text.setSpan(new RelativeSizeSpan(1.04f), 0, headingEnd, flags);
        int start = headingEnd + 1, count = 0;
        while (start < message.length() && message.startsWith("• ", start)) {
            count++;
            int end = message.indexOf('\n', start);
            if (end < 0) end = message.length();
            int arrow = message.indexOf(" → ", start);
            if (arrow > start && arrow + 3 < end) {
                text.setSpan(new StyleSpan(Typeface.BOLD), arrow, end, flags);
            } else {
                int separator = message.lastIndexOf(" · ", end);
                if (separator > start && separator + 3 < end) {
                    text.setSpan(new StyleSpan(Typeface.BOLD), separator + 3, end, flags);
                }
            }
            start = end + 1;
        }
        text.setSpan(new LeadingMarginSpan.Standard(0, dp(14)), headingEnd + 1,
                Math.min(start, message.length()), flags);
        body.setText(text);
        body.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 14f);
        body.setLineSpacing(dp(5), 1f);
        body.setPaddingRelative(dp(18), dp(13), dp(15), dp(13));
        body.setLayoutParams(margins(MATCH_PARENT, 0, 4, 0, 6));
        return count;
    }

    private static void recolorReceiptSpans(TextView body, int headingEnd, int mutedInk, int accentInk) {
        CharSequence raw = body.getText();
        if (!(raw instanceof SpannableString text)) return;
        ForegroundColorSpan[] old = text.getSpans(0, text.length(), ForegroundColorSpan.class);
        for (ForegroundColorSpan span : old) text.removeSpan(span);
        String message = text.toString();
        int flags = Spanned.SPAN_EXCLUSIVE_EXCLUSIVE;
        int start = headingEnd + 1;
        while (start < message.length() && message.startsWith("• ", start)) {
            int end = message.indexOf('\n', start);
            if (end < 0) end = message.length();
            int arrow = message.indexOf(" → ", start);
            if (arrow > start && arrow + 3 < end) {
                int colon = message.indexOf(": ", start);
                if (colon > start && colon + 2 < arrow) {
                    text.setSpan(new ForegroundColorSpan(mutedInk), colon + 2, arrow, flags);
                }
                text.setSpan(new ForegroundColorSpan(accentInk), arrow, arrow + 3, flags);
            }
            start = end + 1;
        }
        body.invalidate();
    }

    private void bubble(boolean user, String message) {
        TextView speaker = text(13);
        speaker.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) speaker.setAccessibilityHeading(true);
        speaker.setText(getString(user ? R.string.LumaCloudAssistantYou : R.string.LumaCloudAssistantTitle));
        LayoutParams name = margins(WRAP_CONTENT, user ? 0 : 4, 8, user ? 4 : 0, 0);
        name.gravity = user ? endEdge() : startEdge();
        thread.addView(speaker, name);

        TextView body = text(16);
        body.setText(message);
        body.setTextIsSelectable(true);
        body.setLineSpacing(dp(2), 1f);
        body.setPadding(user ? dp(14) : dp(4), user ? dp(9) : dp(3), user ? dp(14) : dp(4), user ? dp(9) : dp(3));
        LayoutParams params = margins(WRAP_CONTENT, user ? 32 : 0, 3, 0, 4);
        params.gravity = user ? endEdge() : startEdge();
        thread.addView(body, params);
        // Retained for test_assistant_open.py, which extracts bubble() standalone; render() pops this entry.
        colors.add(() -> {
            int fill = user ? ColorUtils.blendARGB(page, accent, .14f) : page;
            if (user) body.setBackground(outlined(fill, 20, ColorUtils.blendARGB(fill, accent, .20f)));
            body.setTextColor(user ? CustomUiDrawHelper.readableText(ink, fill) : floatingInk);
        });
    }

    /** Zero-allocation pulsing reply indicator cleanly canceled on completion or detach. */
    private static final class ThinkingDotsView extends View {
        private static final int CYCLE_MS = 1080;
        private final Paint fillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint sheenPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint strokePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint dotPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF cardRect = new RectF();
        private final RectF sheenRect = new RectF();
        private final Path cardPath = new Path();
        private final Path sheenPath = new Path();
        private final float[] outerRadii = new float[8];
        private final float[] sheenRadii = new float[8];
        private LinearGradient fillShader, sheenShader;
        private ValueAnimator animator;
        private float phase;
        private int fillStart, fillEnd, rimColor, dotColor, sheenTop;
        private boolean rtl, shaderDirty = true;

        ThinkingDotsView(Context context) {
            super(context);
            strokePaint.setStyle(Paint.Style.STROKE);
            strokePaint.setStrokeWidth(Math.max(1f, dpf2(0.75f)));
            setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        }

        void setStyle(int start, int end, int rim, int dot, int sheenAlpha, boolean isRtl) {
            if (fillStart == start && fillEnd == end && rimColor == rim && dotColor == dot
                    && sheenTop == sheenAlpha && rtl == isRtl) {
                return;
            }
            fillStart = start;
            fillEnd = end;
            rimColor = rim;
            dotColor = dot;
            sheenTop = sheenAlpha;
            rtl = isRtl;
            strokePaint.setColor(rimColor);
            shaderDirty = true;
            rebuildShaders();
            invalidate();
        }

        private void rebuildShaders() {
            int w = getWidth(), h = getHeight();
            if (w <= 0 || h <= 0) return;
            float stroke = strokePaint.getStrokeWidth();
            float inset = stroke * 0.5f;
            float outer = dp(19);
            float tail = dp(7);
            float tl = rtl ? outer : tail;
            float tr = rtl ? tail : outer;
            outerRadii[0] = outerRadii[1] = tl;
            outerRadii[2] = outerRadii[3] = tr;
            outerRadii[4] = outerRadii[5] = outerRadii[6] = outerRadii[7] = outer;
            cardRect.set(inset, inset, w - inset, h - inset);
            cardPath.rewind();
            cardPath.addRoundRect(cardRect, outerRadii, Path.Direction.CW);

            float stl = Math.max(0f, tl - stroke);
            float str = Math.max(0f, tr - stroke);
            sheenRadii[0] = sheenRadii[1] = stl;
            sheenRadii[2] = sheenRadii[3] = str;
            sheenRadii[4] = sheenRadii[5] = sheenRadii[6] = sheenRadii[7] = 0f;
            sheenRect.set(stroke, stroke, w - stroke, h - stroke);
            sheenPath.rewind();
            sheenPath.addRoundRect(sheenRect, sheenRadii, Path.Direction.CW);

            fillShader = new LinearGradient(0f, 0f, w, h, fillStart, fillEnd, Shader.TileMode.CLAMP);
            fillPaint.setShader(fillShader);
            sheenShader = sheenTop > 0 ? new LinearGradient(0f, stroke, 0f, h * 0.58f,
                    Color.argb(sheenTop, 255, 255, 255), 0x00FFFFFF, Shader.TileMode.CLAMP) : null;
            sheenPaint.setShader(sheenShader);
            shaderDirty = false;
        }

        void start() {
            if (!isAttachedToWindow() || getWindowVisibility() != VISIBLE || !LumaMotion.canAnimateInteraction()) {
                stop();
                phase = 0.25f;
                invalidate();
                return;
            }
            if (animator != null && animator.isRunning()) return;
            if (animator == null) {
                animator = ValueAnimator.ofFloat(0f, 1f);
                animator.setDuration(CYCLE_MS);
                animator.setRepeatCount(ValueAnimator.INFINITE);
                animator.setInterpolator(new LinearInterpolator());
                animator.addUpdateListener(anim -> {
                    phase = (float) anim.getAnimatedValue();
                    invalidate();
                });
            }
            animator.start();
        }

        void stop() {
            if (animator != null) {
                animator.cancel();
                animator = null;
            }
        }

        @Override protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
            setMeasuredDimension(resolveSize(dp(64), widthMeasureSpec), resolveSize(dp(38), heightMeasureSpec));
        }

        @Override protected void onSizeChanged(int w, int h, int oldw, int oldh) {
            super.onSizeChanged(w, h, oldw, oldh);
            shaderDirty = true;
            rebuildShaders();
        }

        @Override protected void onDraw(Canvas canvas) {
            if (shaderDirty) rebuildShaders();
            canvas.drawPath(cardPath, fillPaint);
            if (sheenShader != null) canvas.drawPath(sheenPath, sheenPaint);
            canvas.drawPath(cardPath, strokePaint);

            float cx = getWidth() * 0.5f;
            float cy = getHeight() * 0.5f;
            float spacing = dpf2(12f);
            float baseRadius = dpf2(3.4f);
            float lift = dpf2(2.6f);
            for (int i = 0; i < 3; i++) {
                float p = phase - i * 0.17f;
                p -= (float) Math.floor(p);
                float wave = (float) (0.5 - 0.5 * Math.cos(p * Math.PI * 2.0));
                float alpha = 0.34f + 0.66f * wave;
                float radius = baseRadius * (0.86f + 0.18f * wave);
                dotPaint.setColor(dotColor);
                dotPaint.setAlpha(Math.round(alpha * 255f));
                int index = rtl ? (2 - i) : i;
                canvas.drawCircle(cx + (index - 1) * spacing, cy - lift * (wave - 0.35f), radius, dotPaint);
            }
        }

        @Override protected void onWindowVisibilityChanged(int visibility) {
            super.onWindowVisibilityChanged(visibility);
            if (visibility == VISIBLE) start();
            else stop();
        }

        @Override protected void onAttachedToWindow() {
            super.onAttachedToWindow();
            start();
        }

        @Override protected void onDetachedFromWindow() {
            stop();
            super.onDetachedFromWindow();
        }
    }
}
