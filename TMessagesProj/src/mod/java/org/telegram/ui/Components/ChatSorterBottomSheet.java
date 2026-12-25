package org.telegram.ui.Components;

import static org.telegram.messenger.AndroidUtilities.dp;

import android.app.Activity;
import android.content.Context;
import android.graphics.Color;
import android.graphics.PorterDuff;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.InsetDrawable;
import android.graphics.drawable.LayerDrawable;
import android.graphics.drawable.StateListDrawable;
import android.os.Build;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.core.graphics.ColorUtils;
import androidx.core.widget.NestedScrollView;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.R;
import org.telegram.messenger.forkgram.CustomUiConfig;
import org.telegram.messenger.forkgram.SmartChatSorter;
import org.telegram.ui.ActionBar.BaseFragment;
import org.telegram.ui.ActionBar.BottomSheet;
import org.telegram.ui.ActionBar.Theme;

import java.util.ArrayList;

/**
 * Native Telegram BottomSheet for sorting rarely visited channels into a dedicated folder.
 */
public class ChatSorterBottomSheet extends BottomSheet {

    private final BaseFragment parentFragment;
    private BaseFragment.AttachedSheet delegatedSheet;
    private final int currentAccount;

    private final TextView subtitleView;
    private final OptionSelector modes;
    private final NestedScrollView listScroll;
    private final LinearLayout listContainer;
    private final ArrayList<CheckBox2> candidateChecks = new ArrayList<>();
    private final ArrayList<GradientDrawable> candidateRowFills = new ArrayList<>();
    private TextView clearSelectionButton;
    private final TextView sortActionButton;
    private final GradientDrawable sortButtonBg = new GradientDrawable();
    private final LayerDrawable sortButtonActiveDrawable;
    private final int cardSurface;
    private final boolean darkTheme;

    private int currentMode = SmartChatSorter.MODE_SMART;
    private boolean muteEnabled = true;
    private boolean hideFromMainEnabled = true;
    private boolean applying = false;
    private boolean sortButtonActiveVisual;
    private ArrayList<SmartChatSorter.Candidate> candidates = new ArrayList<>();

