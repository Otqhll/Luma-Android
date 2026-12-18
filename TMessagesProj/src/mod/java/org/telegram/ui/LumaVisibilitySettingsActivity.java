package org.telegram.ui;

import static org.telegram.messenger.AndroidUtilities.dp;
import static org.telegram.messenger.LocaleController.getString;

import android.app.Activity;
import android.content.Context;
import android.graphics.Rect;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.R;
import org.telegram.messenger.forkgram.ModSettingsVisibility;
import org.telegram.ui.ActionBar.ActionBar;
import org.telegram.ui.ActionBar.ActionBarMenuItem;
import org.telegram.ui.ActionBar.AlertDialog;
import org.telegram.ui.ActionBar.BaseFragment;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Components.AppearanceRow;
import org.telegram.ui.Components.CustomUiDrawHelper;
import org.telegram.ui.Components.DialogCapturePolicy;
import org.telegram.ui.Components.LayoutHelper;
import org.telegram.ui.Components.Switch;

import java.util.ArrayList;
import java.util.HashSet;

/** Local menu visibility only. Removing an entry from the list never changes the feature itself. */
final class LumaVisibilitySettingsActivity extends BaseFragment {
    private final ArrayList<LumaVisibilityRows.Group> groups;
    private final LumaVisibilityRows.Group group;
    private final ArrayList<AppearanceRow> rows = new ArrayList<>();
    private final ArrayList<Runnable> states = new ArrayList<>();
    private final ArrayList<LinearLayout> cards = new ArrayList<>();
    private final ArrayList<TextView> hints = new ArrayList<>();
    private LinearLayout content;
    private int returnGroupLabel;
    private boolean returnGroupAccessibility;
    private ScrollView scroll;
    private StudioSearchList results;
    private int searchSession;
    private int revealLabel;
    private final StudioSearchList.FindShortcut findShortcut = new StudioSearchList.FindShortcut(
            this::searchAvailable,
            () -> {
                if (results == null) actionBar.openSearchField(false);
                else results.focusQuery();
            });

    LumaVisibilitySettingsActivity(ArrayList<LumaVisibilityRows.Group> groups) {
        this(groups, null);
    }

    private LumaVisibilitySettingsActivity(ArrayList<LumaVisibilityRows.Group> groups,
                                           LumaVisibilityRows.Group group) {
        this.groups = groups;
        this.group = group;
    }

    private boolean searchAvailable() {
        return group == null && !isPaused() && !isFinishing() && isLastFragment();
    }

    @Override public boolean canBeginSlide() {
        return actionBar == null || !actionBar.isSearchFieldVisible();
    }

