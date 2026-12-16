package org.telegram.ui.Components;

import static org.telegram.messenger.AndroidUtilities.dp;

import android.content.Context;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.core.graphics.ColorUtils;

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
    private final int currentAccount;

    private final TextView subtitleView;
    private final TextView[] modeButtons = new TextView[3];
    private final LinearLayout listContainer;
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
        fixNavigationBar();

        int textPrimary = Theme.getColor(Theme.key_dialogTextBlack);
        int textSecondary = Theme.getColor(Theme.key_dialogTextGray3);
        int accent = Theme.getColor(Theme.key_featuredStickers_addButton);
        int dividerColor = Theme.getColor(Theme.key_divider);

        LinearLayout root = new LinearLayout(context);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(18), dp(12), dp(18), dp(16));

        // Title & Subtitle
        TextView titleView = new TextView(context);
        titleView.setText(LocaleController.getString(R.string.ChatSorterTitle));
        titleView.setTextColor(textPrimary);
        titleView.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 19);
        titleView.setTypeface(AndroidUtilities.bold());
        root.addView(titleView, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 0, 0, 2));

        subtitleView = new TextView(context);
        subtitleView.setTextColor(textSecondary);
        subtitleView.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 13.5f);
        root.addView(subtitleView, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 0, 0, 12));

        // 3 Mode selector tabs
        LinearLayout modeRow = new LinearLayout(context);
        modeRow.setOrientation(LinearLayout.HORIZONTAL);
        String[] modeLabels = {
                LocaleController.getString(R.string.ChatSorterModeGentle),
                LocaleController.getString(R.string.ChatSorterModeSmart),
                LocaleController.getString(R.string.ChatSorterModeStrict)
        };
        for (int i = 0; i < 3; i++) {
            final int m = i;
            TextView btn = new TextView(context);
            btn.setText(modeLabels[i]);
            btn.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 13f);
            btn.setTypeface(AndroidUtilities.bold());
            btn.setGravity(Gravity.CENTER);
            btn.setSingleLine(true);
            btn.setOnClickListener(v -> {
                if (currentMode != m && !applying) {
                    currentMode = m;
                    updateModeButtons();
                    rescanAndBind(context);
                }
            });
            modeButtons[i] = btn;
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, dp(36), 1f);
            if (i < 2) {
                lp.rightMargin = dp(8);
            }
            modeRow.addView(btn, lp);
        }
        root.addView(modeRow, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 0, 0, 10));

        // Scrollable channel list
        ScrollView listScroll = new ScrollView(context) {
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
        listBg.setCornerRadius(dp(12));
        listScroll.setBackground(listBg);

        listContainer = new LinearLayout(context);
        listContainer.setOrientation(LinearLayout.VERTICAL);
        listContainer.setPadding(dp(8), dp(6), dp(8), dp(6));
        listScroll.addView(listContainer, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));
        root.addView(listScroll, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 0, 0, 12));

        // Native Telegram Switch rows
        Switch muteSwitch = new Switch(context);
        muteSwitch.setChecked(muteEnabled, false);
        root.addView(createSwitchRow(context, LocaleController.getString(R.string.ChatSorterOptionMute), muteSwitch, () -> {
            muteEnabled = !muteEnabled;
            muteSwitch.setChecked(muteEnabled, true);
        }), LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));

        View div = new View(context);
        div.setBackgroundColor(dividerColor);
        root.addView(div, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, 1, 0, 2, 0, 2));

        Switch hideSwitch = new Switch(context);
        hideSwitch.setChecked(hideFromMainEnabled, false);
        root.addView(createSwitchRow(context, LocaleController.getString(R.string.ChatSorterOptionHideMain), hideSwitch, () -> {
            hideFromMainEnabled = !hideFromMainEnabled;
            hideSwitch.setChecked(hideFromMainEnabled, true);
        }), LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 0, 0, 14));

        // Primary native button
        sortActionButton = new TextView(context);
        sortActionButton.setTextColor(Theme.getColor(Theme.key_featuredStickers_buttonText));
        sortActionButton.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 15);
        sortActionButton.setTypeface(AndroidUtilities.bold());
        sortActionButton.setGravity(Gravity.CENTER);
        sortActionButton.setOnClickListener(v -> onSortClicked());
        root.addView(sortActionButton, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, 48));

        // Restore button if folder currently contains channels
        int prevSorted = SmartChatSorter.getPreviouslySortedCount(currentAccount);
        if (prevSorted > 0) {
            TextView restoreBtn = new TextView(context);
            restoreBtn.setText(LocaleController.formatString(R.string.ChatSorterRestoreBtn, prevSorted));
            restoreBtn.setTextColor(accent);
            restoreBtn.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 14.5f);
            restoreBtn.setTypeface(AndroidUtilities.bold());
            restoreBtn.setGravity(Gravity.CENTER);
            restoreBtn.setBackground(Theme.createSelectorDrawable(Theme.getColor(Theme.key_listSelector), Theme.RIPPLE_MASK_ROUNDRECT_6DP));
            restoreBtn.setOnClickListener(v -> {
                int restored = SmartChatSorter.restoreSortedChannels(parentFragment);
                if (restored > 0 && parentFragment.getParentActivity() != null) {
                    Toast.makeText(parentFragment.getParentActivity(),
                            LocaleController.formatString(R.string.ChatSorterRestoredToast, restored),
                            Toast.LENGTH_SHORT).show();
                }
                dismiss();
            });
            root.addView(restoreBtn, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, 44, 0, 6, 0, 0));
        }

        setCustomView(root);
        updateModeButtons();
        rescanAndBind(context);
    }

    private LinearLayout createSwitchRow(Context context, String label, Switch sw, Runnable onToggle) {
        LinearLayout row = new LinearLayout(context);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(2), dp(10), dp(2), dp(10));
        row.setBackground(Theme.createSelectorDrawable(Theme.getColor(Theme.key_listSelector), Theme.RIPPLE_MASK_ALL));

        TextView tv = new TextView(context);
        tv.setText(label);
        tv.setTextColor(Theme.getColor(Theme.key_dialogTextBlack));
        tv.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 15f);
        row.addView(tv, new LinearLayout.LayoutParams(0, LayoutHelper.WRAP_CONTENT, 1f));
        sw.setClickable(false);
        row.addView(sw, LayoutHelper.createLinear(37, 20, 12, 0, 0, 0));

        row.setOnClickListener(v -> {
            if (onToggle != null) {
                onToggle.run();
            }
        });
        return row;
    }

    private void updateModeButtons() {
        int accent = Theme.getColor(Theme.key_featuredStickers_addButton);
        int textGray = Theme.getColor(Theme.key_dialogTextGray3);
        int idleBg = Theme.getColor(Theme.key_windowBackgroundGray);
        for (int i = 0; i < modeButtons.length; i++) {
            boolean active = (i == currentMode);
            GradientDrawable bg = new GradientDrawable();
            bg.setCornerRadius(dp(10));
            if (active) {
                bg.setColor(ColorUtils.setAlphaComponent(accent, 34));
                bg.setStroke(dp(1), accent);
                modeButtons[i].setTextColor(accent);
            } else {
                bg.setColor(idleBg);
                modeButtons[i].setTextColor(textGray);
            }
            modeButtons[i].setBackground(bg);
        }
    }

    private void rescanAndBind(Context context) {
        candidates = SmartChatSorter.scanRareChannels(currentAccount, currentMode);
        listContainer.removeAllViews();

        if (candidates.isEmpty()) {
            subtitleView.setText(LocaleController.getString(R.string.ChatSorterEmptySub));
            TextView empty = new TextView(context);
            empty.setText(LocaleController.getString(R.string.ChatSorterEmptyText));
            empty.setTextColor(Theme.getColor(Theme.key_dialogTextGray3));
            empty.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 13.5f);
            empty.setGravity(Gravity.CENTER);
            empty.setPadding(dp(16), dp(24), dp(16), dp(24));
            listContainer.addView(empty, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));
        } else {
            subtitleView.setText(LocaleController.formatString(R.string.ChatSorterFoundSub, candidates.size()));
            for (int i = 0; i < candidates.size(); i++) {
                SmartChatSorter.Candidate c = candidates.get(i);
                listContainer.addView(createCandidateRow(context, c),
                        LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));
            }
        }
        updateSortButton();
    }

    private View createCandidateRow(Context context, SmartChatSorter.Candidate c) {
        LinearLayout row = new LinearLayout(context);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(8), dp(7), dp(8), dp(7));
        row.setBackground(Theme.createSelectorDrawable(Theme.getColor(Theme.key_listSelector), Theme.RIPPLE_MASK_ROUNDRECT_6DP));

        BackupImageView avatar = new BackupImageView(context);
        avatar.setRoundRadius(dp(18));
        AvatarDrawable ad = new AvatarDrawable();
        if (c.chat != null) {
            ad.setInfo(c.chat);
            avatar.setForUserOrChat(c.chat, ad);
        }
        row.addView(avatar, LayoutHelper.createLinear(36, 36, 0, 0, 10, 0));

        LinearLayout texts = new LinearLayout(context);
        texts.setOrientation(LinearLayout.VERTICAL);

        TextView nameTv = new TextView(context);
        nameTv.setText(c.title);
        nameTv.setTextColor(Theme.getColor(Theme.key_dialogTextBlack));
        nameTv.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 14.5f);
        nameTv.setTypeface(AndroidUtilities.bold());
        nameTv.setSingleLine(true);
        nameTv.setEllipsize(TextUtils.TruncateAt.END);
        texts.addView(nameTv);

        TextView reasonTv = new TextView(context);
        reasonTv.setText(c.reason);
        reasonTv.setTextColor(Theme.getColor(Theme.key_dialogTextGray3));
        reasonTv.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 12f);
        reasonTv.setSingleLine(true);
        reasonTv.setEllipsize(TextUtils.TruncateAt.END);
        texts.addView(reasonTv);

        row.addView(texts, new LinearLayout.LayoutParams(0, LayoutHelper.WRAP_CONTENT, 1f));

        CheckBox2 checkBox = new CheckBox2(context, 21);
        checkBox.setColor(Theme.key_checkbox, Theme.key_checkboxDisabled, Theme.key_checkboxCheck);
        checkBox.setChecked(c.selected, false);
        row.addView(checkBox, LayoutHelper.createLinear(24, 24, 8, 0, 0, 0));

        row.setOnClickListener(v -> {
            if (applying) {
                return;
            }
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
        int sel = countSelected();
        int accent = Theme.getColor(Theme.key_featuredStickers_addButton);
        GradientDrawable bg = new GradientDrawable();
        bg.setCornerRadius(dp(10));
        if (sel > 0 && !applying) {
            bg.setColor(accent);
            sortActionButton.setText(LocaleController.formatString(R.string.ChatSorterActionBtn, sel));
            sortActionButton.setAlpha(1f);
            sortActionButton.setEnabled(true);
        } else {
            bg.setColor(Theme.getColor(Theme.key_windowBackgroundGray));
            sortActionButton.setTextColor(Theme.getColor(Theme.key_dialogTextGray3));
            sortActionButton.setText(applying
                    ? LocaleController.getString(R.string.ChatSorterWorking)
                    : LocaleController.getString(R.string.ChatSorterNothingSelected));
            sortActionButton.setAlpha(0.75f);
            sortActionButton.setEnabled(false);
        }
        if (sel > 0 && !applying) {
            sortActionButton.setTextColor(Theme.getColor(Theme.key_featuredStickers_buttonText));
        }
        sortActionButton.setBackground(bg);
    }

    private void onSortClicked() {
        if (applying) {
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
                if (parentFragment.getParentActivity() != null && result != null && result.sortedCount > 0) {
                    String msg = result.folderLimitReached
                            ? LocaleController.formatString(R.string.ChatSorterDoneArchiveOnlyToast, result.sortedCount)
                            : LocaleController.formatString(R.string.ChatSorterDoneToast, result.sortedCount, LocaleController.getString(R.string.ChatSorterFolderName));
                    Toast.makeText(parentFragment.getParentActivity(), msg, Toast.LENGTH_LONG).show();
                }
                dismiss();
            });
        });
    }
}
