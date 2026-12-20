package org.telegram.ui;

import static org.telegram.messenger.AndroidUtilities.dp;
import static org.telegram.messenger.LocaleController.getString;

import android.app.Dialog;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Rect;
import android.os.Build;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.core.graphics.ColorUtils;

import org.telegram.lumaassistant.AssistantActivity;
import org.telegram.lumamotion.LumaMotion;
import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.NotificationCenter;
import org.telegram.messenger.R;
import org.telegram.messenger.SharedConfig;
import org.telegram.messenger.Utilities;
import org.telegram.messenger.browser.Browser;
import org.telegram.messenger.forkgram.ChatGlassStyle;
import org.telegram.messenger.forkgram.CustomUiConfig;
import org.telegram.messenger.forkgram.LumaBuildInfo;
import org.telegram.messenger.forkgram.LumaReleaseChecker;
import org.telegram.messenger.forkgram.MainScreenBackground;
import org.telegram.messenger.forkgram.ModPrivacy;
import org.telegram.messenger.forkgram.ModTabs;
import org.telegram.messenger.forkgram.PersonalOption;
import org.telegram.messenger.forkgram.SmartChatSorter;
import org.telegram.ui.ActionBar.ActionBar;
import org.telegram.ui.ActionBar.ActionBarMenuItem;
import org.telegram.ui.ActionBar.AlertDialog;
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
import org.telegram.ui.Components.SettingsActionInk;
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
    private TextView emptyTab;
    private AppearanceRow studio, background, wallpaper, glass, sorter, updateRow;
    private boolean checkingUpdate;
    private Switch carousel, autoHide, hideDock, lumaMotion;
    private final EnumMap<PersonalOption, Switch> optionSwitches = new EnumMap<>(PersonalOption.class);
    private final EnumMap<PersonalOption, LumaOptionResetAction> resetActions = new EnumMap<>(PersonalOption.class);
    private final LinearLayout[] pages = new LinearLayout[SECTION_TITLES.length];
    private OptionSelector sections;
    private ScrollView scroll;
    private StudioSearchList searchResults;
    private final StudioSearchList.FindShortcut findShortcut = new StudioSearchList.FindShortcut(
            () -> !isPaused() && !isFinishing() && isLastFragment(),
            () -> {
                if (searchResults == null) actionBar.openSearchField(false);
                else searchResults.focusQuery();
            });
    private int searchSession;
    private AppearanceRow quickControls, profileGallery;
    private SettingsBackdrop settingsBackdrop;
    private int settingsCardTransparency;
    private boolean settingsBackdropVisible;
    private int currentSection;
    private final LumaVisibilityRows visibility = new LumaVisibilityRows();
    private AppearanceRow manageVisibility;
    private LinearLayout managementCard;
    private Runnable refreshFilteredSearch;
    private boolean returnToVisibilityManager;
    private boolean returnToVisibilityManagerA11y;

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
        if (settingsBackdrop != null) settingsBackdrop.setForegroundActive(settingsBackdropVisible);
        if (fragmentView == null) return;
        refreshAppearance();
        refreshBackground(false);
        refreshGlass();
        refreshSorter();
        refreshResetActions();
    }

    @Override
    protected void onDialogDismiss(Dialog dialog) {
        super.onDialogDismiss(dialog);
        if (fragmentView == null) return;
        if (dialog instanceof ChatSorterBottomSheet) refreshSorter();
        if (dialog instanceof QuickControlCenterSheet) {
            refreshOptions();
            refreshResetActions();
        }
    }

    private void refreshSorter() {
        int count = SmartChatSorter.getPreviouslySortedCount(currentAccount);
        sorter.setDetail(count > 0 ? LocaleController.formatString(R.string.ModFeatureSorterCount, count) : null);
    }

    private void checkForUpdates() {
        Context context = getParentActivity();
        if (context == null || checkingUpdate) return;
        checkingUpdate = true;
        if (updateRow != null) updateRow.setDetail(getString(R.string.LumaCheckingUpdates));
        Utilities.globalQueue.postRunnable(() -> {
            LumaReleaseChecker.ReleaseInfo found = null;
            boolean failed = false;
            try {
                found = LumaReleaseChecker.fetchLatestSync();
            } catch (Exception ignored) {
                failed = true;
            }
            final LumaReleaseChecker.ReleaseInfo release = found;
            final boolean error = failed;
            AndroidUtilities.runOnUIThread(() -> {
                checkingUpdate = false;
                if (updateRow != null) {
                    updateRow.setDetail(LumaBuildInfo.RELEASE_BUILD > 0
                            ? LocaleController.formatString(R.string.LumaCurrentBuild, LumaBuildInfo.RELEASE_BUILD)
                            : getString(R.string.LumaCheckUpdatesHint));
                }
                Context act = getParentActivity();
                if (act == null || fragmentView == null || isFinishing()) return;
                if (error || release == null) {
                    Toast.makeText(act, getString(R.string.LumaUpdatesFailed), Toast.LENGTH_SHORT).show();
                    return;
                }
                int current = LumaBuildInfo.RELEASE_BUILD;
                boolean newer = LumaReleaseChecker.isNewerBuild(current, release);
                String title;
                if (newer) {
                    title = LocaleController.formatString(R.string.LumaUpdateAvailableTitle, release.title);
                } else if (current > 0 && release.buildNumber == current) {
                    title = getString(R.string.LumaUpToDateTitle);
                } else {
                    title = release.title;
                }
                StringBuilder message = new StringBuilder();
                if (!release.publishedAt.isEmpty()) {
                    message.append(release.publishedAt);
                }
                String size = LumaReleaseChecker.formatSizeMb(release.apkSizeBytes);
                if (!size.isEmpty()) {
                    if (message.length() > 0) message.append(" · ");
                    message.append(size);
                }
                if (!release.notes.isEmpty()) {
                    if (message.length() > 0) message.append("\n\n");
                    message.append(release.notes);
                }
                AlertDialog.Builder builder = new AlertDialog.Builder(act, getResourceProvider())
                        .setTitle(title)
                        .setMessage(message.toString())
                        .setNegativeButton(getString(R.string.Close), null);
                if (LumaReleaseChecker.isAllowedUrl(release.downloadUrl)) {
                    builder.setPositiveButton(getString(R.string.LumaDownloadApk),
                            (d, w) -> Browser.openUrl(act, release.downloadUrl));
                    builder.setNeutralButton(getString(R.string.LumaOpenReleases),
                            (d, w) -> Browser.openUrl(act, release.htmlUrl));
                } else if (LumaReleaseChecker.isAllowedUrl(release.htmlUrl)) {
                    builder.setPositiveButton(getString(R.string.LumaOpenReleases),
                            (d, w) -> Browser.openUrl(act, release.htmlUrl));
                }
                showDialog(builder.create());
            });
        });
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
            refreshResetActions();
        }
    }

    @Override
    public void onThemeColorsChanged() {
        super.onThemeColorsChanged();
        if (fragmentView != null) refreshAppearance();
    }

    @Override
    public View createView(Context context) {
        searchResults = null;
        refreshFilteredSearch = null;
        searchSession++;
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
        resetActions.clear();
        visibility.clear();
        setHasOwnBackground(true);
        final android.widget.FrameLayout host = new android.widget.FrameLayout(context);
        settingsBackdrop = SettingsBackdrop.add(this, host, true);
        settingsCardTransparency = 0;
        LinearLayout root = new LinearLayout(context) {
            @Override
            public boolean dispatchKeyEvent(KeyEvent event) {
                if (fragmentView == host && findShortcut.handle(this, event)) return true;
                return super.dispatchKeyEvent(event);
            }
        };
        root.setOrientation(LinearLayout.VERTICAL);
        root.setLayoutDirection(LocaleController.isRTL ? View.LAYOUT_DIRECTION_RTL : View.LAYOUT_DIRECTION_LTR);
        sections = new OptionSelector(context, this::selectSection, SECTION_TITLES);
        root.addView(sections, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 12, 8, 12, 0));
        scroll = new ScrollView(context);
        scroll.setVerticalScrollBarEnabled(false);
        scroll.setOnScrollChangeListener((view, x, y, oldX, oldY) -> {
            if (fragmentView == host && settingsBackdrop != null) settingsBackdrop.onContentScroll(y - oldY);
        });
        root.addView(scroll, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, 0, 1f));
        LinearLayout content = new LinearLayout(context);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(dp(12), dp(12), dp(12), dp(24));
        scroll.addView(content, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));
        // A shared entry before the tabs' contents remains reachable even if every mod row is hidden.
        managementCard = new LinearLayout(context);
        managementCard.setOrientation(LinearLayout.VERTICAL);
        managementCard.setClipToOutline(true);
        content.addView(managementCard, LayoutHelper.createLinear(-1, -2, 0, 0, 0, 12));
        manageVisibility = row(managementCard, R.drawable.msg_settings, R.string.LumaMenuVisibility, null,
                () -> {
                    returnToVisibilityManager = !manageVisibility.isInTouchMode() && manageVisibility.hasFocus();
                    returnToVisibilityManagerA11y = AndroidUtilities.isAccessibilityScreenReaderEnabled();
                    presentFragment(new LumaVisibilitySettingsActivity(visibility.catalog()));
                });
        manageVisibility.setDetail(getString(R.string.LumaMenuVisibilityShortcut));
        for (int i = 0; i < pages.length; i++) {
            pages[i] = new LinearLayout(context);
            pages[i].setOrientation(LinearLayout.VERTICAL);
            content.addView(pages[i], LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));
        }

        LinearLayout important = section(pages[0], R.string.ModPriorityPrivacy);
        option(important, PersonalOption.CONTACT_PHONE_SHARE_UNCHECKED, R.drawable.msg_contact_add, R.string.ModContactPhoneShareUnchecked)
                .setDetail(getString(R.string.ModContactPhoneShareUncheckedInfo));
        quickControls = row(important, R.drawable.msg_secret, R.string.ControlCenterTitle, null, () -> {
            if (getParentActivity() != null) showDialog(new QuickControlCenterSheet(this));
        });
        profileGallery = row(important, R.drawable.msg_limit_accounts, R.string.AccountGalleryMenuItem, null,
                () -> presentFragment(new AccountGalleryActivity()));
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

        LinearLayout alerts = section(pages[0], R.string.Notifications);
        row(alerts, R.drawable.msg_unmute, R.string.NotificationsAndSounds, null,
                () -> presentFragment(new NotificationsSettingsActivity()));

        LinearLayout appearance = section(pages[1], R.string.CustomStudioSectionTitle);
        studio = row(appearance, R.drawable.msg_palette, R.string.CustomStudioTitle, null,
                () -> presentFragment(new CustomInterfaceStudioActivity()));
        row(appearance, R.drawable.msg_background, R.string.LumaWinterShortcut, null,
                () -> presentFragment(MainScreenStyleActivity.forWinter()))
                .setDetail(getString(R.string.LumaWinterShortcutHint));
        lumaMotion = new Switch(context);
        row(appearance, R.drawable.msg_customize, R.string.LumaMotionTitle, lumaMotion,
                () -> CustomUiConfig.setLumaMotionEnabled(!CustomUiConfig.isLumaMotionEnabled()))
                .setDetail(getString(R.string.LumaMotionHint));
        modes = new InterfaceModeSelector(context, CustomUiConfig::setInterfaceMode);
        appearance.addView(modes, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 10, 4, 10, 4));
        visibility.item(appearance, modes, R.string.CustomStudioModeRow);
        categories = new LinearLayout(context) {
            @Override
            protected void onMeasure(int widthSpec, int heightSpec) {
                // Both pairs share a breakpoint. Keep the same buttons, focus and recent-search IDs.
                boolean stack = MeasureSpec.getMode(widthSpec) != MeasureSpec.UNSPECIFIED
                        && !shortcutsFit((MeasureSpec.getSize(widthSpec) - dp(6)) / 2);
                for (int i = 0; i < getChildCount(); i++) {
                    LinearLayout line = (LinearLayout) getChildAt(i);
                    if (stack == (line.getOrientation() == VERTICAL)) continue;
                    line.setOrientation(stack ? VERTICAL : HORIZONTAL);
                    for (int j = 0; j < line.getChildCount(); j++) {
                        if (line.getChildAt(j) instanceof TextView view) sizeShortcut(view, stack);
                    }
                }
                super.onMeasure(widthSpec, heightSpec);
            }
        };
        categories.setOrientation(LinearLayout.VERTICAL);
        addShortcuts(R.string.CustomStudioCatButtons, CustomInterfaceStudioActivity.CAT_BUTTONS,
                R.string.CustomStudioCatPanels, CustomInterfaceStudioActivity.CAT_PANELS);
        addShortcuts(R.string.CustomStudioCatRows, CustomInterfaceStudioActivity.CAT_ROWS,
                R.string.CustomStudioCatChat, CustomInterfaceStudioActivity.CAT_CHAT);
        appearance.addView(categories, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 10, 0, 10, 8));
        visibility.item(appearance, shortcuts.get(0), R.string.CustomStudioCatButtons);
        visibility.item(appearance, shortcuts.get(1), R.string.CustomStudioCatPanels);
        visibility.item(appearance, shortcuts.get(2), R.string.CustomStudioCatRows);
        visibility.item(appearance, shortcuts.get(3), R.string.CustomStudioCatChat);
        basicHint = note(pages[1], R.string.CustomStudioSectionInfo);
        visibility.footnote(appearance, basicHint);

        LinearLayout main = section(pages[1], R.string.ModSectionMainScreen);
        option(main, PersonalOption.HIDE_HOME_STORIES, R.drawable.msg_views, R.string.ModHideHomeStories)
                .setDetail(getString(R.string.ModHideHomeStoriesInfo));
        option(main, PersonalOption.HIDE_HOME_COMPOSE, R.drawable.msg_edit, R.string.ModHideHomeCompose)
                .setDetail(getString(R.string.ModHideHomeComposeInfo));
        option(main, PersonalOption.TAP_ONLY_FOLDERS, R.drawable.msg_folders, R.string.ModTapOnlyFolders)
                .setDetail(getString(R.string.ModTapOnlyFoldersInfo));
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
        visibility.footnote(main, note(pages[1], R.string.ModSectionMainInfo));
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
        option(messages, PersonalOption.CONFIRM_STICKER, R.drawable.msg_sticker, R.string.ModConfirmSticker)
                .setDetail(getString(R.string.ModConfirmPanelHint));
        option(messages, PersonalOption.CONFIRM_GIF, R.drawable.msg_gif, R.string.ModConfirmGif)
                .setDetail(getString(R.string.ModConfirmPanelHint));
        option(messages, PersonalOption.AUTO_CLEAN_LINKS, R.drawable.msg_link, R.string.LumaAutoCleanLinks)
                .setDetail(getString(R.string.LumaAutoCleanLinksHint));

        LinearLayout tools = section(pages[2], R.string.ModSectionTools);
        row(tools, R.drawable.msg_info, R.string.LumaCloudAssistantTitle, null,
                () -> presentFragment(new AssistantActivity(getCurrentAccount())));
        row(tools, R.drawable.msg_filled_data_music, R.string.ModMusicTitle, null,
                () -> presentFragment(new MusicFolderActivity(currentAccount))).setDetail(getString(R.string.ModMusicLibraryHint));
        option(tools, PersonalOption.MUSIC_TITLE_SWIPE, R.drawable.msg_filled_data_music, R.string.ModMusicTitleSwipe)
                .setDetail(getString(R.string.ModMusicTitleSwipeInfo));
        sorter = row(tools, R.drawable.msg_viewchats, R.string.ChatSorterTitle, null, () -> {
            if (getParentActivity() != null) showDialog(new ChatSorterBottomSheet(this));
        });
        LinearLayout reset = section(pages[2], R.string.ModPriorityReset);
        updateRow = row(reset, R.drawable.msg_download, R.string.LumaCheckUpdates, null, this::checkForUpdates);
        updateRow.setDetail(LumaBuildInfo.RELEASE_BUILD > 0
                ? LocaleController.formatString(R.string.LumaCurrentBuild, LumaBuildInfo.RELEASE_BUILD)
                : getString(R.string.LumaCheckUpdatesHint));
        row(reset, R.drawable.msg_delete, R.string.LumaCacheAnalyzerTitle, null,
                () -> presentFragment(new LumaCacheAnalyzerActivity()))
                .setDetail(getString(R.string.LumaCacheAnalyzerHint));
        row(reset, R.drawable.msg_bot, R.string.ModReviewBots, null, () -> BotReview.show(this))
                .setDetail(getString(R.string.ModReviewBotsHint));
        row(reset, R.drawable.msg_reset, R.string.ModResetTitle, null, () -> ModResetDialog.show(this));
        visibility.footnote(reset, note(pages[2], R.string.ModResetHint));
        emptyTab = note(content, R.string.LumaMenuEmptyTab);
        emptyTab.setVisibility(View.GONE);
        emptyTab.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);

        host.addView(root, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.MATCH_PARENT));
        fragmentView = host;
        setupSearch(root, content);
        LumaVisibilityRows.observe(root, () -> {
            if (fragmentView != host) return;
            visibility.invalidateSelection();
            refreshVisibility(CustomUiConfig.isCustomMode());
            if (refreshFilteredSearch != null) refreshFilteredSearch.run();
        });
        selectSection(currentSection);
        refreshAppearance();
        settingsBackdrop.setLumaWallpaperListener(active -> {
            if (fragmentView != host) return;
            final int percent = active ? SettingsBackdrop.getCardTransparency() : 0;
            if (settingsCardTransparency != percent) {
                settingsCardTransparency = percent;
                final int surface = Theme.getColor(Theme.key_windowBackgroundWhite);
                final int primary = Theme.getColor(Theme.key_windowBackgroundWhiteBlackText);
                refreshCardSurfaces(surface, primary);
                refreshRows(ColorUtils.setAlphaComponent(accentColor(), 255), surface, primary);
            }
        });
        refreshBackground(false);
        refreshGlass();
        refreshSorter();
        if (currentSection >= 0 && currentSection < pages.length && pages[currentSection] != null) {
            final LinearLayout visiblePage = pages[currentSection];
            visiblePage.post(() -> LumaMotion.cascadeChildren(visiblePage, 6));
        }
        return host;
    }

    private void setupSearch(LinearLayout root, LinearLayout content) {
        ActionBarMenuItem search = actionBar.createMenu().addItem(MENU_SEARCH, R.drawable.outline_header_search)
                .setIsSearchField(true);
        search.setFocusable(true);
        search.setOnKeyListener(findShortcut);
        String hint = getString(R.string.ModSettingsSearch);
        search.setSearchFieldHint(LocaleController.getString(R.string.Search));
        EditText input = search.getSearchField();
        search.setContentDescription(hint);
        StudioSearchList.configureInput(input);
        SettingsSearchIndex.Recents recents = new SettingsSearchIndex.Recents(getString(R.string.ModSettingsRecent));
        search.setActionBarMenuItemSearchListener(new ActionBarMenuItem.ActionBarMenuItemSearchListener() {

            @Override
            public void onSearchExpand() {
                searchSession++;
                SettingsSearchIndex index = new SettingsSearchIndex(recents);
                indexVisibleSettings(index, content);
                searchResults = new StudioSearchList(root.getContext(), accentColor(), index, getResourceProvider());
                searchResults.bindInput(input, findShortcut);
                refreshFilteredSearch = () -> {
                    index.clearEntries();
                    indexVisibleSettings(index, content);
                    searchResults.search(input.getText());
                };
                sections.setVisibility(View.GONE);
                scroll.setVisibility(View.GONE);
                root.addView(searchResults, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, 0, 1f));
            }

            @Override
            public void onTextChanged(EditText editText) {
                if (searchResults != null) searchResults.search(editText.getText());
            }

            @Override
            public void onSearchPressed(EditText editText) {
                if (searchResults != null) searchResults.submit();
            }

            @Override
            public void onSearchCollapse() {
                refreshFilteredSearch = null;
                StudioSearchList closedResults = searchResults;
                searchResults = null;
                if (closedResults != null) {
                    int closedSession = searchSession;
                    closedResults.finishSearch(search, () -> searchSession == closedSession);
                    root.removeView(closedResults);
                }
                sections.setVisibility(View.VISIBLE);
                scroll.setVisibility(View.VISIBLE);
            }
        });
    }

    @Override
    public void onTransitionAnimationStart(boolean isOpen, boolean backward) {
        super.onTransitionAnimationStart(isOpen, backward);
        if (!isOpen && settingsBackdrop != null) settingsBackdrop.setForegroundActive(false);
    }

    @Override
    public void onTransitionAnimationEnd(boolean isOpen, boolean backward) {
        super.onTransitionAnimationEnd(isOpen, backward);
        if (isOpen && settingsBackdropVisible && !isPaused() && settingsBackdrop != null) {
            settingsBackdrop.setForegroundActive(true);
        }
    }

    @Override
    public void onBecomeFullyHidden() {
        settingsBackdropVisible = false;
        if (settingsBackdrop != null) settingsBackdrop.setForegroundActive(false);
        super.onBecomeFullyHidden();
    }

    @Override
    public void onPause() {
        if (settingsBackdrop != null) settingsBackdrop.setForegroundActive(false);
        super.onPause();
    }

    @Override public void onBecomeFullyVisible() {
        super.onBecomeFullyVisible();
        settingsBackdropVisible = true;
        if (settingsBackdrop != null) settingsBackdrop.setForegroundActive(!isPaused());
        if (!returnToVisibilityManager && !returnToVisibilityManagerA11y) return;
        boolean keyboard = returnToVisibilityManager;
        boolean assistive = returnToVisibilityManagerA11y;
        returnToVisibilityManager = returnToVisibilityManagerA11y = false;
        AppearanceRow target = manageVisibility;
        if (target == null) return;
        AndroidUtilities.doOnPreDraw(target, () -> {
            if (target != manageVisibility || !target.isShown() || isPaused() || !isLastFragment()
                    || searchResults != null) return;
            if (assistive && AndroidUtilities.isAccessibilityScreenReaderEnabled()) {
                target.performAccessibilityAction(AccessibilityNodeInfo.ACTION_ACCESSIBILITY_FOCUS, null);
            } else if (keyboard && !target.isInTouchMode()) {
                target.requestFocus();
            }
        });
    }

    private void indexVisibleSettings(SettingsSearchIndex index, LinearLayout content) {
        index.addSetting(searchKey(manageVisibility), manageVisibility.getSearchTitle(),
                getString(R.string.ModSettingsTitle), getString(R.string.LumaMenuVisibility),
                getString(R.string.LumaMenuVisibilityShortcut),
                () -> revealSetting(currentSection, content, manageVisibility));
        for (int i = 0; i < pages.length; i++) indexSection(index, i, content);
    }

    private static int searchKey(View row) {
        if (row.getId() == View.NO_ID) row.setId(View.generateViewId());
        return row.getId();
    }

    private void indexSection(SettingsSearchIndex index, int page, LinearLayout content) {
        String tab = getString(SECTION_TITLES[page]);
        for (LinearLayout card : cards) {
            if (card.getParent() != pages[page] || card.getVisibility() != View.VISIBLE) continue;
            String group = ((TextView) card.getChildAt(0)).getText().toString();
            for (int i = 1; i < card.getChildCount(); i++) {
                View item = card.getChildAt(i);
                if (item.getVisibility() != View.VISIBLE) continue;
                if (item instanceof AppearanceRow row) {
                    index.addSetting(searchKey(row), row.getSearchTitle(), tab, group,
                            SettingsSearchAliases.forTitle(row.getSearchTitleRes()),
                            () -> revealSetting(page, content, row));
                } else if (item == modes) {
                    index.addSetting(searchKey(modes), getString(R.string.CustomStudioModeRow), tab, group, "",
                            () -> revealSetting(page, content, modes.findViewWithTag(CustomUiConfig.getInterfaceMode())));
                } else if (item == categories) {
                    for (TextView shortcut : shortcuts) {
                        if (shortcut.getVisibility() != View.VISIBLE) continue;
                        index.addSetting(searchKey(shortcut), shortcut.getText().toString(), tab, group, "",
                                () -> revealSetting(page, content, shortcut));
                    }
                }
            }
        }
    }

    private static int accentColor() {
        return CustomUiConfig.getEffectiveAccent(Theme.getColor(Theme.key_featuredStickers_addButton));
    }

    // Reveal the original control. A search result must never change a setting or run an action.
    private void revealSetting(int page, LinearLayout content, View target) {
        if (searchResults == null) return;
        int session = searchSession;
        actionBar.closeSearchField();
        selectSection(page);
        AndroidUtilities.doOnPreDraw(content, () -> {
            if (session != searchSession || searchResults != null || currentSection != page
                    || target == null || !target.isShown()) return;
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
        refreshEmptyTab();
    }

    private void refreshEmptyTab() {
        if (emptyTab == null) return;
        for (LinearLayout card : cards) {
            if (card.getParent() == pages[currentSection] && card.getVisibility() == View.VISIBLE) {
                emptyTab.setVisibility(View.GONE);
                return;
            }
        }
        emptyTab.setVisibility(View.VISIBLE);
    }

    private void refreshSections() {
        int surface = Theme.getColor(Theme.key_windowBackgroundWhite);
        sections.refresh(currentSection, accentColor(), surface);
    }

    private AppearanceRow option(LinearLayout group, PersonalOption option, int icon, int label) {
        Switch toggle = new Switch(group.getContext());
        optionSwitches.put(option, toggle);
        AppearanceRow result = row(group, icon, label, toggle, () -> {
            boolean enabled = !option.enabled();
            option.setEnabled(enabled);
            if (option == PersonalOption.CHANNEL_WALLPAPER) {
                NotificationCenter.getGlobalInstance().postNotificationName(NotificationCenter.mainScreenBgChangedFork);
            }
            if (option == PersonalOption.HIDE_HOME_COMPOSE) {
                NotificationCenter.getGlobalInstance().postNotificationName(NotificationCenter.customUiStyleChangedFork);
            }
            toggle.setChecked(enabled, SharedConfig.animationsEnabled());
            resetActions.get(option).refresh();
        });
        resetActions.put(option, new LumaOptionResetAction(this, result, option));
        return result;
    }

    private void refreshResetActions() {
        for (LumaOptionResetAction reset : resetActions.values()) reset.refresh();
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
        heading.setGravity(LayoutHelper.getAbsoluteGravityStart());
        heading.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
        heading.setTypeface(AndroidUtilities.bold());
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) heading.setAccessibilityHeading(true);
        card.addView(heading, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 14, 0, 14, 4));
        content.addView(card, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, content.getChildCount() == 0 ? 0 : 14, 0, 0));
        cards.add(card);
        visibility.section(card, title);
        return card;
    }

    private TextView note(LinearLayout content, int text) {
        TextView note = new TextView(content.getContext());
        note.setText(getString(text));
        note.setGravity(LayoutHelper.getAbsoluteGravityStart());
        note.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        content.addView(note, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 10, 7, 10, 0));
        notes.add(note);
        return note;
    }

    private AppearanceRow row(LinearLayout card, int icon, int title, Switch toggle, Runnable open) {
        AppearanceRow row = new AppearanceRow(card.getContext(), icon, title, toggle, open);
        card.addView(row, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));
        rows.add(row);
        visibility.item(card, row, title);
        return row;
    }

    private void addShortcuts(int firstTitle, int firstCategory, int secondTitle, int secondCategory) {
        TextView first = shortcut(firstTitle, firstCategory);
        TextView second = shortcut(secondTitle, secondCategory);
        LinearLayout line = new LinearLayout(categories.getContext()) {
            @Override
            protected void onLayout(boolean changed, int left, int top, int right, int bottom) {
                super.onLayout(changed, left, top, right, bottom);
                // Telegram may mirror independently of Android's layout direction.
                if (getOrientation() == HORIZONTAL && LocaleController.isRTL != (getLayoutDirection() == LAYOUT_DIRECTION_RTL)) {
                    for (int i = 0; i < getChildCount(); i++) {
                        View child = getChildAt(i);
                        child.offsetLeftAndRight(getWidth() - child.getLeft() - child.getRight());
                    }
                }
            }
        };
        line.setBaselineAligned(false);
        line.addView(first, new LinearLayout.LayoutParams(0, LayoutHelper.WRAP_CONTENT, 1));
        line.addView(new View(line.getContext()), LayoutHelper.createLinear(6, 6));
        line.addView(second, new LinearLayout.LayoutParams(0, LayoutHelper.WRAP_CONTENT, 1));
        categories.addView(line, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 4, 0, 2));
    }

    private boolean shortcutsFit(int width) {
        for (TextView view : shortcuts) {
            float textWidth = view.getPaint().measureText(view.getText().toString());
            if (textWidth + view.getPaddingLeft() + view.getPaddingRight() > width) return false;
        }
        return true;
    }

    private static void sizeShortcut(TextView view, boolean stack) {
        LinearLayout.LayoutParams params = (LinearLayout.LayoutParams) view.getLayoutParams();
        params.width = stack ? LayoutHelper.MATCH_PARENT : 0;
        params.weight = stack ? 0 : 1;
    }

    private TextView shortcut(int title, int category) {
        TextView view = new TextView(categories.getContext()) {
            private final Paint ring = new Paint(Paint.ANTI_ALIAS_FLAG);

            @Override
            protected void onDraw(Canvas canvas) {
                super.onDraw(canvas);
                if (!isFocused() || isInTouchMode()) return;
                ring.setStyle(Paint.Style.STROKE);
                ring.setStrokeWidth(dp(2));
                ring.setColor(getCurrentTextColor());
                canvas.drawRoundRect(dp(3), dp(3), getWidth() - dp(3), getHeight() - dp(3),
                        dp(10), dp(10), ring);
            }

            @Override
            public CharSequence getAccessibilityClassName() {
                return Button.class.getName();
            }
        };
        view.setText(getString(title));
        view.setGravity(Gravity.CENTER);
        view.setMinHeight(dp(48));
        view.setFocusable(true);
        view.setTypeface(AndroidUtilities.bold());
        view.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        view.setPadding(dp(6), dp(6), dp(6), dp(6));
        if (!shortcuts.isEmpty()) {
            TextView previous = shortcuts.get(shortcuts.size() - 1);
            previous.setNextFocusForwardId(searchKey(view));
            view.setAccessibilityTraversalAfter(searchKey(previous));
        }
        view.setOnClickListener(v -> presentFragment(CustomInterfaceStudioActivity.forCategory(category)));
        shortcuts.add(view);
        return view;
    }

    private void refreshAppearance() {
        int base = Theme.getColor(Theme.key_windowBackgroundGray);
        int surface = Theme.getColor(Theme.key_windowBackgroundWhite);
        int primary = Theme.getColor(Theme.key_windowBackgroundWhiteBlackText);
        int gray = Theme.getColor(Theme.key_windowBackgroundWhiteGrayText);
        int accent = ColorUtils.setAlphaComponent(accentColor(), 255);
        if (settingsBackdrop != null) settingsBackdrop.invalidate();
        if (searchResults != null) searchResults.refreshColors(accent);
        refreshSections();
        refreshOptions();
        refreshCardSurfaces(surface, primary);
        for (TextView note : notes) note.setTextColor(CustomUiDrawHelper.readableText(gray, base));
        refreshRows(accent, surface, primary);
        modes.refresh(accent, base);
        boolean custom = CustomUiConfig.isCustomMode();
        refreshVisibility(custom);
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

    private void refreshRows(int accent, int surface, int primary) {
        final int gray = Theme.getColor(Theme.key_windowBackgroundWhiteGrayText);
        if (settingsCardTransparency > 0) {
            final SettingsActionInk.Section palette = SettingsActionInk.section(surface, primary, gray, accent, settingsCardTransparency);
            for (AppearanceRow row : rows) row.refresh(accent, palette.fill() | 0xff000000, palette.title(), palette.detail());
            return;
        }
        final int secondary = SettingsWallpaperStyle.readableSecondary(gray, surface, 0);
        for (AppearanceRow row : rows) row.refresh(accent, surface, primary, secondary);
    }

    private void refreshCardSurfaces(int surface, int primary) {
        final int gray = Theme.getColor(Theme.key_windowBackgroundWhiteGrayText);
        final int accent = ColorUtils.setAlphaComponent(accentColor(), 255);
        final int cardColor;
        final int headingColor;
        if (settingsCardTransparency > 0) {
            final SettingsActionInk.Section palette = SettingsActionInk.section(surface, primary, gray, accent, settingsCardTransparency);
            cardColor = palette.fill();
            headingColor = palette.title();
        } else {
            cardColor = surface;
            headingColor = primary;
        }
        final boolean dark = ColorUtils.calculateLuminance(surface | 0xff000000) <= 0.18;
        final int rimColor = ColorUtils.setAlphaComponent(dark ? Color.WHITE : Color.BLACK, dark ? 28 : 16);
        final int strokeW = Math.max(1, dp(0.6f));
        managementCard.setBackground(outlinedCard(dp(20), cardColor, strokeW, rimColor));
        for (LinearLayout card : cards) {
            card.setBackground(outlinedCard(dp(20), cardColor, strokeW, rimColor));
            ((TextView) card.getChildAt(0)).setTextColor(headingColor);
        }
    }

    private static android.graphics.drawable.GradientDrawable outlinedCard(int radius, int fill, int strokeW, int strokeColor) {
        android.graphics.drawable.GradientDrawable bg = new android.graphics.drawable.GradientDrawable();
        bg.setCornerRadius(radius);
        bg.setColor(fill);
        bg.setStroke(strokeW, strokeColor);
        return bg;
    }

    private void refreshVisibility(boolean custom) {
        visibility.apply();
        boolean anyShortcut = false;
        for (int i = 0; i < categories.getChildCount(); i++) {
            LinearLayout line = (LinearLayout) categories.getChildAt(i);
            boolean first = line.getChildAt(0).getVisibility() == View.VISIBLE;
            boolean second = line.getChildAt(2).getVisibility() == View.VISIBLE;
            line.getChildAt(1).setVisibility(first && second ? View.VISIBLE : View.GONE);
            line.setVisibility(first || second ? View.VISIBLE : View.GONE);
            anyShortcut |= first || second;
        }
        categories.setVisibility(custom && anyShortcut ? View.VISIBLE : View.GONE);
        for (TextView note : notes) if (note != emptyTab) note.setVisibility(View.VISIBLE);
        basicHint.setVisibility(!custom && modes.getVisibility() == View.VISIBLE ? View.VISIBLE : View.GONE);
        visibility.trimEmptyCards();
        refreshEmptyTab();
    }

    private void refreshBackground(boolean animated) {
        lumaMotion.setChecked(CustomUiConfig.isLumaMotionEnabled(), animated);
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
