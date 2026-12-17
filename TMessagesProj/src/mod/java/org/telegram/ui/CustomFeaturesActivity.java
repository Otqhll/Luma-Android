package org.telegram.ui;

import static org.telegram.messenger.AndroidUtilities.dp;
import static org.telegram.messenger.LocaleController.getString;

import android.app.Dialog;
import android.content.Context;
import android.graphics.Color;
import android.graphics.Rect;
import android.os.Build;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.EditText;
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
import org.telegram.messenger.forkgram.ModPrivacy;
import org.telegram.messenger.forkgram.ModTabs;
import org.telegram.messenger.forkgram.PersonalOption;
import org.telegram.messenger.forkgram.SmartChatSorter;
import org.telegram.ui.ActionBar.ActionBar;
import org.telegram.ui.ActionBar.ActionBarMenuItem;
import org.telegram.ui.ActionBar.BaseFragment;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Components.AppearanceRow;
import org.telegram.ui.Components.ChatSorterBottomSheet;
import org.telegram.ui.Components.ChatStyleBottomSheet;
import org.telegram.ui.Components.CustomUiDrawHelper;
import org.telegram.ui.Components.GlassStylePicker;
import org.telegram.ui.Components.InterfaceModeSelector;
import org.telegram.ui.Components.LayoutHelper;
import org.telegram.ui.Components.OptionSelector;
import org.telegram.ui.Components.QuickControlCenterSheet;
import org.telegram.ui.Components.Switch;

import java.util.ArrayList;
import java.util.EnumMap;

public class CustomFeaturesActivity extends BaseFragment implements NotificationCenter.NotificationCenterDelegate {
    private static final int MENU_SEARCH = 1;
    private static final int[] SECTION_TITLES = {R.string.ModPriorityImportant,
            R.string.CustomStudioSectionTitle, R.string.ModPriorityMore};
    private final ArrayList<AppearanceRow> rows = new ArrayList<>();
    private final ArrayList<TextView> shortcuts = new ArrayList<>();
    private final ArrayList<LinearLayout> cards = new ArrayList<>();
    private final ArrayList<TextView> notes = new ArrayList<>();
    private InterfaceModeSelector modes;
    private LinearLayout categories;
    private TextView basicHint;
    private AppearanceRow studio, background, wallpaper, glass, sorter;
    private Switch carousel, autoHide, hideDock;
    private final EnumMap<PersonalOption, Switch> optionSwitches = new EnumMap<>(PersonalOption.class);
    private final LinearLayout[] pages = new LinearLayout[SECTION_TITLES.length];
    private OptionSelector sections;
    private ScrollView scroll;
    private AppearanceRow quickControls, profileGallery;
    private int currentSection;

