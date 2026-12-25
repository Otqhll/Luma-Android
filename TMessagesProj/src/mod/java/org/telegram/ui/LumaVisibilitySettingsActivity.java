package org.telegram.ui;

import static org.telegram.messenger.AndroidUtilities.dp;
import static org.telegram.messenger.AndroidUtilities.dpf2;
import static org.telegram.messenger.LocaleController.getString;

import android.app.Activity;
import android.app.Dialog;
import android.content.Context;
import android.graphics.Rect;
import android.os.Build;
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
import android.widget.Toast;

import org.telegram.lumamotion.LumaMotion;
import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.R;
import org.telegram.messenger.forkgram.CustomUiConfig;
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
import org.telegram.ui.Components.SettingsActionInk;
import org.telegram.ui.Components.Switch;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.Set;

/** Local menu visibility only. Removing an entry from the list never changes the feature itself. */
final class LumaVisibilitySettingsActivity extends BaseFragment {
    private final ArrayList<LumaVisibilityRows.Group> groups;
    private final LumaVisibilityRows.Group group;
    private final ArrayList<AppearanceRow> rows = new ArrayList<>();
    private final ArrayList<Runnable> states = new ArrayList<>();
    private final ArrayList<LumaSettingsSurface.SectionCard> cards = new ArrayList<>();
    private final ArrayList<TextView> hints = new ArrayList<>();
    private LinearLayout content;
    private LumaSettingsSurface.StatusBadge summaryBadge;
    private LumaSettingsSurface.StatusBadge secondaryBadge;
    private SettingsBackdrop settingsBackdrop;
    private int settingsCardTransparency;
    private boolean hasLumaWallpaper;
    // This is a view filter, never a saved preference or a change to the user's menu.
    private boolean hiddenOnly;
    private AppearanceRow filterRow;
    private Set<String> knownScope = Collections.emptySet(), hiddenChoices = Collections.emptySet();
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

    private boolean acceptsRowAction(View source) {
        Dialog top = getVisibleDialog();
        return source != null && source.isShown() && source.isAttachedToWindow() && isLastFragment()
                && !isPaused() && !isFinishing() && (top == null || !top.isShowing());
    }

    private boolean searchAvailable() {
        return group == null && acceptsRowAction(fragmentView);
    }

    @Override public boolean canBeginSlide() {
        return actionBar == null || !actionBar.isSearchFieldVisible();
    }

