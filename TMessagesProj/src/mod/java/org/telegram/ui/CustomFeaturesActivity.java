package org.telegram.ui;

import static org.telegram.messenger.AndroidUtilities.dp;
import static org.telegram.messenger.LocaleController.getString;

import android.app.Dialog;
import android.content.Context;
import android.graphics.Color;
import android.os.Build;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import androidx.core.graphics.ColorUtils;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.NotificationCenter;
import org.telegram.messenger.R;
import org.telegram.messenger.SharedConfig;
import org.telegram.messenger.forkgram.ChatGlassStyle;
import org.telegram.messenger.forkgram.CustomUiConfig;
import org.telegram.messenger.forkgram.MainScreenBackground;
import org.telegram.messenger.forkgram.SmartChatSorter;
import org.telegram.ui.ActionBar.ActionBar;
import org.telegram.ui.ActionBar.BaseFragment;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Components.AppearanceRow;
import org.telegram.ui.Components.ChatSorterBottomSheet;
import org.telegram.ui.Components.ChatStyleBottomSheet;
import org.telegram.ui.Components.CustomUiDrawHelper;
import org.telegram.ui.Components.GlassStylePicker;
import org.telegram.ui.Components.InterfaceModeSelector;
import org.telegram.ui.Components.LayoutHelper;
import org.telegram.ui.Components.QuickControlCenterSheet;
import org.telegram.ui.Components.Switch;

import java.util.ArrayList;

public class CustomFeaturesActivity extends BaseFragment implements NotificationCenter.NotificationCenterDelegate {
    private final ArrayList<AppearanceRow> rows = new ArrayList<>();
    private final ArrayList<TextView> shortcuts = new ArrayList<>();
    private final ArrayList<LinearLayout> cards = new ArrayList<>();
    private final ArrayList<TextView> notes = new ArrayList<>();
    private InterfaceModeSelector modes;
    private LinearLayout categories;
    private TextView basicHint;
    private AppearanceRow studio, background, wallpaper, glass, sorter;
    private Switch carousel, autoHide;

    @Override
    public boolean onFragmentCreate() {
        NotificationCenter center = NotificationCenter.getGlobalInstance();
        center.addObserver(this, NotificationCenter.mainScreenBgChangedFork);
        center.addObserver(this, NotificationCenter.chatGlassStyleChangedFork);
        center.addObserver(this, NotificationCenter.customUiStyleChangedFork);
        return super.onFragmentCreate();
    }

    @Override
    public void onFragmentDestroy() {
        NotificationCenter center = NotificationCenter.getGlobalInstance();
        center.removeObserver(this, NotificationCenter.mainScreenBgChangedFork);
        center.removeObserver(this, NotificationCenter.chatGlassStyleChangedFork);
        center.removeObserver(this, NotificationCenter.customUiStyleChangedFork);
        super.onFragmentDestroy();
    }

    @Override
    public void onResume() {
        super.onResume();
        MainScreenBackground.syncSystemWallpaperWindow(getParentActivity(), false, 0);
        if (fragmentView == null) return;
        refreshAppearance();
        refreshBackground(false);
        refreshGlass();
        refreshSorter();
    }

    @Override
    protected void onDialogDismiss(Dialog dialog) {
        super.onDialogDismiss(dialog);
        if (dialog instanceof ChatSorterBottomSheet && fragmentView != null) refreshSorter();
    }

    private void refreshSorter() {
        int count = SmartChatSorter.getPreviouslySortedCount(currentAccount);
        sorter.setDetail(count > 0 ? LocaleController.formatString(R.string.ModFeatureSorterCount, count) : null);
    }

    @Override
    public void didReceivedNotification(int id, int account, Object... args) {
        if (fragmentView == null || isPaused()) return;
        if (id == NotificationCenter.mainScreenBgChangedFork) {
            refreshBackground(SharedConfig.animationsEnabled());
        } else if (id == NotificationCenter.chatGlassStyleChangedFork) {
            refreshGlass();
        } else if (id == NotificationCenter.customUiStyleChangedFork) {
            refreshAppearance();
        }
    }

    @Override
    public void onThemeColorsChanged() {
        super.onThemeColorsChanged();
        if (fragmentView != null) refreshAppearance();
    }