    @Override public View createView(Context context) {
        rows.clear(); states.clear(); cards.clear(); hints.clear();
        searchSession++;
        results = null;
        actionBar.setBackButtonImage(R.drawable.ic_ab_back);
        actionBar.setAllowOverlayTitle(true);
        actionBar.setTitle(getString(group == null ? R.string.LumaMenuVisibility : group.section.label));
        actionBar.setActionBarMenuOnItemClick(new ActionBar.ActionBarMenuOnItemClick() {
            @Override public void onItemClick(int id) { if (id == -1) finishFragment(); }
        });
        FrameLayout root = new FrameLayout(context) {
            @Override public boolean dispatchKeyEvent(KeyEvent event) {
                if (group == null && fragmentView == this && findShortcut.handle(this, event)) return true;
                return super.dispatchKeyEvent(event);
            }
        };
        root.setLayoutDirection(LocaleController.isRTL ? View.LAYOUT_DIRECTION_RTL : View.LAYOUT_DIRECTION_LTR);
        scroll = new ScrollView(context);
        root.addView(scroll, LayoutHelper.createFrame(-1, -1));
        scroll.setVerticalScrollBarEnabled(false);
        content = new LinearLayout(context);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(dp(12), dp(12), dp(12), dp(24));
        scroll.addView(content, LayoutHelper.createFrame(-1, -2));
        fragmentView = root;
        if (group == null) {
            setupSearch(root);
            hint(R.string.LumaMenuVisibilityIntro);
            LinearLayout list = card();
            for (LumaVisibilityRows.Group g : groups) {
                AppearanceRow row = add(list, R.drawable.msg_settings, g.section.label, null,
                        () -> openGroup(g));
                states.add(() -> {
                    int available = 0;
                    for (LumaVisibilityRows.Entry item : g.items) {
                        if (!ModSettingsVisibility.isHidden(item.key)) available++;
                    }
                    String status = ModSettingsVisibility.isHidden(g.section.key)
                            ? getString(g.containsOfficial ? R.string.LumaMenuModEntriesHidden : R.string.LumaMenuSectionHidden)
                            : LocaleController.formatString(R.string.LumaMenuCount, available, g.items.size());
                    row.setDetail(status);
                    row.setContentDescription(getString(g.section.label) + ", " + status);
                });
            }
            LinearLayout restoreCard = card();
            add(restoreCard, R.drawable.msg_reset, R.string.LumaMenuRestore, null, this::confirmRestore);
            states.add(() -> restoreCard.setVisibility(hiddenSnapshot().isEmpty() ? View.GONE : View.VISIBLE));
        } else {
            hint(group.containsOfficial ? R.string.LumaMenuVisibilityOfficialHint : R.string.LumaMenuVisibilitySectionHint);
            control(card(), group.section, R.string.LumaMenuShowSection, R.drawable.msg_folders);
            hint(R.string.LumaMenuVisibilityItemsHint);
            LinearLayout items = card();
            for (LumaVisibilityRows.Entry item : group.items) {
                control(items, item, item.label, R.drawable.msg_settings);
            }
        }
        LumaVisibilityRows.observe(root, () -> {
            if (fragmentView == root) refresh();
        });
        refresh();
        return fragmentView;
    }

    // Search here includes hidden controls; normal settings search never does.
    // Selecting a result only reveals the original visibility switch, without changing either preference.
    private void setupSearch(FrameLayout root) {
        ActionBarMenuItem search = actionBar.createMenu().addItem(1, R.drawable.outline_header_search).setIsSearchField(true);
        search.setFocusable(true);
        search.setOnKeyListener(findShortcut);
        search.setContentDescription(getString(R.string.LumaMenuSearch));
        search.setSearchFieldHint(getString(R.string.LumaMenuSearch));
        EditText field = search.getSearchField();
        StudioSearchList.configureInput(field);
        search.setActionBarMenuItemSearchListener(new ActionBarMenuItem.ActionBarMenuItemSearchListener() {
            @Override public void onSearchExpand() {
                searchSession++;
                SettingsSearchIndex index = new SettingsSearchIndex();
                for (LumaVisibilityRows.Group g : groups) {
                    String groupName = getString(g.section.label);
                    index.add(groupName, groupName, true, "", "",
                            () -> openFound(g, R.string.LumaMenuShowSection));
                    for (LumaVisibilityRows.Entry item : g.items) {
                        index.add(getString(item.label), groupName, false, SettingsSearchAliases.forTitle(item.label), "",
                                () -> openFound(g, item.label));
                    }
                }
                results = new StudioSearchList(root.getContext(), getThemedColor(Theme.key_featuredStickers_addButton), index);
                results.bindInput(field, findShortcut);
                scroll.setVisibility(View.GONE);
                root.addView(results, LayoutHelper.createFrame(-1, -1));
            }
            @Override public void onTextChanged(EditText input) { if (results != null) results.search(input.getText()); }
            @Override public void onSearchPressed(EditText input) { if (results != null) results.submit(); }
            @Override public void onSearchCollapse() {
                StudioSearchList old = results;
                results = null;
                if (old != null) {
                    int session = searchSession;
                    old.finishSearch(search, () -> session == searchSession);
                    root.removeView(old);
                }
                scroll.setVisibility(View.VISIBLE);
            }
        });
    }