    @Override
    public boolean canBeginSlide() {
        return actionBar == null || !actionBar.isSearchFieldVisible();
    }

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
        if (fragmentView == null) return;
        if (dialog instanceof ChatSorterBottomSheet) refreshSorter();
        if (dialog instanceof QuickControlCenterSheet) refreshOptions();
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
        optionSwitches.clear();
        LinearLayout root = new LinearLayout(context);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setLayoutDirection(LocaleController.isRTL ? View.LAYOUT_DIRECTION_RTL : View.LAYOUT_DIRECTION_LTR);
        sections = new OptionSelector(context, this::selectSection, SECTION_TITLES);
        root.addView(sections, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 12, 8, 12, 0));
        scroll = new ScrollView(context);
        scroll.setVerticalScrollBarEnabled(false);
        root.addView(scroll, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, 0, 1f));
        LinearLayout content = new LinearLayout(context);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(dp(12), dp(12), dp(12), dp(24));
        scroll.addView(content, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));
        for (int i = 0; i < pages.length; i++) {
            pages[i] = new LinearLayout(context);
            pages[i].setOrientation(LinearLayout.VERTICAL);
            content.addView(pages[i], LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));
        }

        LinearLayout important = section(pages[0], R.string.ModPriorityPrivacy);
        quickControls = row(important, R.drawable.msg_secret, R.string.ControlCenterTitle, null, () -> {
            if (getParentActivity() != null) showDialog(new QuickControlCenterSheet(this));
        });
        profileGallery = row(important, R.drawable.msg_limit_accounts, R.string.AccountGalleryMenuItem, null,
                () -> presentFragment(new AccountGalleryActivity()));
        row(important, R.drawable.msg_gift_premium, R.string.ModTryTitle, null,
                () -> GiftTryOnDialog.show(getParentActivity(), currentAccount, null, getResourceProvider()))
                .setDetail(getString(R.string.ModGiftMenuHint));
        option(important, PersonalOption.GIFT_ANIMATIONS, R.drawable.msg_customize, R.string.ModGiftAnimations)
                .setDetail(getString(R.string.ModGiftEffectHint));

        LinearLayout chats = section(pages[0], R.string.ModChatTools);
        option(chats, PersonalOption.FIRST_MESSAGE, R.drawable.msg_go_up, R.string.ModFirstMessage)
                .setDetail(getString(R.string.ModFirstMessageHint));
        option(chats, PersonalOption.COPY_PEER_ID, R.drawable.msg_copy, R.string.ModCopyPeerId)
                .setDetail(getString(R.string.ModCopyPeerIdHint));
        option(chats, PersonalOption.MESSAGE_SECONDS, R.drawable.msg_recent, R.string.ModMessageSeconds);
        option(chats, PersonalOption.CONFIRM_CALLS, R.drawable.msg_calls, R.string.ModConfirmCalls)
                .setDetail(getString(R.string.ModConfirmCallsHint));
        option(chats, PersonalOption.BLOCK_DOUBLE_TAP, R.drawable.msg_reactions, R.string.ModBlockDoubleTap)
                .setDetail(getString(R.string.ModBlockDoubleTapHint));
        option(chats, PersonalOption.BLOCK_NEXT_SWIPE, R.drawable.msg_channel, R.string.ModBlockNextSwipe)
                .setDetail(getString(R.string.ModBlockNextSwipeHint));

        LinearLayout alerts = section(pages[0], R.string.Notifications);
        option(alerts, PersonalOption.FAST_NOTIFICATIONS, R.drawable.msg_notifications, R.string.ModFastNotifications)
                .setDetail(getString(R.string.ModFastNotificationsHint));
        row(alerts, R.drawable.msg_unmute, R.string.NotificationsAndSounds, null,
                () -> presentFragment(new NotificationsSettingsActivity()));

        LinearLayout appearance = section(pages[1], R.string.CustomStudioSectionTitle);
        studio = row(appearance, R.drawable.msg_palette, R.string.CustomStudioTitle, null,
                () -> presentFragment(new CustomInterfaceStudioActivity()));
        modes = new InterfaceModeSelector(context, CustomUiConfig::setInterfaceMode);
        appearance.addView(modes, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 10, 4, 10, 4));
        categories = new LinearLayout(context);
        categories.setOrientation(LinearLayout.VERTICAL);
        addShortcuts(R.string.CustomStudioCatButtons, CustomInterfaceStudioActivity.CAT_BUTTONS,
                R.string.CustomStudioCatPanels, CustomInterfaceStudioActivity.CAT_PANELS);
        addShortcuts(R.string.CustomStudioCatRows, CustomInterfaceStudioActivity.CAT_ROWS,
                R.string.CustomStudioCatChat, CustomInterfaceStudioActivity.CAT_CHAT);
        appearance.addView(categories, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 10, 0, 10, 8));
        basicHint = note(pages[1], R.string.CustomStudioSectionInfo);

        LinearLayout main = section(pages[1], R.string.ModSectionMainScreen);
        wallpaper = row(main, R.drawable.msg_gallery, R.string.ModItemWallpapers, null,
                () -> presentFragment(new MainScreenStyleActivity(true)));
        option(main, PersonalOption.CHANNEL_WALLPAPER, R.drawable.msg_background, R.string.ModChannelWallpaper)
                .setDetail(getString(R.string.ModChannelWallpaperHint));
        background = row(main, R.drawable.msg_background, R.string.MainBgMenuItem, null,
                () -> presentFragment(new MainScreenStyleActivity(false)));
        carousel = new Switch(context);
        row(main, R.drawable.msg_folders, R.string.MainBgFolderCarousel, carousel,
                () -> MainScreenBackground.setFolderCarouselEnabled(!MainScreenBackground.isFolderCarouselEnabled()));
        autoHide = new Switch(context);
        row(main, R.drawable.msg_archive_hide, R.string.MainBgAutoHideBars, autoHide,
                () -> MainScreenBackground.setAutoHideBarsEnabled(!MainScreenBackground.isAutoHideBarsEnabled()));
        hideDock = new Switch(context);
        row(main, R.drawable.msg_settings, R.string.ModHideDock, hideDock, () -> {
            ModTabs.setHidden(currentAccount, !ModTabs.isHidden(currentAccount));
            hideDock.setChecked(ModTabs.isHidden(currentAccount), SharedConfig.animationsEnabled());
        });
        note(pages[1], R.string.ModSectionMainInfo);
        LinearLayout chat = section(pages[1], R.string.CustomStudioCatChat);
        glass = row(chat, R.drawable.msg_msgbubble, R.string.ChatStyleMenuItem, null, () -> {
            if (getParentActivity() != null) showDialog(new ChatStyleBottomSheet(getParentActivity(), null));
        });

        LinearLayout messages = section(pages[2], R.string.ModMessageTools);
        option(messages, PersonalOption.MESSAGE_DETAILS, R.drawable.msg_info, R.string.ModMessageDetails)
                .setDetail(getString(R.string.ModMessageDetailsHint));
        option(messages, PersonalOption.QUICK_ACCESS, R.drawable.msg_list, R.string.ModChatShortcuts)
                .setDetail(getString(R.string.ModChatShortcutsHint));
        option(messages, PersonalOption.HIDE_KEYBOARD_SCROLL, R.drawable.msg_text_outlined, R.string.ModScrollKeyboard);
        option(messages, PersonalOption.KEEP_CHAT_AWAKE, R.drawable.msg_views, R.string.ModKeepChatAwake)
                .setDetail(getString(R.string.ModKeepChatAwakeHint));
        option(messages, PersonalOption.NO_LINK_PREVIEWS, R.drawable.msg_link, R.string.ModNoPreviews)
                .setDetail(getString(R.string.ModNoPreviewsHint));
        option(messages, PersonalOption.CONFIRM_STICKER, R.drawable.msg_sticker, R.string.ModConfirmSticker)
                .setDetail(getString(R.string.ModConfirmPanelHint));
        option(messages, PersonalOption.CONFIRM_GIF, R.drawable.msg_gif, R.string.ModConfirmGif)
                .setDetail(getString(R.string.ModConfirmPanelHint));

        LinearLayout tools = section(pages[2], R.string.ModSectionTools);
        row(tools, R.drawable.msg_filled_data_music, R.string.ModMusicTitle, null,
                () -> presentFragment(new MusicFolderActivity(currentAccount))).setDetail(getString(R.string.ModMusicSubtitle));
        sorter = row(tools, R.drawable.msg_viewchats, R.string.ChatSorterTitle, null, () -> {
            if (getParentActivity() != null) showDialog(new ChatSorterBottomSheet(this));
        });
        LinearLayout reset = section(pages[2], R.string.ModPriorityReset);
        row(reset, R.drawable.msg_bot, R.string.ModReviewBots, null, () -> BotReview.show(this))
                .setDetail(getString(R.string.ModReviewBotsHint));
        row(reset, R.drawable.msg_reset, R.string.ModResetTitle, null, () -> ModResetDialog.show(this));
        note(pages[2], R.string.ModResetHint);

        fragmentView = root;
        setupSearch(root, content);
        selectSection(currentSection);
        refreshAppearance();
        refreshBackground(false);
        refreshGlass();
        refreshSorter();
        return root;
    }

    private void setupSearch(LinearLayout root, LinearLayout content) {
        ActionBarMenuItem search = actionBar.createMenu().addItem(MENU_SEARCH, R.drawable.outline_header_search)
                .setIsSearchField(true);
        String hint = getString(R.string.ModSettingsSearch);
        search.setContentDescription(hint);
        search.setSearchFieldHint(hint);
        search.setActionBarMenuItemSearchListener(new ActionBarMenuItem.ActionBarMenuItemSearchListener() {
            private StudioSearchList results;

            @Override
            public void onSearchExpand() {
                SettingsSearchIndex index = new SettingsSearchIndex();
                for (int i = 0; i < pages.length; i++) indexSection(index, i, content);
                int accent = CustomUiConfig.getEffectiveAccent(Theme.getColor(Theme.key_featuredStickers_addButton));
                results = new StudioSearchList(root.getContext(), accent, index);
                sections.setVisibility(View.GONE);
                scroll.setVisibility(View.GONE);
                root.addView(results, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, 0, 1f));
            }

            @Override
            public void onTextChanged(EditText editText) {
                if (results != null) results.search(editText.getText().toString());
            }

            @Override
            public void onSearchPressed(EditText editText) {
                if (results != null) results.submit();
            }

            @Override
            public void onSearchCollapse() {
                if (results != null) root.removeView(results);
                results = null;
                sections.setVisibility(View.VISIBLE);
                scroll.setVisibility(View.VISIBLE);
            }
        });
    }

    private void indexSection(SettingsSearchIndex index, int page, LinearLayout content) {
        String tab = getString(SECTION_TITLES[page]);
        for (LinearLayout card : cards) {
            if (card.getParent() != pages[page] || card.getVisibility() != View.VISIBLE) continue;
            String group = ((TextView) card.getChildAt(0)).getText().toString();
            for (int i = 1; i < card.getChildCount(); i++) {
                View item = card.getChildAt(i);
                if (item.getVisibility() != View.VISIBLE) continue;
                if (item instanceof AppearanceRow) {
                    index.addSetting(((AppearanceRow) item).getSearchTitle(), tab, group,
                            () -> revealSetting(page, content, item));
                } else if (item == modes) {
                    index.addSetting(getString(R.string.CustomStudioModeRow), tab, group,
                            () -> revealSetting(page, content, modes.getChildAt(CustomUiConfig.getInterfaceMode())));
                } else if (item == categories) {
                    for (TextView shortcut : shortcuts) {
                        if (shortcut.getVisibility() != View.VISIBLE) continue;
                        index.addSetting(shortcut.getText().toString(), tab, group,
                                () -> revealSetting(page, content, shortcut));
                    }
                }
            }
        }
    }

    // Reveal the original control. A search result must never change a setting or run an action.
    private void revealSetting(int page, LinearLayout content, View target) {
        actionBar.closeSearchField();
        selectSection(page);
        AndroidUtilities.doOnPreDraw(content, () -> {
            if (currentSection != page || target == null || !target.isShown()) return;
            Rect bounds = new Rect();
            target.getDrawingRect(bounds);
            content.offsetDescendantRectToMyCoords(target, bounds);
            scroll.scrollTo(0, Math.max(0, bounds.top - dp(12)));
            if (AndroidUtilities.isAccessibilityScreenReaderEnabled()) {
                target.performAccessibilityAction(AccessibilityNodeInfo.ACTION_ACCESSIBILITY_FOCUS, null);
            } else if (!target.isInTouchMode()) {
                target.requestFocus();
            }
            CustomInterfaceStudioActivity.highlightResult(target);
        });
    }

    private void selectSection(int index) {
        currentSection = index;
        for (int i = 0; i < pages.length; i++) {
            pages[i].setVisibility(i == index ? View.VISIBLE : View.GONE);
        }
        scroll.scrollTo(0, 0);
        refreshSections();
    }

    private void refreshSections() {
        int surface = Theme.getColor(Theme.key_windowBackgroundWhite);
        sections.refresh(currentSection, CustomUiConfig.getEffectiveAccent(
                Theme.getColor(Theme.key_featuredStickers_addButton)), surface);
    }

    private AppearanceRow option(LinearLayout group, PersonalOption option, int icon, int label) {
        Switch toggle = new Switch(group.getContext());
        optionSwitches.put(option, toggle);
        return row(group, icon, label, toggle, () -> {
            boolean enabled = !option.enabled();
            option.setEnabled(enabled);
            if (option == PersonalOption.CHANNEL_WALLPAPER) {
                NotificationCenter.getGlobalInstance().postNotificationName(NotificationCenter.mainScreenBgChangedFork);
            }
            toggle.setChecked(enabled, SharedConfig.animationsEnabled());
        });
    }

    private void refreshOptions() {
        for (PersonalOption option : optionSwitches.keySet()) {
            optionSwitches.get(option).setChecked(option.enabled(), false);
        }
        profileGallery.setDetail(getString(PersonalOption.PROFILE_CARDS.enabled()
                ? R.string.ModProfilesCards : R.string.ModProfilesList));
        quickControls.setDetail(getString(ModPrivacy.isLocked() ? R.string.ModPrivacyLocked
                : ModPrivacy.hideSensitiveData() ? R.string.ModPrivacyActive : R.string.ModPrivacyControls));
        hideDock.setChecked(ModTabs.isHidden(currentAccount), false);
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
        content.addView(card, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, content.getChildCount() == 0 ? 0 : 14, 0, 0));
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
        view.setFocusable(true);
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
        refreshSections();
        refreshOptions();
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