    @Override
    public View createView(Context context) {
        actionBar.setBackButtonImage(R.drawable.ic_ab_back);
        actionBar.setAllowOverlayTitle(true);
        actionBar.setTitle(getString(R.string.ModSettingsTitle));
        actionBar.setActionBarMenuOnItemClick(new ActionBar.ActionBarMenuOnItemClick() {
            @Override
            public void onItemClick(int id) {
                if (id == -1) finishFragment();
            }
        });

        rows.clear();
        shortcuts.clear();
        cards.clear();
        notes.clear();
        ScrollView scroll = new ScrollView(context);
        scroll.setLayoutDirection(LocaleController.isRTL ? View.LAYOUT_DIRECTION_RTL : View.LAYOUT_DIRECTION_LTR);
        scroll.setVerticalScrollBarEnabled(false);
        LinearLayout content = new LinearLayout(context);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(dp(12), dp(12), dp(12), dp(24));
        scroll.addView(content, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));

        LinearLayout quick = section(content, R.string.ModQuickAccess);
        studio = row(quick, R.drawable.msg_palette, R.string.CustomStudioTitle, null,
                () -> presentFragment(new CustomInterfaceStudioActivity()));
        wallpaper = row(quick, R.drawable.msg_gallery, R.string.ModItemWallpapers, null,
                () -> presentFragment(new MainScreenStyleActivity(true)));
        row(quick, R.drawable.msg_customize, R.string.ControlCenterTitle, null, () -> {
            if (getParentActivity() != null) showDialog(new QuickControlCenterSheet(this));
        });