    private void openFound(LumaVisibilityRows.Group g, int label) {
        if (results == null || isPaused() || !isLastFragment()) return;
        actionBar.closeSearchField();
        LumaVisibilitySettingsActivity child = new LumaVisibilitySettingsActivity(groups, g);
        child.revealLabel = label;
        returnGroupAccessibility = AndroidUtilities.isAccessibilityScreenReaderEnabled();
        returnGroupLabel = returnGroupAccessibility || !fragmentView.isInTouchMode() ? g.section.label : 0;
        if (!presentFragment(child)) returnGroupLabel = 0;
    }

    private AppearanceRow findGroup(int label) {
        for (AppearanceRow row : rows) if (row.getSearchTitleRes() == label) return row;
        return null;
    }

    private void openGroup(LumaVisibilityRows.Group g) {
        AppearanceRow source = findGroup(g.section.label);
        returnGroupAccessibility = AndroidUtilities.isAccessibilityScreenReaderEnabled();
        returnGroupLabel = source != null && (returnGroupAccessibility || !source.isInTouchMode() && source.hasFocus())
                ? g.section.label : 0;
        if (!presentFragment(new LumaVisibilitySettingsActivity(groups, g))) returnGroupLabel = 0;
    }

    @Override public void onBecomeFullyVisible() {
        super.onBecomeFullyVisible();
        if (revealLabel != 0) {
            AppearanceRow match = findGroup(revealLabel);
            revealLabel = 0;
            if (match != null) AndroidUtilities.doOnPreDraw(match, () -> {
                if (!match.isShown() || !match.isAttachedToWindow() || isPaused() || !isLastFragment()) return;
                Rect box = new Rect();
                match.getDrawingRect(box);
                content.offsetDescendantRectToMyCoords(match, box);
                scroll.scrollTo(0, Math.max(0, box.top - dp(12)));
                if (AndroidUtilities.isAccessibilityScreenReaderEnabled())
                    match.performAccessibilityAction(AccessibilityNodeInfo.ACTION_ACCESSIBILITY_FOCUS, null);
                else if (!match.isInTouchMode()) match.requestFocus();
                CustomInterfaceStudioActivity.highlightResult(match);
            });
        }
        if (returnGroupLabel == 0) return;
        AppearanceRow target = findGroup(returnGroupLabel);
        boolean assistive = returnGroupAccessibility;
        returnGroupLabel = 0;
        if (target == null) return;
        AndroidUtilities.doOnPreDraw(target, () -> {
            if (!target.isShown() || !target.isAttachedToWindow() || isPaused() || !isLastFragment()) return;
            if (assistive && AndroidUtilities.isAccessibilityScreenReaderEnabled())
                target.performAccessibilityAction(AccessibilityNodeInfo.ACTION_ACCESSIBILITY_FOCUS, null);
            else if (!target.isInTouchMode()) target.requestFocus();
        });
    }

    private void control(LinearLayout card, LumaVisibilityRows.Entry item, int label, int icon) {
        Switch toggle = new Switch(card.getContext());
        AppearanceRow row = add(card, icon, label, toggle, () -> {
            boolean visible = !ModSettingsVisibility.isHidden(item.key);
            // Do not redo a tap against another window's newer choice.
            if (toggle.isChecked() == visible) ModSettingsVisibility.setHidden(item.key, visible);
            refresh();
        });
        states.add(() -> {
            boolean visible = !ModSettingsVisibility.isHidden(item.key);
            toggle.setChecked(visible, false);
            row.setDetail(getString(visible ? R.string.LumaMenuShown : R.string.LumaMenuHidden));
        });
    }

    private HashSet<String> hiddenSnapshot() {
        HashSet<String> out = new HashSet<>();
        for (LumaVisibilityRows.Group g : groups) {
            if (ModSettingsVisibility.isHidden(g.section.key)) out.add(g.section.key);
            for (LumaVisibilityRows.Entry i : g.items) if (ModSettingsVisibility.isHidden(i.key)) out.add(i.key);
        }
        return out;
    }