    public ChatSorterBottomSheet(BaseFragment fragment) {
        super(fragment.getParentActivity(), false);
        this.parentFragment = fragment;
        this.currentAccount = fragment.getCurrentAccount();

        Context context = fragment.getParentActivity();
        DialogCapturePolicy.inherit(this, context);
        fixNavigationBar();

        darkTheme = Theme.isCurrentThemeDark();
        int textPrimary = Theme.getColor(Theme.key_dialogTextBlack);
        int surface = Theme.getColor(Theme.key_dialogBackground);
        cardSurface = darkTheme
                ? ColorUtils.blendARGB(surface, Color.WHITE, 0.048f)
                : ColorUtils.blendARGB(surface, Theme.getColor(Theme.key_windowBackgroundGray), 0.68f);
        int textSecondary = CustomUiDrawHelper.readableText(Theme.getColor(Theme.key_dialogTextGray3), surface);
        int rawAccent = accentColor();
        int actionFill = CustomUiDrawHelper.actionColor(rawAccent, surface);
        int actionInk = CustomUiDrawHelper.contrastText(actionFill);
        int dividerColor = ColorUtils.setAlphaComponent(darkTheme ? Color.WHITE : Color.BLACK, darkTheme ? 20 : 16);
        boolean sheetDrawsHandle = CustomUiConfig.isCustomMode() && CustomUiConfig.isSheetDragHandle();

        sortButtonBg.setCornerRadius(dp(14));
        sortButtonActiveDrawable = new LayerDrawable(new Drawable[]{
                sortButtonBg,
                Theme.getRoundRectSelectorDrawable(dp(14), ColorUtils.setAlphaComponent(actionInk, 44))
        });

        LinearLayout root = new LinearLayout(context);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setLayoutDirection(LocaleController.isRTL ? View.LAYOUT_DIRECTION_RTL : View.LAYOUT_DIRECTION_LTR);
        root.setPadding(dp(16), dp(sheetDrawsHandle ? 6 : 2), dp(16), dp(18));

        if (!sheetDrawsHandle) {
            View grabber = new View(context);
            grabber.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            GradientDrawable pill = new GradientDrawable();
            pill.setCornerRadius(dp(2));
            pill.setColor(ColorUtils.setAlphaComponent(darkTheme ? Color.WHITE : Color.BLACK, darkTheme ? 72 : 42));
            grabber.setBackground(pill);
            root.addView(grabber, LayoutHelper.createLinear(36, 4, Gravity.CENTER_HORIZONTAL, 0, 4, 0, 8));
        }

        // Title & Subtitle
        TextView titleView = new TextView(context);
        titleView.setText(LocaleController.getString(R.string.ChatSorterTitle));
        titleView.setTextColor(textPrimary);
        titleView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 19.5f);
        titleView.setTypeface(AndroidUtilities.bold());
        titleView.setGravity(LayoutHelper.getAbsoluteGravityStart());
        ModSheetAccessibility.bindTitle(titleView, this);
        root.addView(titleView, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 2, 0, 2, 2));

        subtitleView = new TextView(context);
        subtitleView.setTextColor(textSecondary);
        subtitleView.setGravity(LayoutHelper.getAbsoluteGravityStart());
        subtitleView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f);
        root.addView(subtitleView, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 2, 0, 2, 12));

        modes = new OptionSelector(context, mode -> chooseMode(context, mode),
                R.string.ChatSorterModeGentle, R.string.ChatSorterModeSmart, R.string.ChatSorterModeStrict);
        root.addView(modes, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 0, 0, 12));

        // Keep the list bounded; the whole sheet also scrolls on short displays or at larger font scales.
        listScroll = new NestedScrollView(context) {
            @Override
            protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
                int maxH = dp(236);
                int mode = MeasureSpec.getMode(heightMeasureSpec);
                int size = MeasureSpec.getSize(heightMeasureSpec);
                int capped = (mode == MeasureSpec.UNSPECIFIED) ? maxH : Math.min(size, maxH);
                super.onMeasure(widthMeasureSpec, MeasureSpec.makeMeasureSpec(capped, MeasureSpec.AT_MOST));
            }
        };
        listScroll.setVerticalScrollBarEnabled(false);
        listScroll.setOverScrollMode(View.OVER_SCROLL_IF_CONTENT_SCROLLS);
        GradientDrawable listBg = cardDrawable(cardSurface, darkTheme);
        listScroll.setBackground(listBg);
        listScroll.setClipToOutline(true);

        listContainer = new LinearLayout(context);
        listContainer.setOrientation(LinearLayout.VERTICAL);
        listContainer.setPadding(dp(8), dp(6), dp(8), dp(6));
        listScroll.addView(listContainer, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));
        root.addView(listScroll, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 0, 0, 12));

        // Native Telegram Switch rows inside an elevated card
        LinearLayout optionsCard = new LinearLayout(context);
        optionsCard.setOrientation(LinearLayout.VERTICAL);
        optionsCard.setBackground(cardDrawable(cardSurface, darkTheme));
        optionsCard.setClipToOutline(true);

        Switch muteSwitch = new Switch(context);
        muteSwitch.setChecked(muteEnabled, false);
        optionsCard.addView(createSwitchRow(context, R.drawable.msg_mute, R.string.ChatSorterOptionMute, muteSwitch, () -> {
            muteEnabled = !muteEnabled;
            muteSwitch.setChecked(muteEnabled, true);
        }), LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));

        View div = new View(context);
        div.setBackgroundColor(dividerColor);
        LinearLayout.LayoutParams divParams = new LinearLayout.LayoutParams(LayoutHelper.MATCH_PARENT, 1);
        divParams.setMarginStart(dp(54));
        divParams.setMarginEnd(dp(14));
        optionsCard.addView(div, divParams);

        Switch hideSwitch = new Switch(context);
        hideSwitch.setChecked(hideFromMainEnabled, false);
        optionsCard.addView(createSwitchRow(context, R.drawable.msg_folders, R.string.ChatSorterOptionHideMain, hideSwitch, () -> {
            hideFromMainEnabled = !hideFromMainEnabled;
            hideSwitch.setChecked(hideFromMainEnabled, true);
        }), LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));
        root.addView(optionsCard, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 0, 0, 14));

        // Primary native button
        sortActionButton = actionButton(context, 15, actionInk);
        sortActionButton.setMinHeight(dp(50));
        sortActionButton.setOnClickListener(v -> onSortClicked());
        root.addView(sortActionButton, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));

        // Restore button if folder currently contains channels
        int prevSorted = SmartChatSorter.getPreviouslySortedCount(currentAccount);
        if (prevSorted > 0) {
            int restoreFill = ColorUtils.blendARGB(surface, rawAccent, darkTheme ? 0.16f : 0.10f);
            int restoreInk = CustomUiDrawHelper.readableText(rawAccent, restoreFill);
            TextView restoreBtn = actionButton(context, 14.5f, restoreInk);
            restoreBtn.setText(LocaleController.formatString(R.string.ChatSorterRestoreBtn, prevSorted));
            restoreBtn.setTextColor(restoreInk);
            GradientDrawable restoreBg = new GradientDrawable();
            restoreBg.setCornerRadius(dp(14));
            restoreBg.setColor(restoreFill);
            restoreBg.setStroke(Math.max(1, dp(0.75f)), ColorUtils.setAlphaComponent(rawAccent, darkTheme ? 64 : 44));
            restoreBtn.setBackground(new LayerDrawable(new Drawable[]{
                    restoreBg,
                    Theme.getRoundRectSelectorDrawable(dp(14), ColorUtils.setAlphaComponent(restoreInk, 44))
            }));
            restoreBtn.setOnClickListener(v -> {
                if (!canEditSelection(v, candidates)) return;
                int restored = SmartChatSorter.restoreSortedChannels(parentFragment);
                if (restored > 0 && parentFragment.getParentActivity() != null) {
                    Toast.makeText(parentFragment.getParentActivity(),
                            LocaleController.formatString(R.string.ChatSorterRestoredToast, restored),
                            Toast.LENGTH_SHORT).show();
                }
                dismiss();
            });
            root.addView(restoreBtn, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 8, 0, 0));
        }

        NestedScrollView sheet = new NestedScrollView(context);
        sheet.setVerticalScrollBarEnabled(false);
        sheet.addView(root, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));
        // Let nested scrolling consume downward drags before BottomSheet considers dismissal.
        setCanDismissWithSwipe(false);
        setCustomView(sheet);
        updateModeButtons();
        rescanAndBind(context);
    }

    private static GradientDrawable cardDrawable(int fill, boolean dark) {
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(fill);
        bg.setCornerRadius(dp(18));
        bg.setStroke(Math.max(1, dp(0.75f)),
                ColorUtils.setAlphaComponent(dark ? Color.WHITE : Color.BLACK, dark ? 34 : 20));
        return bg;
    }

    private static void focusOutline(View view, int color) {
        view.setFocusable(true);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) view.setDefaultFocusHighlightEnabled(false);
        GradientDrawable ring = new GradientDrawable();
        ring.setCornerRadius(dp(11));
        ring.setStroke(dp(2), color);
        StateListDrawable outline = new StateListDrawable();
        outline.addState(new int[]{android.R.attr.state_enabled, android.R.attr.state_focused},
                new InsetDrawable(ring, dp(2)));
        view.setForeground(outline);
    }

    private static TextView actionButton(Context context, float size, int focusColor) {
        TextView button = new TextView(context) {
            @Override
            public void setPressed(boolean pressed) {
                super.setPressed(pressed);
                if (isEnabled()) CustomUiDrawHelper.applyPressBounce(this, pressed);
            }

            @Override
            public CharSequence getAccessibilityClassName() {
                return Button.class.getName();
            }
        };
        button.setTextSize(TypedValue.COMPLEX_UNIT_SP, size);
        button.setTypeface(AndroidUtilities.bold());
        button.setGravity(Gravity.CENTER);
        button.setMinHeight(dp(48));
        button.setPadding(dp(10), dp(8), dp(10), dp(8));
        focusOutline(button, focusColor);
        return button;
    }

    private int accentColor() {
        return CustomUiConfig.getEffectiveAccent(Theme.getColor(Theme.key_featuredStickers_addButton));
    }

    private void applyCandidateRowTint(GradientDrawable fill, boolean selected, int accent) {
        if (selected) {
            fill.setColor(ColorUtils.setAlphaComponent(accent, darkTheme ? 28 : 18));
            fill.setStroke(Math.max(1, dp(0.65f)), ColorUtils.setAlphaComponent(accent, darkTheme ? 58 : 38));
        } else {
            fill.setColor(Color.TRANSPARENT);
            fill.setStroke(0, Color.TRANSPARENT);
        }
    }

    private AppearanceRow createSwitchRow(Context context, int icon, int title, Switch sw, Runnable onToggle) {
        AppearanceRow row = new AppearanceRow(context, icon, title, sw, () -> {
            if (!canEditSelection(sw, candidates)) return;
            sortActionButton.cancelPendingInputEvents();
            onToggle.run();
        });
        row.refresh(accentColor(), cardSurface,
                Theme.getColor(Theme.key_dialogTextBlack),
                CustomUiDrawHelper.readableText(Theme.getColor(Theme.key_dialogTextGray3), cardSurface));
        return row;
    }

    private void chooseMode(Context context, int mode) {
        if (currentMode == mode || !canEditSelection(modes, candidates)) return;
        currentMode = mode;
        updateModeButtons();
        rescanAndBind(context);
    }

    private void updateModeButtons() {
        modes.refresh(currentMode, accentColor(), Theme.getColor(Theme.key_dialogBackground));
    }

    private void rescanAndBind(Context context) {
        ArrayList<SmartChatSorter.Candidate> scanned = SmartChatSorter.scanRareChannels(currentAccount, currentMode);
        candidates = scanned != null ? scanned : new ArrayList<>();
        if (clearSelectionButton != null) {
            clearSelectionButton.cancelPendingInputEvents();
            clearSelectionButton.setOnClickListener(null);
            clearSelectionButton = null;
        }
        candidateChecks.clear();
        candidateRowFills.clear();
        listContainer.removeAllViews();
        listScroll.scrollTo(0, 0);

        if (candidates.isEmpty()) {
            subtitleView.setText(LocaleController.formatString(R.string.ChatSorterFoundSub, 0));
            listContainer.addView(createEmptyStateCard(context),
                    LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 2, 4, 2, 4));
        } else {
            subtitleView.setText(LocaleController.formatString(R.string.ChatSorterFoundSub, candidates.size()));
            clearSelectionButton = createClearSelection(context, candidates);
            listContainer.addView(clearSelectionButton, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));
            View headerDiv = new View(context);
            headerDiv.setBackgroundColor(ColorUtils.setAlphaComponent(darkTheme ? Color.WHITE : Color.BLACK, darkTheme ? 20 : 14));
            headerDiv.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            listContainer.addView(headerDiv, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, 1, 10, 2, 10, 4));
            for (int i = 0; i < candidates.size(); i++) {
                SmartChatSorter.Candidate c = candidates.get(i);
                int bottom = i < candidates.size() - 1 ? 2 : 0;
                listContainer.addView(createCandidateRow(context, c),
                        LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 0, 0, bottom));
            }
        }
        updateSortButton();
    }

    @Override
    protected void onStart() {
        super.onStart();
        // An attached sheet can present this dialog without setting BaseFragment.visibleDialog.
        delegatedSheet = parentFragment.getVisibleDialog() == this ? null : parentFragment.getLastSheet();
    }

    @Override
    public void dismissInternal() {
        delegatedSheet = null;
        super.dismissInternal();
    }

    private boolean canEditSelection(View source, ArrayList<SmartChatSorter.Candidate> bound) {
        return !applying && candidates == bound && source.isEnabled() && hasCurrentOwner(source);
    }

    private boolean hasCurrentOwner(View source) {
        Activity owner = parentFragment.getParentActivity();
        boolean current = parentFragment.getVisibleDialog() == this
                || (delegatedSheet != null && delegatedSheet == parentFragment.getLastSheet());
        return current && source.isShown()
                && isShowing() && !isDismissed() && source.hasWindowFocus()
                && !parentFragment.isFinished && !parentFragment.isPaused()
                && parentFragment.getCurrentAccount() == currentAccount
                && owner != null && owner == AndroidUtilities.findActivity(getContext())
                && !owner.isFinishing() && !owner.isDestroyed();
    }

    private View createEmptyStateCard(Context context) {
        int accent = accentColor();
        int innerFill = ColorUtils.blendARGB(cardSurface, darkTheme ? Color.WHITE : accent, darkTheme ? 0.032f : 0.028f);

        LinearLayout card = new LinearLayout(context);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setGravity(Gravity.CENTER_HORIZONTAL);
        card.setPadding(dp(20), dp(22), dp(20), dp(22));
        GradientDrawable cardBg = new GradientDrawable();
        cardBg.setCornerRadius(dp(14));
        cardBg.setColor(innerFill);
        cardBg.setStroke(Math.max(1, dp(0.75f)),
                ColorUtils.setAlphaComponent(accent, darkTheme ? 48 : 34));
        card.setBackground(cardBg);

        ImageView badge = new ImageView(context);
        badge.setImageResource(R.drawable.msg_folders_read);
        badge.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
        badge.setPadding(dp(11), dp(11), dp(11), dp(11));
        badge.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        int badgeFill = ColorUtils.blendARGB(innerFill, accent, darkTheme ? 0.16f : 0.11f);
        GradientDrawable badgeBg = new GradientDrawable();
        badgeBg.setCornerRadius(dp(15));
        badgeBg.setColor(badgeFill);
        badgeBg.setStroke(Math.max(1, dp(0.75f)),
                ColorUtils.setAlphaComponent(accent, darkTheme ? 74 : 50));
        badge.setBackground(badgeBg);
        badge.setColorFilter(CustomUiDrawHelper.readableText(accent, badgeFill), PorterDuff.Mode.SRC_IN);
        card.addView(badge, LayoutHelper.createLinear(48, 48, Gravity.CENTER_HORIZONTAL, 0, 0, 0, 12));

        TextView emptyTitle = new TextView(context);
        emptyTitle.setText(LocaleController.getString(R.string.ChatSorterEmptySub));
        emptyTitle.setTextColor(CustomUiDrawHelper.readableText(Theme.getColor(Theme.key_dialogTextBlack), innerFill));
        emptyTitle.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f);
        emptyTitle.setTypeface(AndroidUtilities.bold());
        emptyTitle.setGravity(Gravity.CENTER);
        card.addView(emptyTitle, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 0, 0, 4));

        TextView emptyBody = new TextView(context);
        emptyBody.setText(LocaleController.getString(R.string.ChatSorterEmptyText));
        emptyBody.setTextColor(CustomUiDrawHelper.readableText(Theme.getColor(Theme.key_dialogTextGray3), innerFill));
        emptyBody.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f);
        emptyBody.setLineSpacing(dp(2), 1f);
        emptyBody.setGravity(Gravity.CENTER);
        card.addView(emptyBody, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));
        return card;
    }

    private TextView createClearSelection(Context context, ArrayList<SmartChatSorter.Candidate> bound) {
        int ink = CustomUiDrawHelper.readableText(accentColor(), cardSurface);
        TextView button = actionButton(context, 14, ink);
        button.setText(LocaleController.getString(R.string.ChatSorterClearSelection));
        button.setBackground(Theme.getRoundRectSelectorDrawable(dp(12), Theme.getColor(Theme.key_listSelector)));
        button.setOnClickListener(v -> {
            // Operate on this preview only. A delayed tap must not clear a newer scan.
            if (v != clearSelectionButton || !canEditSelection(v, bound) || bound.size() != candidateChecks.size()) return;
            boolean keyboard = v.isFocused() && !v.isInTouchMode();
            int accent = accentColor();
            for (int i = 0; i < bound.size(); i++) {
                SmartChatSorter.Candidate candidate = bound.get(i);
                if (!candidate.selected) continue;
                candidate.selected = false;
                candidateChecks.get(i).setChecked(false, false);
                if (i < candidateRowFills.size()) {
                    applyCandidateRowTint(candidateRowFills.get(i), false, accent);
                }
            }
            updateSortButton();
            if (keyboard) {
                for (int i = 1; i < listContainer.getChildCount(); i++) {
                    View child = listContainer.getChildAt(i);
                    if (child.isFocusable()) {
                        child.requestFocus();
                        break;
                    }
                }
            }
        });
        return button;
    }

    private View createCandidateRow(Context context, SmartChatSorter.Candidate c) {
        ArrayList<SmartChatSorter.Candidate> bound = candidates;
        BackupImageView avatar = new BackupImageView(context);
        TextView nameTv = new TextView(context);
        LinearLayout row = new LinearLayout(context) {
            @Override
            public void setPressed(boolean pressed) {
                super.setPressed(pressed);
                if (avatar.getVisibility() == VISIBLE) {
                    CustomUiDrawHelper.applyPressBounce(avatar, pressed);
                }
            }

            @Override
            protected void onMeasure(int widthSpec, int heightSpec) {
                // In a narrow sheet prioritize the identity and checkbox over the decorative thumbnail.
                int textRoom = MeasureSpec.getSize(widthSpec) - getPaddingLeft() - getPaddingRight() - dp(46) - dp(32);
                boolean compact = MeasureSpec.getMode(widthSpec) != MeasureSpec.UNSPECIFIED
                        && textRoom < 8 * nameTv.getTextSize();
                avatar.setVisibility(compact ? GONE : VISIBLE);
                super.onMeasure(widthSpec, heightSpec);
            }

            @Override
            protected void onLayout(boolean changed, int left, int top, int right, int bottom) {
                super.onLayout(changed, left, top, right, bottom);
                if (LocaleController.isRTL != (getLayoutDirection() == LAYOUT_DIRECTION_RTL)) {
                    for (int i = 0; i < getChildCount(); i++) {
                        View child = getChildAt(i);
                        if (child.getVisibility() == VISIBLE) child.offsetLeftAndRight(getWidth() - child.getLeft() - child.getRight());
                    }
                }
            }

            @Override
            public void onInitializeAccessibilityNodeInfo(AccessibilityNodeInfo info) {
                super.onInitializeAccessibilityNodeInfo(info);
                info.setClassName(CheckBox.class.getName());
                info.setCheckable(true);
                info.setChecked(c.selected);
            }
        };
        int accent = accentColor();
        focusOutline(row, CustomUiDrawHelper.readableText(accent, cardSurface));
        row.setContentDescription(TextUtils.isEmpty(c.reason) ? c.title : c.title + ", " + c.reason);
        row.setMinimumHeight(dp(48));
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(10), dp(8), dp(10), dp(8));
        GradientDrawable rowFill = new GradientDrawable();
        rowFill.setCornerRadius(dp(12));
        applyCandidateRowTint(rowFill, c.selected, accent);
        candidateRowFills.add(rowFill);
        row.setBackground(new LayerDrawable(new Drawable[]{
                rowFill,
                Theme.getRoundRectSelectorDrawable(dp(12), Theme.getColor(Theme.key_listSelector))
        }));

        avatar.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        avatar.setRoundRadius(dp(18));
        AvatarDrawable ad = new AvatarDrawable();
        if (c.chat != null) {
            ad.setInfo(c.chat);
            avatar.setForUserOrChat(c.chat, ad);
        }
        row.addView(avatar, LayoutHelper.createLinear(36, 36, 0, 0, 10, 0));

        LinearLayout texts = new LinearLayout(context);
        texts.setOrientation(LinearLayout.VERTICAL);
        texts.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);

        nameTv.setText(c.title);
        nameTv.setTextColor(Theme.getColor(Theme.key_dialogTextBlack));
        nameTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14.5f);
        nameTv.setTypeface(AndroidUtilities.bold());
        nameTv.setGravity(LayoutHelper.getAbsoluteGravityStart());
        nameTv.setMaxLines(2);
        nameTv.setEllipsize(TextUtils.TruncateAt.END);
        texts.addView(nameTv);

        TextView reasonTv = new TextView(context);
        reasonTv.setText(c.reason);
        reasonTv.setTextColor(CustomUiDrawHelper.readableText(Theme.getColor(Theme.key_dialogTextGray3), cardSurface));
        reasonTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f);
        reasonTv.setMaxLines(2);
        reasonTv.setEllipsize(TextUtils.TruncateAt.END);
        reasonTv.setGravity(LayoutHelper.getAbsoluteGravityStart());
        texts.addView(reasonTv, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 1, 0, 0));

        row.addView(texts, new LinearLayout.LayoutParams(0, LayoutHelper.WRAP_CONTENT, 1f));

        CheckBox2 checkBox = new CheckBox2(context, 21);
        checkBox.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        checkBox.setColor(Theme.key_checkbox, Theme.key_checkboxDisabled, Theme.key_checkboxCheck);
        checkBox.setChecked(c.selected, false);
        candidateChecks.add(checkBox);
        row.addView(checkBox, LayoutHelper.createLinear(24, 24, 8, 0, 0, 0));

        row.setOnClickListener(v -> {
            if (!canEditSelection(v, bound)) return;
            c.selected = !c.selected;
            checkBox.setChecked(c.selected, true);
            applyCandidateRowTint(rowFill, c.selected, accentColor());
            updateSortButton();
        });
        return row;
    }

    private int countSelected() {
        int n = 0;
        for (int i = 0; i < candidates.size(); i++) {
            if (candidates.get(i).selected) {
                n++;
            }
        }
        return n;
    }

    private void updateSortButton() {
        // A queued tap belongs to the scan and selection the user saw.
        sortActionButton.cancelPendingInputEvents();
        int sel = countSelected();
        if (clearSelectionButton != null) {
            clearSelectionButton.setEnabled(sel > 0 && !applying);
            clearSelectionButton.setTextColor(CustomUiDrawHelper.readableText(
                    clearSelectionButton.isEnabled() ? accentColor() : Theme.getColor(Theme.key_dialogTextGray3), cardSurface));
        }
        int dialogSurface = Theme.getColor(Theme.key_dialogBackground);
        int stroke = Math.max(1, dp(0.75f));
        boolean active = sel > 0 && !applying;
        if (active) {
            int fill = CustomUiDrawHelper.actionColor(accentColor(), dialogSurface);
            sortButtonBg.setColor(fill);
            sortButtonBg.setStroke(stroke, ColorUtils.setAlphaComponent(Color.WHITE, darkTheme ? 64 : 78));
            sortActionButton.setText(LocaleController.formatString(R.string.ChatSorterActionBtn, sel));
            sortActionButton.setTextColor(CustomUiDrawHelper.contrastText(fill));
            sortActionButton.setEnabled(true);
            if (!sortButtonActiveVisual || sortActionButton.getBackground() != sortButtonActiveDrawable) {
                sortActionButton.setBackground(sortButtonActiveDrawable);
                sortButtonActiveVisual = true;
            }
        } else {
            int mutedFill = ColorUtils.blendARGB(dialogSurface, darkTheme ? Color.WHITE : Color.BLACK, darkTheme ? 0.06f : 0.05f);
            sortButtonBg.setColor(mutedFill);
            sortButtonBg.setStroke(stroke, ColorUtils.setAlphaComponent(darkTheme ? Color.WHITE : Color.BLACK, darkTheme ? 24 : 16));
            sortActionButton.setTextColor(CustomUiDrawHelper.readableText(Theme.getColor(Theme.key_dialogTextGray3), mutedFill));
            sortActionButton.setText(applying
                    ? LocaleController.getString(R.string.ChatSorterWorking)
                    : LocaleController.getString(R.string.ChatSorterNothingSelected));
            sortActionButton.setEnabled(false);
            if (sortButtonActiveVisual || sortActionButton.getBackground() != sortButtonBg) {
                sortActionButton.setBackground(sortButtonBg);
                sortButtonActiveVisual = false;
            }
        }
    }

    private void onSortClicked() {
        if (!canEditSelection(sortActionButton, candidates)) {
            return;
        }
        ArrayList<Long> selectedIds = new ArrayList<>();
        for (int i = 0; i < candidates.size(); i++) {
            if (candidates.get(i).selected) {
                selectedIds.add(candidates.get(i).dialogId);
            }
        }
        if (selectedIds.isEmpty()) {
            return;
        }
        applying = true;
        updateSortButton();

        SmartChatSorter.applySorting(parentFragment, selectedIds, muteEnabled, hideFromMainEnabled, result -> {
            AndroidUtilities.runOnUIThread(() -> {
                applying = false;
                if (result == null || !hasCurrentOwner(sortActionButton)) {
                    if (isShowing() && !isDismissed()) dismiss();
                    return;
                }
                String msg;
                if (result.folderLimitReached) {
                    msg = LocaleController.getString(R.string.LumaSorterCapacityNoChanges);
                } else if (result.selectionChanged) {
                    msg = LocaleController.getString(result.folderUpdated
                            ? R.string.LumaSorterSavedWithoutArchive : R.string.LumaSorterRefreshSelection);
                } else if (result.serverRejected) {
                    msg = LocaleController.getString(R.string.LumaSorterSaveFailed);
                } else {
                    msg = LocaleController.formatString(R.string.ChatSorterDoneToast, result.sortedCount,
                            LocaleController.getString(R.string.ChatSorterFolderName));
                }
                Toast.makeText(parentFragment.getParentActivity(), msg, Toast.LENGTH_LONG).show();
                if (result.sortedCount > 0 || result.folderUpdated) dismiss();
                else if (result.selectionChanged) rescanAndBind(parentFragment.getParentActivity());
                else updateSortButton();
            });
        });
    }
}