        LinearLayout appearance = section(content, R.string.CustomStudioSectionTitle);
        modes = new InterfaceModeSelector(context, CustomUiConfig::setInterfaceMode);
        appearance.addView(modes, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 10, 4, 10, 4));
        categories = new LinearLayout(context);
        categories.setOrientation(LinearLayout.VERTICAL);
        addShortcuts(R.string.CustomStudioCatButtons, CustomInterfaceStudioActivity.CAT_BUTTONS,
                R.string.CustomStudioCatPanels, CustomInterfaceStudioActivity.CAT_PANELS);
        addShortcuts(R.string.CustomStudioCatRows, CustomInterfaceStudioActivity.CAT_ROWS,
                R.string.CustomStudioCatChat, CustomInterfaceStudioActivity.CAT_CHAT);
        appearance.addView(categories, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 10, 0, 10, 8));
        basicHint = note(content, R.string.CustomStudioSectionInfo);

        LinearLayout main = section(content, R.string.ModSectionMainScreen);
        background = row(main, R.drawable.msg_background, R.string.MainBgMenuItem, null,
                () -> presentFragment(new MainScreenStyleActivity(false)));
        carousel = new Switch(context);
        row(main, R.drawable.msg_folders, R.string.MainBgFolderCarousel, carousel,
                () -> MainScreenBackground.setFolderCarouselEnabled(!MainScreenBackground.isFolderCarouselEnabled()));
        autoHide = new Switch(context);
        row(main, R.drawable.msg_archive_hide, R.string.MainBgAutoHideBars, autoHide,
                () -> MainScreenBackground.setAutoHideBarsEnabled(!MainScreenBackground.isAutoHideBarsEnabled()));
        note(content, R.string.ModSectionMainInfo);

        LinearLayout tools = section(content, R.string.ModSectionTools);
        glass = row(tools, R.drawable.msg_msgbubble, R.string.ChatStyleMenuItem, null, () -> {
            if (getParentActivity() != null) showDialog(new ChatStyleBottomSheet(getParentActivity(), null));
        });
        sorter = row(tools, R.drawable.msg_viewchats, R.string.ChatSorterTitle, null, () -> {
            if (getParentActivity() != null) showDialog(new ChatSorterBottomSheet(this));
        });
        row(tools, R.drawable.msg_limit_accounts, R.string.AccountGalleryMenuItem, null,
                () -> presentFragment(new AccountGalleryActivity()));
        LinearLayout reset = section(content, R.string.ModResetTitle);
        row(reset, R.drawable.msg_reset, R.string.ModResetTitle, null, () -> ModResetDialog.show(this));
        note(content, R.string.ModResetHint);

        fragmentView = scroll;
        refreshAppearance();
        refreshBackground(false);
        refreshGlass();
        refreshSorter();
        return scroll;
    }

    private LinearLayout section(LinearLayout content, int title) {
        Context context = content.getContext();
        LinearLayout card = new LinearLayout(context);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setClipToOutline(true);
        card.setPadding(0, dp(12), 0, dp(4));
        TextView heading = new TextView(context);
        heading.setText(getString(title));
        heading.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 16);
        heading.setTypeface(AndroidUtilities.bold());
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) heading.setAccessibilityHeading(true);
        card.addView(heading, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 14, 0, 14, 4));
        content.addView(card, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, cards.isEmpty() ? 0 : 14, 0, 0));
        cards.add(card);
        return card;
    }

    private TextView note(LinearLayout content, int text) {
        TextView note = new TextView(content.getContext());
        note.setText(getString(text));
        note.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 13);
        content.addView(note, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 10, 7, 10, 0));
        notes.add(note);
        return note;
    }

    private AppearanceRow row(LinearLayout card, int icon, int title, Switch toggle, Runnable open) {
        AppearanceRow row = new AppearanceRow(card.getContext(), icon, title, toggle, open);
        card.addView(row, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));
        rows.add(row);
        return row;
    }

    private void addShortcuts(int leftTitle, int leftCategory, int rightTitle, int rightCategory) {
        LinearLayout line = new LinearLayout(categories.getContext());
        line.addView(shortcut(leftTitle, leftCategory), new LinearLayout.LayoutParams(0, LayoutHelper.WRAP_CONTENT, 1));
        line.addView(new View(line.getContext()), LayoutHelper.createLinear(6, 1));
        line.addView(shortcut(rightTitle, rightCategory), new LinearLayout.LayoutParams(0, LayoutHelper.WRAP_CONTENT, 1));
        categories.addView(line, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 4, 0, 2));
    }

    private TextView shortcut(int title, int category) {
        TextView view = new TextView(categories.getContext());
        view.setText(getString(title));
        view.setGravity(Gravity.CENTER);
        view.setMinHeight(dp(48));
        view.setTypeface(AndroidUtilities.bold());
        view.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 14);
        view.setPadding(dp(6), dp(6), dp(6), dp(6));
        view.setOnClickListener(v -> presentFragment(CustomInterfaceStudioActivity.forCategory(category)));
        shortcuts.add(view);
        return view;
    }

    private void refreshAppearance() {
        int base = Theme.getColor(Theme.key_windowBackgroundGray);
        int surface = Theme.getColor(Theme.key_windowBackgroundWhite);
        int primary = Theme.getColor(Theme.key_windowBackgroundWhiteBlackText);
        int gray = Theme.getColor(Theme.key_windowBackgroundWhiteGrayText);
        int secondary = CustomUiDrawHelper.readableText(gray, surface);
        int accent = ColorUtils.setAlphaComponent(CustomUiConfig.getEffectiveAccent(
                Theme.getColor(Theme.key_featuredStickers_addButton)), 255);
        fragmentView.setBackgroundColor(base);
        for (LinearLayout card : cards) {
            card.setBackground(Theme.createRoundRectDrawable(dp(18), surface));
            ((TextView) card.getChildAt(0)).setTextColor(primary);
        }
        for (TextView note : notes) note.setTextColor(CustomUiDrawHelper.readableText(gray, base));
        for (AppearanceRow row : rows) row.refresh(accent, surface, primary, secondary);
        modes.refresh(accent, base);
        boolean custom = CustomUiConfig.isCustomMode();
        categories.setVisibility(custom ? View.VISIBLE : View.GONE);
        basicHint.setVisibility(custom ? View.GONE : View.VISIBLE);
        studio.setDetail(custom ? CustomInterfaceStudioActivity.presetName(CustomUiConfig.getActivePreset())
                : getString(R.string.CustomStudioModeBasic));
        int tint = ColorUtils.blendARGB(surface, accent, Theme.isCurrentThemeDark() ? 0.18f : 0.10f);
        int ink = CustomUiDrawHelper.readableText(accent, tint);
        for (TextView shortcut : shortcuts) {
            shortcut.setTextColor(ink);
            shortcut.setBackground(Theme.createSimpleSelectorRoundRectDrawable(dp(12), tint,
                    Theme.getColor(Theme.key_listSelector), Color.WHITE));
        }
    }

    private void refreshBackground(boolean animated) {
        carousel.setChecked(MainScreenBackground.isFolderCarouselEnabled(), animated);
        autoHide.setChecked(MainScreenBackground.isAutoHideBarsEnabled(), animated);
        background.setDetail(MainScreenBackground.isActive()
                ? getString(R.string.MainBgTransparency) + " " + Math.round(100f * MainScreenBackground.getTransparencyStep() / MainScreenBackground.MAX_STEP) + "%"
                : getString(R.string.MainBgDefault));
        wallpaper.setDetail(WallpaperPreset.nameForSource(MainScreenBackground.getSource()));
    }

    private void refreshGlass() {
        boolean isDefault = ChatGlassStyle.getBlurStep() == 0 && ChatGlassStyle.getBubbleTransparencyStep() == 0
                && ChatGlassStyle.getStyle() == MainScreenBackground.STYLE_NORMAL;
        glass.setDetail(isDefault ? getString(R.string.MainBgDefault) : GlassStylePicker.styleName(ChatGlassStyle.getStyle()));
    }
}
