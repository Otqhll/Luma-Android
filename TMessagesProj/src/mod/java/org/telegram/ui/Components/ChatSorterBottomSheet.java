package org.telegram.ui.Components;

import static org.telegram.messenger.AndroidUtilities.dp;

import android.app.Activity;
import android.content.Context;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.InsetDrawable;
import android.graphics.drawable.StateListDrawable;
import android.os.Build;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.core.graphics.ColorUtils;
import androidx.core.widget.NestedScrollView;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.R;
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
    private TextView clearSelectionButton;
    private final TextView sortActionButton;

    private int currentMode = SmartChatSorter.MODE_SMART;
    private boolean muteEnabled = true;
    private boolean hideFromMainEnabled = true;
    private boolean applying = false;
    private ArrayList<SmartChatSorter.Candidate> candidates = new ArrayList<>();

    public ChatSorterBottomSheet(BaseFragment fragment) {
        super(fragment.getParentActivity(), false);
        this.parentFragment = fragment;
        this.currentAccount = fragment.getCurrentAccount();

        Context context = fragment.getParentActivity();
        DialogCapturePolicy.inherit(this, context);
        fixNavigationBar();

        int textPrimary = Theme.getColor(Theme.key_dialogTextBlack);
        int surface = Theme.getColor(Theme.key_dialogBackground);
        int textSecondary = CustomUiDrawHelper.readableText(Theme.getColor(Theme.key_dialogTextGray3), surface);
        int accent = CustomUiDrawHelper.readableText(Theme.getColor(Theme.key_featuredStickers_addButton), surface);
        int dividerColor = Theme.getColor(Theme.key_divider);

        LinearLayout root = new LinearLayout(context);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(18), dp(12), dp(18), dp(16));

        // Title & Subtitle
        TextView titleView = new TextView(context);
        titleView.setText(LocaleController.getString(R.string.ChatSorterTitle));
        titleView.setTextColor(textPrimary);
        titleView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 19);
        titleView.setTypeface(AndroidUtilities.bold());
        titleView.setGravity(LayoutHelper.getAbsoluteGravityStart());
        ModSheetAccessibility.bindTitle(titleView, this);
        root.addView(titleView, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 0, 0, 2));

        subtitleView = new TextView(context);
        subtitleView.setTextColor(textSecondary);
        subtitleView.setGravity(LayoutHelper.getAbsoluteGravityStart());
        subtitleView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f);
        root.addView(subtitleView, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 0, 0, 12));

        modes = new OptionSelector(context, mode -> chooseMode(context, mode),
                R.string.ChatSorterModeGentle, R.string.ChatSorterModeSmart, R.string.ChatSorterModeStrict);
        root.addView(modes, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 0, 0, 10));

        // Keep the list bounded; the whole sheet also scrolls on short displays or at larger font scales.
        listScroll = new NestedScrollView(context) {
            @Override
            protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
                int maxH = dp(230);
                int mode = MeasureSpec.getMode(heightMeasureSpec);
                int size = MeasureSpec.getSize(heightMeasureSpec);
                int capped = (mode == MeasureSpec.UNSPECIFIED) ? maxH : Math.min(size, maxH);
                super.onMeasure(widthMeasureSpec, MeasureSpec.makeMeasureSpec(capped, MeasureSpec.AT_MOST));
            }
        };
        listScroll.setVerticalScrollBarEnabled(false);
        GradientDrawable listBg = new GradientDrawable();
        listBg.setColor(Theme.getColor(Theme.key_windowBackgroundGray));
        listBg.setCornerRadius(dp(16));
        boolean dark = Theme.isCurrentThemeDark();
        listBg.setStroke(Math.max(1, dp(0.6f)),
                ColorUtils.setAlphaComponent(dark ? Color.WHITE : Color.BLACK, dark ? 22 : 14));
        listScroll.setBackground(listBg);

        listContainer = new LinearLayout(context);
        listContainer.setOrientation(LinearLayout.VERTICAL);
        listContainer.setPadding(dp(8), dp(6), dp(8), dp(6));
        listScroll.addView(listContainer, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));
        root.addView(listScroll, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 0, 0, 12));

        // Native Telegram Switch rows
        Switch muteSwitch = new Switch(context);
        muteSwitch.setChecked(muteEnabled, false);
        root.addView(createSwitchRow(context, R.drawable.msg_mute, R.string.ChatSorterOptionMute, muteSwitch, () -> {
            muteEnabled = !muteEnabled;
            muteSwitch.setChecked(muteEnabled, true);
        }), LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));

        View div = new View(context);
        div.setBackgroundColor(dividerColor);
        root.addView(div, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, 1, 0, 2, 0, 2));

        Switch hideSwitch = new Switch(context);
        hideSwitch.setChecked(hideFromMainEnabled, false);
        root.addView(createSwitchRow(context, R.drawable.msg_folders, R.string.ChatSorterOptionHideMain, hideSwitch, () -> {
            hideFromMainEnabled = !hideFromMainEnabled;
            hideSwitch.setChecked(hideFromMainEnabled, true);
        }), LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 0, 0, 14));

        // Primary native button
        sortActionButton = actionButton(context, 15, CustomUiDrawHelper.contrastText(
                Theme.getColor(Theme.key_featuredStickers_addButton)));
        sortActionButton.setOnClickListener(v -> onSortClicked());
        root.addView(sortActionButton, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));

        // Restore button if folder currently contains channels
        int prevSorted = SmartChatSorter.getPreviouslySortedCount(currentAccount);
        if (prevSorted > 0) {
            TextView restoreBtn = actionButton(context, 14.5f, accent);
            restoreBtn.setText(LocaleController.formatString(R.string.ChatSorterRestoreBtn, prevSorted));
            restoreBtn.setTextColor(accent);
            restoreBtn.setBackground(Theme.createSelectorDrawable(Theme.getColor(Theme.key_listSelector), Theme.RIPPLE_MASK_ROUNDRECT_6DP));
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
            root.addView(restoreBtn, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 6, 0, 0));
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

    private static void focusOutline(View view, int color) {
        view.setFocusable(true);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) view.setDefaultFocusHighlightEnabled(false);
        GradientDrawable ring = new GradientDrawable();
        ring.setCornerRadius(dp(9));
        ring.setStroke(dp(2), color);
        StateListDrawable outline = new StateListDrawable();
        outline.addState(new int[]{android.R.attr.state_enabled, android.R.attr.state_focused},
                new InsetDrawable(ring, dp(2)));
        view.setForeground(outline);
    }

    private static TextView actionButton(Context context, float size, int focusColor) {
        TextView button = new TextView(context) {
            @Override
            public CharSequence getAccessibilityClassName() {
                return Button.class.getName();
            }
        };
        button.setTextSize(TypedValue.COMPLEX_UNIT_SP, size);
        button.setTypeface(AndroidUtilities.bold());
        button.setGravity(Gravity.CENTER);
        button.setMinHeight(dp(48));
        button.setPadding(dp(8), dp(8), dp(8), dp(8));
        focusOutline(button, focusColor);
        return button;
    }

    private AppearanceRow createSwitchRow(Context context, int icon, int title, Switch sw, Runnable onToggle) {
        AppearanceRow row = new AppearanceRow(context, icon, title, sw, () -> {
            if (!canEditSelection(sw, candidates)) return;
            sortActionButton.cancelPendingInputEvents();
            onToggle.run();
        });
        row.refresh(Theme.getColor(Theme.key_featuredStickers_addButton), Theme.getColor(Theme.key_dialogBackground),
                Theme.getColor(Theme.key_dialogTextBlack), Theme.getColor(Theme.key_dialogTextGray3));
        return row;
    }

    private void chooseMode(Context context, int mode) {
        if (currentMode == mode || !canEditSelection(modes, candidates)) return;
        currentMode = mode;
        updateModeButtons();
        rescanAndBind(context);
    }

    private void updateModeButtons() {
        modes.refresh(currentMode, Theme.getColor(Theme.key_featuredStickers_addButton), Theme.getColor(Theme.key_dialogBackground));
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
        listContainer.removeAllViews();
        listScroll.scrollTo(0, 0);

        if (candidates.isEmpty()) {
            subtitleView.setText(LocaleController.getString(R.string.ChatSorterEmptySub));
            TextView empty = new TextView(context);
            empty.setText(LocaleController.getString(R.string.ChatSorterEmptyText));
            empty.setTextColor(CustomUiDrawHelper.readableText(Theme.getColor(Theme.key_dialogTextGray3),
                    Theme.getColor(Theme.key_windowBackgroundGray)));
            empty.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f);
            empty.setGravity(Gravity.CENTER);
            empty.setPadding(dp(16), dp(24), dp(16), dp(24));
            listContainer.addView(empty, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));
        } else {
            subtitleView.setText(LocaleController.formatString(R.string.ChatSorterFoundSub, candidates.size()));
            clearSelectionButton = createClearSelection(context, candidates);
            listContainer.addView(clearSelectionButton, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));
            for (int i = 0; i < candidates.size(); i++) {
                SmartChatSorter.Candidate c = candidates.get(i);
                listContainer.addView(createCandidateRow(context, c),
                        LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));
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

    private TextView createClearSelection(Context context, ArrayList<SmartChatSorter.Candidate> bound) {
        int ink = CustomUiDrawHelper.readableText(Theme.getColor(Theme.key_featuredStickers_addButton),
                Theme.getColor(Theme.key_windowBackgroundGray));
        TextView button = actionButton(context, 14, ink);
        button.setText(LocaleController.getString(R.string.ChatSorterClearSelection));
        button.setBackground(Theme.createSelectorDrawable(Theme.getColor(Theme.key_listSelector), Theme.RIPPLE_MASK_ROUNDRECT_6DP));
        button.setOnClickListener(v -> {
            // Operate on this preview only. A delayed tap must not clear a newer scan.
            if (v != clearSelectionButton || !canEditSelection(v, bound) || bound.size() != candidateChecks.size()) return;
            boolean keyboard = v.isFocused() && !v.isInTouchMode();
            for (int i = 0; i < bound.size(); i++) {
                SmartChatSorter.Candidate candidate = bound.get(i);
                if (!candidate.selected) continue;
                candidate.selected = false;
                candidateChecks.get(i).setChecked(false, false);
            }
            updateSortButton();
            if (keyboard && listContainer.getChildCount() > 1) listContainer.getChildAt(1).requestFocus();
        });
        return button;
    }

    private View createCandidateRow(Context context, SmartChatSorter.Candidate c) {
        ArrayList<SmartChatSorter.Candidate> bound = candidates;
        int surface = Theme.getColor(Theme.key_windowBackgroundGray);
        BackupImageView avatar = new BackupImageView(context);
        TextView nameTv = new TextView(context);
        LinearLayout row = new LinearLayout(context) {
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
        focusOutline(row, CustomUiDrawHelper.readableText(Theme.getColor(Theme.key_featuredStickers_addButton), surface));
        row.setContentDescription(TextUtils.isEmpty(c.reason) ? c.title : c.title + ", " + c.reason);
        row.setMinimumHeight(dp(48));
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(8), dp(7), dp(8), dp(7));
        row.setBackground(Theme.createSelectorDrawable(Theme.getColor(Theme.key_listSelector), Theme.RIPPLE_MASK_ROUNDRECT_6DP));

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
        reasonTv.setTextColor(CustomUiDrawHelper.readableText(Theme.getColor(Theme.key_dialogTextGray3), surface));
        reasonTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f);
        reasonTv.setGravity(LayoutHelper.getAbsoluteGravityStart());
        texts.addView(reasonTv);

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
            clearSelectionButton.setTextColor(CustomUiDrawHelper.readableText(Theme.getColor(clearSelectionButton.isEnabled()
                    ? Theme.key_featuredStickers_addButton : Theme.key_dialogTextGray3), Theme.getColor(Theme.key_windowBackgroundGray)));
        }
        int accent = Theme.getColor(Theme.key_featuredStickers_addButton);
        GradientDrawable bg = new GradientDrawable();
        bg.setCornerRadius(dp(10));
        if (sel > 0 && !applying) {
            bg.setColor(accent);
            sortActionButton.setText(LocaleController.formatString(R.string.ChatSorterActionBtn, sel));
            sortActionButton.setEnabled(true);
        } else {
            bg.setColor(Theme.getColor(Theme.key_windowBackgroundGray));
            sortActionButton.setTextColor(CustomUiDrawHelper.readableText(Theme.getColor(Theme.key_dialogTextGray3),
                    Theme.getColor(Theme.key_windowBackgroundGray)));
            sortActionButton.setText(applying
                    ? LocaleController.getString(R.string.ChatSorterWorking)
                    : LocaleController.getString(R.string.ChatSorterNothingSelected));
            sortActionButton.setEnabled(false);
        }
        if (sel > 0 && !applying) {
            sortActionButton.setTextColor(CustomUiDrawHelper.readableText(Theme.getColor(Theme.key_featuredStickers_buttonText), accent));
        }
        sortActionButton.setBackground(bg);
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