    @Override public View createView(Context context) {
        rows.clear(); states.clear(); cards.clear(); hints.clear();
        filterRow = null;
        summaryBadge = null;
        secondaryBadge = null;
        settingsCardTransparency = 0;
        hasLumaWallpaper = false;
        knownScope = scopeKeys();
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
        setHasOwnBackground(true);
        settingsBackdrop = SettingsBackdrop.add(this, root, false);
        root.setLayoutDirection(LocaleController.isRTL ? View.LAYOUT_DIRECTION_RTL : View.LAYOUT_DIRECTION_LTR);
        scroll = new ScrollView(context);
        scroll.setClipToPadding(false);
        root.addView(scroll, LayoutHelper.createFrame(-1, -1));
        scroll.setVerticalScrollBarEnabled(false);
        content = new LinearLayout(context);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setClipChildren(false);
        content.setClipToPadding(false);
        content.setPadding(dp(12), dp(12), dp(12), dp(28));
        scroll.addView(content, LayoutHelper.createFrame(-1, -2));
        fragmentView = root;
        LinearLayout statusRow = new LinearLayout(context);
        statusRow.setOrientation(LinearLayout.HORIZONTAL);
        statusRow.setGravity(Gravity.CENTER_VERTICAL);
        statusRow.setLayoutDirection(LocaleController.isRTL ? View.LAYOUT_DIRECTION_RTL : View.LAYOUT_DIRECTION_LTR);
        summaryBadge = new LumaSettingsSurface.StatusBadge(context, null);
        statusRow.addView(summaryBadge, LayoutHelper.createLinear(LayoutHelper.WRAP_CONTENT, LayoutHelper.WRAP_CONTENT));
        secondaryBadge = new LumaSettingsSurface.StatusBadge(context, null);
        LinearLayout.LayoutParams secLp = new LinearLayout.LayoutParams(LayoutHelper.WRAP_CONTENT, LayoutHelper.WRAP_CONTENT);
        if (LocaleController.isRTL) secLp.rightMargin = dp(8);
        else secLp.leftMargin = dp(8);
        secondaryBadge.setVisibility(View.GONE);
        statusRow.addView(secondaryBadge, secLp);
        content.addView(statusRow, LayoutHelper.createLinear(-1, -2, 2, 0, 2, 8));
        if (group == null) {
            setupSearch(root);
            hint(R.string.LumaMenuVisibilityIntro);
            Switch filter = new Switch(context);
            filterRow = add(card(), R.drawable.msg_views, R.string.LumaMenuHiddenOnly, filter, () -> {
                if (!acceptsRowAction(filter)) return;
                hiddenOnly = !hiddenOnly;
                refreshChoices();
            });
            filterRow.setDetail(getString(R.string.LumaMenuHiddenOnlyHint));
            filterRow.setContentDescription(getString(R.string.LumaMenuHiddenOnly) + ", " + getString(R.string.LumaMenuHiddenOnlyHint));
            states.add(() -> filter.setChecked(hiddenOnly, false));
            LinearLayout list = card();
            for (LumaVisibilityRows.Group g : groups) {
                AppearanceRow row = add(list, R.drawable.msg_settings, g.section.label, null,
                        () -> openGroup(g));
                states.add(() -> {
                    int available = 0;
                    for (LumaVisibilityRows.Entry item : g.items) {
                        if (!hiddenChoices.contains(item.key)) available++;
                    }
                    boolean sectionHidden = hiddenChoices.contains(g.section.key);
                    row.setVisibility(!hiddenOnly || sectionHidden || available < g.items.size() ? View.VISIBLE : View.GONE);
                    String status = sectionHidden
                            ? getString(g.containsOfficial ? R.string.LumaMenuModEntriesHidden : R.string.LumaMenuSectionHidden)
                            : LocaleController.formatString(R.string.LumaMenuCount, available, g.items.size());
                    row.setDetail(status);
                    row.setContentDescription(getString(g.section.label) + ", " + status);
                });
            }
            TextView empty = hint(R.string.LumaMenuNothingHidden);
            states.add(() -> {
                boolean noMatches = hiddenOnly && hiddenChoices.isEmpty();
                list.setVisibility(noMatches ? View.GONE : View.VISIBLE);
                empty.setVisibility(noMatches ? View.VISIBLE : View.GONE);
            });
        } else {
            hint(group.containsOfficial ? R.string.LumaMenuVisibilityOfficialHint : R.string.LumaMenuVisibilitySectionHint);
            control(card(), group.section, R.string.LumaMenuShowSection, R.drawable.msg_folders);
            hint(R.string.LumaMenuVisibilityItemsHint);
            LinearLayout items = card();
            for (LumaVisibilityRows.Entry item : group.items) {
                control(items, item, item.label, R.drawable.msg_settings);
            }
        }
        // Restoring this section is distinct from merely showing it: the latter keeps every
        // individually hidden row intact. Neither operation changes actual feature values.
        Set<String> scope = knownScope;
        LinearLayout restoreCard = card();
        int restoreTitle = group == null ? R.string.LumaMenuRestore : R.string.LumaMenuRestoreSection;
        add(restoreCard, R.drawable.msg_reset, restoreTitle, null, () -> confirmRestore(scope, restoreTitle));
        states.add(() -> restoreCard.setVisibility(hiddenChoices.isEmpty() ? View.GONE : View.VISIBLE));
        LumaVisibilityRows.observe(root, () -> {
            if (fragmentView == root) refreshChoices();
        });
        settingsBackdrop.setLumaWallpaperListener(active -> {
            if (fragmentView != root) return;
            final int percent = active ? SettingsBackdrop.getCardTransparency() : 0;
            if (hasLumaWallpaper != active || settingsCardTransparency != percent) {
                hasLumaWallpaper = active;
                settingsCardTransparency = percent;
                refreshColors();
            }
        });
        refreshColors();
        refreshChoices();
        content.post(() -> LumaMotion.cascadeChildren(content, 5));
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
                int accent = CustomUiConfig.getEffectiveAccent(getThemedColor(Theme.key_featuredStickers_addButton));
                results = new StudioSearchList(root.getContext(), accent, index, getResourceProvider());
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
        if (!acceptsRowAction(results)) return;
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
        if (!acceptsRowAction(source)) return;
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
        AppearanceRow original = findGroup(returnGroupLabel);
        boolean assistive = returnGroupAccessibility;
        returnGroupLabel = 0;
        AppearanceRow target = original != null && original.isShown() ? original : hiddenOnly ? filterRow : null;
        focusWhenReady(target, assistive);
    }

    private void focusWhenReady(AppearanceRow target, boolean assistive) {
        if (target == null) return;
        AndroidUtilities.doOnPreDraw(target, () -> {
            if (!acceptsRowAction(target)) return;
            if (assistive && AndroidUtilities.isAccessibilityScreenReaderEnabled())
                target.performAccessibilityAction(AccessibilityNodeInfo.ACTION_ACCESSIBILITY_FOCUS, null);
            else if (!target.isInTouchMode()) target.requestFocus();
        });
    }