    private void confirmRestore() {
        Activity owner = getParentActivity();
        int account = currentAccount;
        if (!ModDialogChoices.isCurrentOwner(this, owner, account)) return;
        HashSet<String> shown = hiddenSnapshot();
        if (shown.isEmpty()) return;
        AlertDialog confirm = new AlertDialog.Builder(owner, getResourceProvider())
                .setTitle(getString(R.string.LumaMenuRestore))
                .setMessage(getString(R.string.LumaMenuRestoreConfirm))
                .setNegativeButton(getString(R.string.Cancel), null)
                .setPositiveButton(getString(R.string.LumaMenuRestoreAction), (dialog, which) -> {
                    if (!ModDialogChoices.acceptsClick(this, owner, account, dialog)) return;
                    boolean same = shown.equals(hiddenSnapshot());
                    if (same) ModSettingsVisibility.clearHidden();
                    refresh();
                    if (fragmentView != null) fragmentView.announceForAccessibility(getString(
                            same ? R.string.LumaMenuRestored : R.string.LumaMenuChanged));
                }).create();
        DialogCapturePolicy.inherit(confirm, owner);
        showDialog(confirm);
    }

    private void hint(int text) {
        TextView hint = new TextView(content.getContext());
        hint.setGravity(LayoutHelper.getAbsoluteGravityStart() | Gravity.CENTER_VERTICAL);
        hint.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        hint.setText(getString(text));
        hint.setPadding(dp(6), dp(4), dp(6), dp(4));
        content.addView(hint, LayoutHelper.createLinear(-1, -2, 0, 0, 0, 6));
        hints.add(hint);
    }

    private LinearLayout card() {
        LinearLayout card = new LinearLayout(content.getContext());
        card.setOrientation(LinearLayout.VERTICAL);
        card.setClipToOutline(true);
        content.addView(card, LayoutHelper.createLinear(-1, -2, 0, 0, 0, 12));
        cards.add(card);
        return card;
    }

    private AppearanceRow add(LinearLayout card, int icon, int label, Switch toggle, Runnable open) {
        AppearanceRow row = new AppearanceRow(card.getContext(), icon, label, toggle, open);
        row.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_YES);
        // The entire row represents one action: no extra focus stop for the switch or text.
        for (int i = 0; i < row.getChildCount(); i++) {
            row.getChildAt(i).setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
        }
        row.setContentDescription(getString(label));
        if (toggle == null) row.setAccessibilityDelegate(new View.AccessibilityDelegate() {
            @Override public void onInitializeAccessibilityNodeInfo(View view, AccessibilityNodeInfo info) {
                super.onInitializeAccessibilityNodeInfo(view, info);
                info.setClassName(Button.class.getName());
            }
        });
        card.addView(row, LayoutHelper.createLinear(-1, -2));
        rows.add(row);
        return row;
    }

    @Override public void onResume() { super.onResume(); if (content != null) refresh(); }
    @Override public void onThemeColorsChanged() { super.onThemeColorsChanged(); if (content != null) refresh(); }

    private void refresh() {
        int base = getThemedColor(Theme.key_windowBackgroundGray);
        int surface = getThemedColor(Theme.key_windowBackgroundWhite);
        int primary = getThemedColor(Theme.key_windowBackgroundWhiteBlackText);
        int gray = getThemedColor(Theme.key_windowBackgroundWhiteGrayText);
        int accent = getThemedColor(Theme.key_featuredStickers_addButton);
        fragmentView.setBackgroundColor(base);
        if (results != null) results.refreshColors(accent);
        for (LinearLayout card : cards) card.setBackground(Theme.createRoundRectDrawable(dp(18), surface));
        for (TextView hint : hints) hint.setTextColor(CustomUiDrawHelper.readableText(gray, base));
        for (AppearanceRow row : rows) row.refresh(accent, surface, primary, CustomUiDrawHelper.readableText(gray, surface));
        for (Runnable action : states) action.run();
    }
}