    private void control(LinearLayout card, LumaVisibilityRows.Entry item, int label, int icon) {
        Switch toggle = new Switch(card.getContext());
        AppearanceRow row = add(card, icon, label, toggle, () -> {
            // A queued key or accessibility action from a covered/previous screen is not a new edit.
            if (!acceptsRowAction(toggle)) return;
            boolean visible = !ModSettingsVisibility.isHidden(item.key);
            // Do not redo a tap against another window's newer choice.
            if (toggle.isChecked() == visible) ModSettingsVisibility.setHidden(item.key, visible);
            refreshChoices();
        });
        states.add(() -> {
            boolean visible = !hiddenChoices.contains(item.key);
            toggle.setChecked(visible, false);
            boolean heldBySection = visible && item != group.section && hiddenChoices.contains(group.section.key);
            String state = getString(heldBySection ? R.string.LumaMenuWhenSectionShown
                    : visible ? R.string.LumaMenuShown : R.string.LumaMenuHidden);
            row.setDetail(state);
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                row.setStateDescription(state);
            } else {
                row.setContentDescription(heldBySection ? getString(label) + ", " + state : getString(label));
            }
        });
    }

    private HashSet<String> scopeKeys() {
        HashSet<String> out = new HashSet<>();
        for (LumaVisibilityRows.Group g : groups) {
            if (group != null && g != group) continue;
            out.add(g.section.key);
            for (LumaVisibilityRows.Entry item : g.items) out.add(item.key);
        }
        return out;
    }

    private void confirmRestore(Set<String> scope, int title) {
        Activity owner = getParentActivity();
        int account = currentAccount;
        if (!ModDialogChoices.isCurrentOwner(this, owner, account)) return;
        Set<String> shown = ModSettingsVisibility.hiddenWithin(scope);
        if (shown.isEmpty()) return;
        AlertDialog confirm = new AlertDialog.Builder(owner, getResourceProvider())
                .setTitle(getString(title))
                .setMessage(group == null ? getString(R.string.LumaMenuRestoreConfirm) :
                        LocaleController.formatString(R.string.LumaMenuRestoreSectionConfirm, getString(group.section.label)))
                .setNegativeButton(getString(R.string.Cancel), null)
                .setPositiveButton(getString(R.string.LumaMenuRestoreAction), (dialog, which) -> {
                    if (!ModDialogChoices.acceptsClick(this, owner, account, dialog)) return;
                    // Preserve unknown rows from other client versions. Compare and edit the
                    // same preference snapshot so a concurrent window cannot lose its newer choice.
                    boolean same = group == null
                            ? ModSettingsVisibility.showKnownIfUnchanged(scope, shown)
                            : ModSettingsVisibility.showGroupIfUnchanged(scope, shown);
                    refreshChoices();
                    if (!same) {
                        Toast.makeText(owner, getString(R.string.LumaMenuChanged), Toast.LENGTH_LONG).show();
                    } else if (fragmentView != null) {
                        fragmentView.announceForAccessibility(getString(group == null
                                ? R.string.LumaMenuRestored : R.string.LumaMenuSectionRestored));
                    }
                }).create();
        DialogCapturePolicy.inherit(confirm, owner);
        showDialog(confirm);
    }

    private TextView hint(int text) {
        TextView hint = new TextView(content.getContext());
        hint.setGravity(LayoutHelper.getAbsoluteGravityStart() | Gravity.CENTER_VERTICAL);
        hint.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f);
        hint.setLineSpacing(dpf2(1.5f), 1f);
        hint.setText(getString(text));
        hint.setPadding(dp(6), dp(2), dp(6), dp(4));
        content.addView(hint, LayoutHelper.createLinear(-1, -2, 0, 0, 0, 8));
        hints.add(hint);
        return hint;
    }

    private LinearLayout card() {
        LumaSettingsSurface.SectionCard card = new LumaSettingsSurface.SectionCard(content.getContext());
        card.setPadding(0, dp(2), 0, dp(2));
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

    @Override public void onResume() {
        super.onResume();
        if (settingsBackdrop != null) {
            hasLumaWallpaper = settingsBackdrop.hasLumaWallpaper();
            settingsCardTransparency = hasLumaWallpaper ? SettingsBackdrop.getCardTransparency() : 0;
        }
        if (content != null) {
            refreshColors();
            refreshChoices();
        }
    }
    @Override public void onThemeColorsChanged() { super.onThemeColorsChanged(); if (content != null) refreshColors(); }

    private void refreshColors() {
        int base = getThemedColor(Theme.key_windowBackgroundGray);
        int surface = getThemedColor(Theme.key_windowBackgroundWhite);
        int primary = getThemedColor(Theme.key_windowBackgroundWhiteBlackText);
        int gray = getThemedColor(Theme.key_windowBackgroundWhiteGrayText);
        int accent = CustomUiConfig.getEffectiveAccent(getThemedColor(Theme.key_featuredStickers_addButton));
        int resolvedSurface = SettingsWallpaperStyle.resolveCardSurface(surface, settingsCardTransparency);
        boolean dark = SettingsWallpaperStyle.isDarkSurface(resolvedSurface);
        int cardFill;
        int rowSurface;
        int titleInk;
        int detailInk;
        if (settingsCardTransparency > 0) {
            SettingsActionInk.Section palette = SettingsActionInk.section(resolvedSurface, primary, gray, accent, settingsCardTransparency);
            cardFill = palette.fill();
            rowSurface = palette.fill() | 0xff000000;
            titleInk = palette.title();
            detailInk = palette.detail();
        } else {
            cardFill = resolvedSurface;
            rowSurface = resolvedSurface;
            titleInk = primary;
            detailInk = SettingsWallpaperStyle.readableSecondary(gray, resolvedSurface, 0);
        }
        fragmentView.invalidate();
        if (results != null) results.refreshColors(accent);
        for (LumaSettingsSurface.SectionCard card : cards) card.applySurface(cardFill, dark, settingsCardTransparency);
        for (TextView hint : hints) hint.setTextColor(CustomUiDrawHelper.readableText(gray, base));
        for (AppearanceRow row : rows) row.refresh(accent, rowSurface, titleInk, detailInk);
        refreshStatusBadges(surface, primary, accent, dark);
    }

    private void refreshStatusBadges(int surface, int primary, int accent, boolean dark) {
        if (summaryBadge == null || secondaryBadge == null) return;
        int totalItems = 0;
        int visibleItems = 0;
        boolean sectionHidden = false;
        if (group == null) {
            for (LumaVisibilityRows.Group g : groups) {
                boolean gHidden = hiddenChoices.contains(g.section.key);
                totalItems += g.items.size();
                if (!gHidden) {
                    for (LumaVisibilityRows.Entry item : g.items) {
                        if (!hiddenChoices.contains(item.key)) visibleItems++;
                    }
                }
            }
            secondaryBadge.setVisibility(hiddenOnly ? View.VISIBLE : View.GONE);
            if (hiddenOnly) {
                secondaryBadge.setText(getString(R.string.LumaMenuHiddenOnly));
                secondaryBadge.applyStyle(surface, primary, accent, true, dark, settingsCardTransparency);
            }
        } else {
            sectionHidden = hiddenChoices.contains(group.section.key);
            totalItems = group.items.size();
            for (LumaVisibilityRows.Entry item : group.items) {
                if (!hiddenChoices.contains(item.key)) visibleItems++;
            }
            secondaryBadge.setVisibility(sectionHidden ? View.VISIBLE : View.GONE);
            if (sectionHidden) {
                secondaryBadge.setText(getString(group.containsOfficial
                        ? R.string.LumaMenuModEntriesHidden : R.string.LumaMenuSectionHidden));
                secondaryBadge.applyStyle(surface, primary, 0xFFF5A623, true, dark, settingsCardTransparency);
            }
        }
        boolean allShown = !sectionHidden && visibleItems == totalItems;
        summaryBadge.setText(LocaleController.formatString(R.string.LumaMenuCount, visibleItems, totalItems));
        summaryBadge.applyStyle(surface, primary, allShown ? accent : 0xFFF5A623, !allShown || totalItems > 0, dark, settingsCardTransparency);
    }

    private void refreshChoices() {
        AppearanceRow focused = null;
        boolean assistive = false;
        if (hiddenOnly && filterRow != null && acceptsRowAction(fragmentView) && results == null) {
            for (AppearanceRow row : rows) {
                if (row.isAccessibilityFocused() || row.hasFocus()) {
                    focused = row;
                    assistive = row.isAccessibilityFocused();
                    if (assistive) break;
                }
            }
        }
        // Every count and filtered row in this draw is based on the same preference snapshot.
        hiddenChoices = ModSettingsVisibility.hiddenWithin(knownScope);
        for (Runnable action : states) action.run();
        int surface = getThemedColor(Theme.key_windowBackgroundWhite);
        int primary = getThemedColor(Theme.key_windowBackgroundWhiteBlackText);
        int accent = CustomUiConfig.getEffectiveAccent(getThemedColor(Theme.key_featuredStickers_addButton));
        refreshStatusBadges(surface, primary, accent, SettingsWallpaperStyle.isDarkSurface(
                SettingsWallpaperStyle.resolveCardSurface(surface, settingsCardTransparency)));
        if (focused != null && !focused.isShown()) focusWhenReady(filterRow, assistive);
    }
}
