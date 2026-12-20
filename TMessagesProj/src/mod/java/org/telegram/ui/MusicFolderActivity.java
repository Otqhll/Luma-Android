package org.telegram.ui;

import static org.telegram.messenger.AndroidUtilities.dp;
import static org.telegram.messenger.LocaleController.getString;

import android.annotation.SuppressLint;
import android.app.Activity;
import android.content.Context;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.PorterDuff;
import android.graphics.Rect;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.InsetDrawable;
import android.graphics.drawable.RippleDrawable;
import android.graphics.drawable.StateListDrawable;
import android.os.Build;
import android.text.Editable;
import android.text.InputFilter;
import android.text.InputType;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityNodeInfo;
import android.view.inputmethod.EditorInfo;
import android.widget.BaseAdapter;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.TextView;
import android.widget.Toast;

import androidx.core.graphics.ColorUtils;
import androidx.media3.common.Player;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.NotificationCenter;
import org.telegram.messenger.R;
import org.telegram.messenger.SharedConfig;
import org.telegram.messenger.browser.Browser;
import org.telegram.messenger.forkgram.MusicCatalog;
import org.telegram.messenger.forkgram.MusicCatalog.Shelf;
import org.telegram.messenger.forkgram.MusicCatalog.Sort;
import org.telegram.messenger.forkgram.MusicCatalog.Track;
import org.telegram.messenger.forkgram.MusicPlaylist;
import org.telegram.messenger.forkgram.MusicStore;
import org.telegram.messenger.forkgram.MusicTrackSelection;
import org.telegram.messenger.forkgram.PersonalOption;
import org.telegram.ui.ActionBar.ActionBar;
import org.telegram.ui.ActionBar.AlertDialog;
import org.telegram.ui.ActionBar.BaseFragment;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.ActionBar.ThemeBind;
import org.telegram.ui.Components.CustomUiDrawHelper;
import org.telegram.ui.Components.DialogCapturePolicy;
import org.telegram.ui.Components.LayoutHelper;

import java.io.File;
import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumMap;
import java.util.List;
import java.util.Locale;

/** A local virtual folder, independent of Telegram's server-side chat filters. */
public final class MusicFolderActivity extends BaseFragment implements NotificationCenter.NotificationCenterDelegate {
    private static final int PICK_AUDIO = 5732;
    private LumaScreenPalette.Bindings skin;
    private static final int MATCH = LayoutHelper.MATCH_PARENT, WRAP = LayoutHelper.WRAP_CONTENT;
    private final EnumMap<Shelf, TextView> chips = new EnumMap<>(Shelf.class);
    private final OnlineMusicSearch catalog = new OnlineMusicSearch();
    private List<Track> results = new ArrayList<>();
    private Shelf mode = Shelf.ALL;
    private boolean searching, submitted, failed;
    private ListView list;
    private String query = "";
    private record SearchView(String literal, String hint) {}
    private SearchView searchView;
    private int queryRevision;
    private int submitKey, submitDevice;
    private long submitDownTime;
    private LinearLayout local;
    private View localFilters, forward, previous;
    private final EnumMap<Shelf, TextView> sources = new EnumMap<>(Shelf.class);
    private TextView submit, soundCloudOpen;
    private MusicLinks.SoundCloud soundCloudTrack;
    private String soundCloudTitle;
    private MusicStore store;
    private MusicPlayback player;
    private MusicTitleSwipe titleGesture;
    private MusicBotImport bot;
    private MusicStore.Library library = new MusicStore.Library();
    private Shelf shelf = Shelf.ALL;
    private long playlistId;
    private int appendRequest;
    private MusicPlaylist resolvedPlaylist;
    private List<Track> playlistTracks = Collections.emptyList();
    private TextView playlists, playlistHint, clearFilter, emptyAdd;
    private ImageView playlistOptions, saveList;
    private List<Track> tracks = new ArrayList<>();
    private TrackAdapter adapter;
    private QueuePane visibleQueue;
    private EditText search;
    private TextView fromFile, fromBot, pickTracks, heading;
    private MusicTextStack.Clock time;
    private MusicTextStack now;
    private LinearLayout libraryWelcome;
    private ImageView queueShortcut;
    private View controls;
    private ImageView play, shuffle, repeat, options, sort;
    private Sort order = Sort.ORIGINAL, playlistOrder = Sort.ORIGINAL;
    private SeekBar seek;
    private final MusicSeekGesture seekGesture = new MusicSeekGesture();
    private boolean loading, destroyed, picking;

    public MusicFolderActivity(int account) {
        setCurrentAccount(account);
    }

    @Override public boolean onFragmentCreate() {
        store = new MusicStore(currentAccount);
        if (!store.active() || !super.onFragmentCreate()) return false;
        player = new MusicPlayback(store, this::refreshPlayer, () -> toast(R.string.ModMusicPlayError));
        bot = new MusicBotImport(this);
        NotificationCenter.getGlobalInstance().addObserver(this, NotificationCenter.customUiStyleChangedFork);
        return true;
    }

    @Override public View createView(Context context) {
        actionBar.setTitle(getString(R.string.ModMusicTitle));
        actionBar.setBackButtonImage(R.drawable.ic_ab_back);
        // Keep BaseFragment’s native action-bar bindings, including themed title and navigation.
        skin = new LumaScreenPalette.Bindings(LumaScreenPalette.from(getResourceProvider()));
        actionBar.setActionBarMenuOnItemClick(new ActionBar.ActionBarMenuOnItemClick() {
            @Override public void onItemClick(int id) {
                if (id == -1) finishFragment();
            }
        });

        // ListView may detach or steal focus from an editable header on every filter pass.
        list = new ListView(context) {
            @Override protected void onLayout(boolean changed, int left, int top, int right, int bottom) {
                // A resize can snap the partially visible first track to the top. Do not disturb
                // a new search, keyboard navigation or a row replaced while the view was relaid out.
                TrackRow first = changed && !hasFocus() && getChildAt(0) instanceof TrackRow row ? row : null;
                Track item = first == null ? null : first.item;
                int offset = first == null ? 0 : first.getTop();
                super.onLayout(changed, left, top, right, bottom);
                if (offset < 0 && !hasFocus() && getChildAt(0) instanceof TrackRow row && row.item == item
                        && row.getTop() != offset) scrollListBy(row.getTop() - offset);
            }
        };
        list.setItemsCanFocus(true);
        list.setDivider(null);
        list.setSelector(android.R.color.transparent);
        list.setVerticalScrollBarEnabled(false);
        LinearLayout head = header(context);
        LinearLayout filters = browse(context);
        View modes = head.getChildAt(0);
        list.addHeaderView(filters, null, false);
        list.setAdapter(adapter = new TrackAdapter());
        LinearLayout panel = playerBar(context);
        controls = panel;
        TextView clock = time;
        LinearLayout root = new LinearLayout(context) {
            @Override protected void onMeasure(int widthSpec, int heightSpec) {
                int width = MeasureSpec.getSize(widthSpec), height = MeasureSpec.getSize(heightSpec);
                // Use the actual window, including split screen, rather than the device orientation.
                int extraTextHeight = panel.getVisibility() == View.VISIBLE
                        ? Math.max(0, now.expandedHeight() - dp(48)) : 0;
                arrangeMusicRows(head, filters, modes, panel, clock, width, height, extraTextHeight);
                now.setCondensed(height < dp(186) + extraTextHeight);
                super.onMeasure(widthSpec, heightSpec);
            }
        };
        root.setOrientation(LinearLayout.VERTICAL);
        root.setLayoutDirection(LocaleController.isRTL ? View.LAYOUT_DIRECTION_RTL : View.LAYOUT_DIRECTION_LTR);
        root.setFocusableInTouchMode(true);
        // Shared settings wallpaper uses a static snapshot; transport and track backgrounds stay solid.
        FrameLayout surface = LumaSettingsSurface.wrap(this, root);
        fragmentView = surface;
        root.addView(head, LayoutHelper.createLinear(MATCH, WRAP));
        root.addView(list, LayoutHelper.createLinear(MATCH, 0, 1f));
        root.addView(panel, LayoutHelper.createLinear(MATCH, WRAP, 10, 4, 10, 10));
        refreshPlayer();
        beginCatalogChange();
        store.load(result -> update(result, false));
        return surface;
    }

    private static void arrangeMusicRows(LinearLayout head, LinearLayout filters, View modes,
                                         LinearLayout player, TextView clock, int width, int height, int extraTextHeight) {
        boolean wide = width >= dp(480);
        boolean tiny = player.getVisibility() == View.VISIBLE && height < dp(wide ? 224 : 336) + extraTextHeight;
        boolean compact = !tiny && wide && height < dp(400);
        int orientation = compact ? LinearLayout.HORIZONTAL : LinearLayout.VERTICAL;
        // Reserve the search field, two playback rows and at least one full touch target in the list.
        int gap = Math.max(0, Math.min(dp(6), (height - dp(46) - 3 * dp(48)) / 4));
        boolean scrollModes = modes.getParent() == filters;
        LinearLayout details = (LinearLayout) player.getChildAt(0);
        int seekHeight = tiny || (!compact && height >= dp(440) + extraTextHeight) ? 48 : 32;
        if (head.getOrientation() == orientation && tiny == scrollModes
                && details.getChildAt(1).getLayoutParams().height == dp(seekHeight)
                && (!tiny || head.getPaddingTop() == gap)) return;
        // Only the source shortcuts scroll with the filters. Never detach the focused search field.
        if (tiny != scrollModes) {
            View focused = modes.findFocus();
            (tiny ? head : filters).removeView(modes);
            (tiny ? filters : head).addView(modes, 0);
            if (focused != null && !head.isInTouchMode()) {
                // Reparenting clears keyboard focus. Never steal it back after the user moved on.
                View root = (View) head.getParent();
                AndroidUtilities.doOnPreDraw(root, () -> {
                    View next = root.findFocus();
                    if ((next == null || next == root) && !root.isInTouchMode() && root.hasWindowFocus()
                            && focused.isAttachedToWindow() && focused.getGlobalVisibleRect(new Rect())) {
                        focused.requestFocus();
                    }
                });
            }
        }
        head.setOrientation(orientation);
        head.setGravity(Gravity.CENTER_VERTICAL);
        head.setPadding(dp(16), tiny ? gap : dp(8), dp(16), tiny ? gap : dp(4));
        filters.setPadding(dp(16), tiny ? 0 : dp(8), dp(16), dp(4));
        LinearLayout.LayoutParams source = compact ? LayoutHelper.createLinear(0, WRAP, 1.3f)
                : LayoutHelper.createLinear(MATCH, WRAP, 0, 0, 0, 12);
        if (compact) source.setMarginEnd(dp(8));
        modes.setLayoutParams(source);
        head.getChildAt(tiny ? 0 : 1).setLayoutParams(compact
                ? LayoutHelper.createLinear(0, WRAP, 1f) : LayoutHelper.createLinear(MATCH, WRAP));
        player.setOrientation(orientation);
        player.setGravity(Gravity.CENTER_VERTICAL);
        player.setPadding(dp(tiny ? 4 : 10), tiny ? gap : dp(8), dp(tiny ? 4 : 10), tiny ? gap : dp(6));
        player.setLayoutParams(LayoutHelper.createLinear(MATCH, WRAP, 10, tiny ? 0 : 4, 10, tiny ? 0 : 10));
        details.setLayoutParams(compact
                ? LayoutHelper.createLinear(0, WRAP, 1f) : LayoutHelper.createLinear(MATCH, WRAP));
        details.setOrientation(tiny ? LinearLayout.HORIZONTAL : LinearLayout.VERTICAL);
        details.setGravity(Gravity.CENTER_VERTICAL);
        details.getChildAt(0).setLayoutParams(tiny
                ? LayoutHelper.createLinear(0, WRAP, 1f) : LayoutHelper.createLinear(MATCH, WRAP));
        details.getChildAt(1).setLayoutParams(tiny
                ? LayoutHelper.createLinear(80, 48) : LayoutHelper.createLinear(MATCH, seekHeight));
        player.getChildAt(1).setLayoutParams(LayoutHelper.createLinear(compact ? 240 : MATCH, 48));
        // A long duration at 200% font scale must not push the title or menu off screen.
        clock.setLayoutParams(LayoutHelper.createLinear(0, WRAP, tiny ? .68f : .45f,
                LocaleController.isRTL ? 4 : 0, 0, LocaleController.isRTL ? 0 : 4, 0));
    }

    static EditText searchField(Context context) {
        EditText field = new EditText(context);
        field.setFocusableInTouchMode(true);
        limitSearch(field, Shelf.ALL);
        field.setSingleLine(true);
        field.setSaveEnabled(false);
        field.setTextSize(15);
        field.setHint(getString(R.string.ModMusicSearch));
        field.setPadding(dp(14), 0, dp(14), 0);
        field.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        field.setImeOptions(searchImeOptions(EditorInfo.IME_ACTION_DONE));
        if (Build.VERSION.SDK_INT >= 26) field.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO);
        return field;
    }

    private static int searchImeOptions(int action) {
        return Build.VERSION.SDK_INT >= Build.VERSION_CODES.O
                ? action | EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING : action;
    }

    private LinearLayout header(Context context) {
        LinearLayout head = column(context);
        head.setFocusableInTouchMode(true);
        head.setPadding(dp(16), dp(8), dp(16), dp(4));
        HorizontalScrollView bar = new HorizontalScrollView(context);
        bar.setFillViewport(true);
        bar.setHorizontalScrollBarEnabled(false);
        skin.bind(bar, (v, p) -> {
            GradientDrawable tabBar = new GradientDrawable();
            tabBar.setColor(p.surface());
            tabBar.setCornerRadius(dp(16));
            boolean darkBg = ColorUtils.calculateLuminance(p.surface() | 0xff000000) <= 0.18;
            tabBar.setStroke(Math.max(1, dp(0.6f)),
                    ColorUtils.setAlphaComponent(darkBg ? Color.WHITE : Color.BLACK, darkBg ? 24 : 16));
            v.setBackground(tabBar);
        });
        LinearLayout modes = new LinearLayout(context);
        modes.setBaselineAligned(false);
        modes.setPadding(dp(2), dp(2), dp(2), dp(2));
        sources.clear();
        for (Shelf source : new Shelf[]{Shelf.ALL, Shelf.SOUNDCLOUD, Shelf.AUDIUS, Shelf.APPLE}) {
            TextView tab = mode(context, source);
            sources.put(source, tab);
            modes.addView(tab, LayoutHelper.createLinear(WRAP, 48, 1f));
        }
        bar.addView(modes);
        head.addView(bar, LayoutHelper.createLinear(MATCH, WRAP, 0, 0, 0, 12));

        LinearLayout searchBar = new LinearLayout(context);
        // Keep the search and submit touch targets level even with large or fallback fonts.
        searchBar.setBaselineAligned(false);
        search = searchField(context);
        skin.bind(search, MusicFolderActivity::styleSearch);
        limitSearch(search, mode);
        search.setText(query);
        search.addTextChangedListener(new TextWatcher() {
            @Override public void afterTextChanged(Editable s) {
                if (!query.contentEquals(s)) {
                    queryRevision++;
                    cancelSubmitInput();
                }
                query = s.toString();
                if (mode != Shelf.ALL) {
                    resetResults();
                    enableSearch();
                }
                refresh();
                list.setSelection(0);
            }
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) {}
        });
        search.setOnEditorActionListener(this::searchAction);
        search.setOnFocusChangeListener((v, focused) -> {
            if (!focused) submitKey = KeyEvent.KEYCODE_UNKNOWN;
        });
        submit = single(context, 14, Color.TRANSPARENT);
        submit.setTypeface(AndroidUtilities.bold());
        submit.setText(getString(R.string.ModMusicSubmit));
        submit.setGravity(Gravity.CENTER);
        submit.setFocusable(true);
        skin.bind(submit, (v, p) -> {
            v.setTextColor(p.onAccent());
            v.setBackground(roundedAction(13, p.accentFill(), p));
        });
        submit.setOnClickListener(v -> {
            if (v == submit && v.isEnabled() && v.isShown()) findMusic();
        });
        ModActionKeys.bind(submit);
        searchBar.addView(search, LayoutHelper.createLinear(0, 46, 1f));
        searchBar.addView(submit, LayoutHelper.createLinear(86, 46, 8, 0, 0, 0));
        head.addView(searchBar, LayoutHelper.createLinear(MATCH, WRAP));
        return head;
    }

    private LinearLayout browse(Context context) {
        LinearLayout head = column(context);
        skin.bind(head, (v, p) -> insetMusicCard(v,
                Theme.createRoundRectDrawable(dp(16), p.page()), 0));
        head.setPadding(dp(16), dp(8), dp(16), dp(4));
        local = column(context);
        head.addView(local, LayoutHelper.createLinear(MATCH, WRAP));
        TextView mixes = pageText(context, 19, true, false);
        mixes.setText(getString(R.string.ModMusicCurated));
        local.addView(mixes, LayoutHelper.createLinear(MATCH, WRAP, 0, 0, 0, 10));
        MusicMixShelf albums = new MusicMixShelf(context,
                album(context, Shelf.FOCUS, R.string.ModMusicFocus, 0xff6147bc, 0xff253858),
                album(context, Shelf.ENERGY, R.string.ModMusicEnergy, 0xffb64037, 0xff632250));
        local.addView(albums, LayoutHelper.createLinear(MATCH, WRAP));

        LinearLayout importCard = column(context);
        importCard.setPadding(dp(12), dp(12), dp(12), dp(12));
        skin.bind(importCard, (v, p) -> v.setBackground(Theme.createRoundRectDrawable(dp(18), p.surface())));
        libraryWelcome = column(context);
        TextView welcomeTitle = skin.bind(text(context, 17, Color.TRANSPARENT, true),
                (v, p) -> v.setTextColor(p.surfaceText()));
        welcomeTitle.setText(getString(R.string.ModMusicVisualEmptyTitle));
        if (Build.VERSION.SDK_INT >= 28) welcomeTitle.setAccessibilityHeading(true);
        libraryWelcome.addView(welcomeTitle, LayoutHelper.createLinear(MATCH, WRAP));
        TextView welcomeHint = skin.bind(text(context, 14, Color.TRANSPARENT, false),
                (v, p) -> v.setTextColor(p.surfaceSecondary()));
        welcomeHint.setText(getString(R.string.ModMusicVisualEmptyHint));
        libraryWelcome.addView(welcomeHint, LayoutHelper.createLinear(MATCH, WRAP, 0, 4, 0, 12));
        libraryWelcome.setVisibility(View.GONE);
        importCard.addView(libraryWelcome, LayoutHelper.createLinear(MATCH, WRAP));

        fromFile = action(context, R.string.ModMusicFromFile, R.drawable.msg_add, v -> pickAudio());
        fromBot = action(context, R.string.ModMusicFromBot, R.drawable.msg_bot, v -> bot.open());
        boolean rtl = LocaleController.isRTL;
        skin.bind(fromFile, (v, p) -> paintImportAction(v, v.isActivated(), rtl, p));
        skin.bind(fromBot, (v, p) -> paintImportAction(v, false, rtl, p));
        MusicPairLayout<TextView> actions = MusicPairLayout.actions(context, rtl, fromFile, fromBot);
        importCard.addView(actions, LayoutHelper.createLinear(MATCH, WRAP));
        TextView hint = skin.bind(text(context, 12, Color.TRANSPARENT, false),
                (v, p) -> v.setTextColor(p.surfaceSecondary()));
        hint.setText(getString(R.string.ModMusicHint));
        importCard.addView(hint, LayoutHelper.createLinear(MATCH, WRAP, 0, 8, 0, 0));
        local.addView(importCard, LayoutHelper.createLinear(MATCH, WRAP, 0, 12, 0, 10));

        pickTracks = action(context, R.string.ModMusicPickTracks, R.drawable.msg_list, v -> openTrackPicker(null));
        pickTracks.setFocusable(true);
        local.addView(pickTracks, LayoutHelper.createLinear(MATCH, WRAP, 0, 0, 0, 8));

        HorizontalScrollView scroll = new HorizontalScrollView(context);
        localFilters = scroll;
        scroll.setHorizontalScrollBarEnabled(false);
        LinearLayout tabs = new LinearLayout(context);
        chips.clear();
        for (Shelf item : new Shelf[]{Shelf.ALL, Shelf.LIKED, Shelf.FILES, Shelf.BOTS}) {
            chips.put(item, addChip(tabs, label(item), v -> select(item)));
            if (item == Shelf.ALL) {
                playlists = addChip(tabs, getString(R.string.ModMusicPlaylists), v -> choosePlaylist(Collections.emptyList()));
            }
        }
        scroll.addView(tabs);
        head.addView(scroll, LayoutHelper.createLinear(MATCH, WRAP, 0, 12, 0, 0));
        heading = pageText(context, 17, true, false);
        heading.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        heading.setEllipsize(TextUtils.TruncateAt.END);
        LinearLayout row = new LinearLayout(context);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.addView(heading, LayoutHelper.createLinear(0, WRAP, 1f));
        saveList = icon(context, R.drawable.msg_add, R.string.ModMusicPlaylistAdd, v -> saveShownTracks());
        saveList.setFocusable(true);
        row.addView(saveList, LayoutHelper.createLinear(48, 48));
        playlistOptions = icon(context, R.drawable.ic_ab_other, R.string.ModMusicPlaylists, v -> playlistMenu());
        playlistOptions.setFocusable(true);
        row.addView(playlistOptions, LayoutHelper.createLinear(48, 48));
        sort = icon(context, R.drawable.msg_list, R.string.SortBy, v -> chooseSort());
        skin.bind(sort, (v, p) -> {
            v.setColorFilter(v.isActivated() ? p.accent() : p.secondary());
            v.setBackground(Theme.createSelectorDrawable(p.selector(), Theme.RIPPLE_MASK_ALL));
        });
        sort.setFocusable(true);
        row.addView(sort, LayoutHelper.createLinear(48, 48));
        head.addView(row, LayoutHelper.createLinear(MATCH, WRAP, 0, 6, 0, 0));
        soundCloudOpen = action(context, R.string.ModSoundCloudOpen, R.drawable.msg_share, v -> {
            if (acceptsPlayerInput(v) && v.isShown() && mode == Shelf.SOUNDCLOUD && soundCloudTrack != null) {
                Browser.openUrl(getContext(), soundCloudTrack.page());
            }
        });
        soundCloudOpen.setFocusable(true);
        soundCloudOpen.setVisibility(View.GONE);
        head.addView(soundCloudOpen, LayoutHelper.createLinear(MATCH, WRAP, 0, 10, 0, 0));
        playlistHint = pageText(context, 14, false, true);
        playlistHint.setText(getString(R.string.ModMusicPlaylistEmpty));
        playlistHint.setVisibility(View.GONE);
        head.addView(playlistHint, LayoutHelper.createLinear(MATCH, WRAP, 0, 6, 0, 8));
        emptyAdd = action(context, R.string.ModMusicPlaylistAddTracks, R.drawable.msg_add, v -> {
            if (!v.isShown() || !tracks.isEmpty() || !query.trim().isEmpty()) return;
            MusicPlaylist current = MusicPlaylist.find(library.playlists, playlistId);
            if (current != null) openTrackPicker(current);
        });
        emptyAdd.setFocusable(true);
        emptyAdd.setVisibility(View.GONE);
        head.addView(emptyAdd, LayoutHelper.createLinear(MATCH, WRAP));
        clearFilter = action(context, R.string.ModMusicQueueClear, R.drawable.msg_clear_input, v -> {
            if (!canChangeLibrary() || mode != Shelf.ALL || !tracks.isEmpty() || query.trim().isEmpty()) return;
            if (v.isFocused() && !v.isInTouchMode()) search.requestFocus();
            search.setText("");
        });
        clearFilter.setFocusable(true);
        clearFilter.setVisibility(View.GONE);
        head.addView(clearFilter, LayoutHelper.createLinear(MATCH, WRAP));
        showMode();
        return head;
    }

    private TextView addChip(LinearLayout tabs, String title, View.OnClickListener onClick) {
        TextView chip = text(tabs.getContext(), 14, Color.TRANSPARENT, true);
        chip.setText(title);
        chip.setGravity(Gravity.CENTER);
        chip.setFocusable(true);
        chip.setPadding(dp(15), dp(4), dp(15), dp(4));
        chip.setMinHeight(dp(48));
        chip.setOnClickListener(onClick);
        ModActionKeys.bind(chip);
        skin.bind(chip, (v, p) -> {
            v.setTextColor(v.isSelected() ? p.onAccent() : p.surfaceText());
            v.setBackground(roundedAction(22, v.isSelected() ? p.accentFill() : p.surface(), p));
        });
        tabs.addView(chip, LayoutHelper.createLinear(WRAP, WRAP, 0, 0, 7, 0));
        return chip;
    }

    private void styleChip(TextView chip, boolean selected) {
        if (chip.isSelected() != selected) {
            chip.setSelected(selected);
            skin.update(chip);
        }
    }

    private TextView pageText(Context context, int size, boolean bold, boolean secondary) {
        return skin.bind(text(context, size, Color.TRANSPARENT, bold),
                (v, p) -> v.setTextColor(secondary ? p.secondary() : p.text()));
    }

    static void styleSearch(EditText field, LumaScreenPalette p) {
        field.setTextColor(p.surfaceText());
        field.setHintTextColor(p.surfaceSecondary());
        field.setBackground(Theme.createRoundRectDrawable(dp(13), p.surface()));
    }

    private static android.graphics.drawable.Drawable roundedAction(int radius, int fill, LumaScreenPalette p) {
        // Selected and keyboard-focused are separate states. A faint theme ripple alone can make
        // remote/keyboard focus disappear, especially on the solid now-playing card.
        int backing = fill == Color.TRANSPARENT ? p.surface() : fill;
        int edge = CustomUiDrawHelper.ensureContrast(p.surfaceAccent(), backing, 3.0);
        StateListDrawable body = new StateListDrawable();
        body.addState(new int[]{android.R.attr.state_focused}, controlShape(radius, fill, edge, 2));
        body.addState(new int[0], controlShape(radius, fill, 0, 0));
        return new RippleDrawable(ColorStateList.valueOf(p.selector()), body, controlShape(radius, Color.WHITE, 0, 0));
    }

    private static GradientDrawable controlShape(int radius, int fill, int edge, int stroke) {
        GradientDrawable result = new GradientDrawable();
        result.setColor(fill);
        result.setCornerRadius(dp(radius));
        if (stroke > 0) result.setStroke(dp(stroke), edge);
        return result;
    }

    private static void limitSearch(EditText field, Shelf source) {
        int limit = source == Shelf.SOUNDCLOUD ? MusicLinks.MAX_LINK_LENGTH : 120;
        field.setFilters(new InputFilter[]{new InputFilter.LengthFilter(limit)});
    }

    private TextView mode(Context context, Shelf target) {
        TextView button = single(context, 14, Color.TRANSPARENT);
        skin.bind(button, (v, p) -> {
            v.setTextColor(v.isSelected() ? p.onAccent() : p.surfaceSecondary());
            v.setBackground(roundedAction(13, v.isSelected() ? p.accentFill() : Color.TRANSPARENT, p));
        });
        button.setTypeface(AndroidUtilities.bold());
        button.setGravity(Gravity.CENTER);
        button.setFocusable(true);
        button.setText(target == Shelf.ALL ? getString(R.string.ModMusicLocal) : label(target));
        button.setPadding(dp(12), 0, dp(12), 0);
        button.setOnClickListener(v -> {
            if (mode == target) return;
            cancelSubmitInput();
            appendRequest++;
            if (mode == Shelf.SOUNDCLOUD) search.setText("");
            mode = target;
            limitSearch(search, mode);
            resetResults();
            if (mode == Shelf.ALL && !query.trim().isEmpty()) {
                shelf = Shelf.ALL;
                playlistId = 0;
            }
            list.setSelection(0);
            showMode();
            refresh();
        });
        ModActionKeys.bind(button);
        return button;
    }

    private void resetResults() {
        catalog.clear();
        soundCloudOpen.cancelPendingInputEvents();
        soundCloudOpen.setPressed(false);
        soundCloudTrack = null;
        soundCloudTitle = null;
        results = new ArrayList<>();
        submitted = searching = failed = false;
    }

    private void showMode() {
        boolean online = mode != Shelf.ALL;
        TextView active = sources.get(mode);
        for (TextView tab : sources.values()) {
            tab.setSelected(tab == active);
            skin.update(tab);
        }
        AndroidUtilities.doOnPreDraw(active, () -> {
            if (active.isSelected()) {
                active.requestRectangleOnScreen(new Rect(0, 0, active.getWidth(), active.getHeight()), true);
            }
        });
        heading.setMaxLines(online ? 4 : 2);
        local.setVisibility(online || !query.trim().isEmpty() ? View.GONE : View.VISIBLE);
        localFilters.setVisibility(online ? View.GONE : View.VISIBLE);
        submit.setVisibility(online ? View.VISIBLE : View.GONE);
        sort.setVisibility(online ? View.GONE : View.VISIBLE);
        enableSearch();
        search.setHint(getString(mode == Shelf.SOUNDCLOUD ? R.string.ModSoundCloudSearch : R.string.ModMusicSearch));
        search.setImeOptions(searchImeOptions(EditorInfo.IME_ACTION_SEARCH));
    }

    private void enableSearch() {
        submit.setEnabled(!searching && !query.trim().isEmpty());
        submit.setAlpha(submit.isEnabled() ? 1f : .45f);
    }

    // A queued click must not send a different query, or send it to a different source.
    private void cancelSubmitInput() {
        submitKey = KeyEvent.KEYCODE_UNKNOWN;
        if (submit != null) {
            submit.cancelPendingInputEvents();
            submit.setPressed(false);
        }
    }

    private boolean searchAction(TextView field, int action, KeyEvent event) {
        if (field != search || !field.isFocused() || !currentCatalogWindow()) return true;
        if (event != null) {
            // New Android versions can attach IME_ACTION_SEARCH to the hardware DOWN as well.
            int key = event.getKeyCode();
            if (key != KeyEvent.KEYCODE_ENTER && key != KeyEvent.KEYCODE_NUMPAD_ENTER) return false;
            boolean ready = !event.isCanceled() && event.hasNoModifiers() && (mode == Shelf.ALL || submit.isEnabled());
            if (event.getAction() == KeyEvent.ACTION_DOWN) {
                if (event.getRepeatCount() == 0) {
                    submitKey = ready ? key : KeyEvent.KEYCODE_UNKNOWN;
                    submitDevice = event.getDeviceId();
                    submitDownTime = event.getDownTime();
                }
                return true;
            }
            boolean paired = ready && event.getAction() == KeyEvent.ACTION_UP && event.getRepeatCount() == 0
                    && submitKey == key && submitDevice == event.getDeviceId() && submitDownTime == event.getDownTime();
            submitKey = KeyEvent.KEYCODE_UNKNOWN;
            if (!paired) return true;
        } else if (action != EditorInfo.IME_ACTION_SEARCH && action != EditorInfo.IME_ACTION_DONE) {
            return false;
        }
        if (mode == Shelf.ALL) AndroidUtilities.hideKeyboard(search);
        else findMusic();
        return true;
    }

    private void findMusic() {
        if (searching || !currentCatalogWindow() || mode == Shelf.ALL || query.trim().isEmpty()) return;
        cancelSubmitInput();
        resetResults();
        list.setSelection(0);
        AndroidUtilities.hideKeyboard(search);
        if (mode == Shelf.SOUNDCLOUD) {
            MusicLinks.SoundCloud link = MusicLinks.soundCloud(query);
            if (link == null) {
                toast(R.string.ModSoundCloudInvalid);
                refresh();
                return;
            }
            if (link.oEmbed() == null) {
                Browser.openUrl(getContext(), link.page());
                return;
            }
            soundCloudTrack = link;
        }
        searching = submitted = true;
        enableSearch();
        refresh();
        if (soundCloudTrack != null) {
            catalog.soundCloudTitle(soundCloudTrack, title -> {
                soundCloudTitle = title;
                finishSearch(title == null);
            });
        } else {
            catalog.search(mode, query, found -> {
                if (found != null) results = found;
                finishSearch(found == null);
            });
        }
    }

    private void finishSearch(boolean error) {
        if (!available()) return;
        searching = false;
        failed = error;
        enableSearch();
        refresh();
    }

    private String catalogHeading() {
        if (searching) return getString(R.string.Loading);
        if (!submitted) {
            return getString(switch (mode) {
                case SOUNDCLOUD -> R.string.ModSoundCloudHint;
                case AUDIUS -> R.string.ModAudiusHint;
                default -> R.string.ModMusicOnlineHint;
            });
        }
        if (mode == Shelf.SOUNDCLOUD) return failed ? getString(R.string.ModSoundCloudUnavailable) : soundCloudTitle;
        if (failed) return getString(R.string.ModMusicNetworkError);
        return tracks.isEmpty() ? getString(R.string.ModMusicNone) : label(mode) + "  ·  " + tracks.size();
    }

    private MusicMixShelf.Card album(Context context, Shelf type, int title, int start, int end) {
        String name = getString(title);
        return new MusicMixShelf.Card(context, LocaleController.isRTL, start, end,
                type == Shelf.FOCUS ? 0xffb7afff : 0xffffc582, R.drawable.ic_action_play, name,
                LocaleController.formatString(R.string.ModMusicVisualOpenMix, name),
                LocaleController.formatString(R.string.ModMusicVisualPlayMix, name), v -> select(type), v -> {
                    select(type);
                    if (!tracks.isEmpty()) player.select(tracks, 0);
                });
    }

    private void select(Shelf type) {
        select(type, 0);
    }

    private void select(Shelf type, long id) {
        if (shelf != type || playlistId != id) appendRequest++;
        shelf = type;
        if (id != playlistId) playlistOrder = Sort.ORIGINAL;
        playlistId = id;
        if (query.isEmpty()) refresh();
        else search.setText("");
        search.clearFocus();
        AndroidUtilities.hideKeyboard(search);
    }

    private String label(Shelf shelf) {
        return getString(switch (shelf) {
            case ALL -> R.string.ModMusicAll;
            case LIKED -> R.string.ModMusicLiked;
            case FILES -> R.string.ModMusicFiles;
            case BOTS -> R.string.ModMusicBots;
            case FOCUS -> R.string.ModMusicFocus;
            case ENERGY -> R.string.ModMusicEnergy;
            case AUDIUS -> R.string.ModAudius;
            case APPLE -> R.string.ModMusicOnline;
            case SOUNDCLOUD -> R.string.ModSoundCloud;
        });
    }

    private void refresh() {
        if (adapter == null || destroyed) return;
        // A posted tap must not save different results if the filter changes after ACTION_UP.
        pickTracks.cancelPendingInputEvents();
        pickTracks.setPressed(false);
        emptyAdd.cancelPendingInputEvents();
        emptyAdd.setPressed(false);
        saveList.cancelPendingInputEvents();
        saveList.setPressed(false);
        clearFilter.cancelPendingInputEvents();
        clearFilter.setPressed(false);
        if (mode != Shelf.ALL) {
            searchView = new SearchView(query, null);
            clearFilter.setVisibility(View.GONE);
            emptyAdd.setVisibility(View.GONE);
            playlistOptions.setVisibility(View.GONE);
            playlistHint.setVisibility(View.GONE);
            saveList.setVisibility(View.GONE);
            tracks = results;
            heading.setText(catalogHeading());
            soundCloudOpen.setVisibility(soundCloudTrack != null && !searching ? View.VISIBLE : View.GONE);
            adapter.notifyDataSetChanged();
            return;
        }
        soundCloudOpen.setVisibility(View.GONE);
        MusicPlaylist playlist = MusicPlaylist.find(library.playlists, playlistId);
        if (playlist == null) playlistId = 0;
        local.setVisibility(playlist == null && query.trim().isEmpty() ? View.VISIBLE : View.GONE);
        boolean emptyLibrary = !loading && playlist == null && shelf == Shelf.ALL
                && query.trim().isEmpty() && library.tracks.isEmpty();
        libraryWelcome.setVisibility(emptyLibrary ? View.VISIBLE : View.GONE);
        fromFile.setActivated(emptyLibrary);
        skin.update(fromFile);
        // Each library update supplies new immutable playlists. Resolve once, not on every keystroke.
        if (playlist != resolvedPlaylist) {
            resolvedPlaylist = playlist;
            playlistTracks = playlist == null ? Collections.emptyList() : playlist.resolve(library.tracks);
        }
        List<Track> source = playlist == null ? library.tracks : playlistTracks;
        MusicCatalog.LocalResults hits = MusicCatalog.searchLocal(source, library.likes, shelf, query);
        tracks = hits.tracks();
        String hint = switch (hits.match()) {
            case DIRECT -> null;
            case KEYBOARD -> LocaleController.formatString(R.string.ModMusicSearchLayout, hits.correctedQuery());
            case ACCENTS -> getString(R.string.ModMusicSearchAccents);
        };
        searchView = new SearchView(query, hint);
        Sort selectedOrder = playlist == null ? order : playlistOrder;
        MusicCatalog.sort(tracks, selectedOrder);
        sort.setActivated(selectedOrder != Sort.ORIGINAL);
        skin.update(sort);
        saveList.setVisibility(tracks.isEmpty() ? View.GONE : View.VISIBLE);
        if (!tracks.isEmpty()) {
            String description = LocaleController.formatString(R.string.ModMusicPlaylistSaveList, tracks.size());
            saveList.setContentDescription(hint == null ? description : description + ". " + hint);
        }
        for (Shelf key : chips.keySet()) {
            styleChip(chips.get(key), playlist == null && key == shelf);
        }
        styleChip(playlists, playlist != null);
        playlistOptions.setVisibility(playlist != null ? View.VISIBLE : View.GONE);
        boolean noMatches = !loading && tracks.isEmpty() && !query.trim().isEmpty();
        boolean emptyPlaylist = !loading && playlist != null && source.isEmpty();
        if (hint != null) {
            playlistHint.setText(hint);
        } else if (noMatches || emptyPlaylist) {
            playlistHint.setText(getString(noMatches ? R.string.ModMusicNone : R.string.ModMusicPlaylistEmpty));
        }
        playlistHint.setVisibility(hint != null || noMatches || emptyPlaylist ? View.VISIBLE : View.GONE);
        clearFilter.setVisibility(noMatches ? View.VISIBLE : View.GONE);
        emptyAdd.setVisibility(emptyPlaylist && !noMatches ? View.VISIBLE : View.GONE);
        if (playlist != null) {
            playlistOptions.setContentDescription(LocaleController.formatString(
                    R.string.ModMusicPlaylistOptions, playlist.name));
        }
        heading.setText(loading ? getString(R.string.Loading)
                : playlist != null ? playlist.name + "  ·  " + tracks.size()
                : tracks.isEmpty() && !noMatches ? getString(R.string.ModMusicEmpty)
                : label(shelf) + "  ·  " + tracks.size());
        adapter.notifyDataSetChanged();
    }

    boolean available() {
        Activity owner = getParentActivity();
        return !destroyed && !isFinished && !isFinishing() && owner != null
                && !owner.isFinishing() && !owner.isDestroyed() && store.active();
    }

    private Object catalogChange, interruptedChange;

    private void beginCatalogChange() {
        busy(true);
        catalogChange = new Object();
    }

    void busy(boolean value) {
        // A bot request also uses busy(), but is not a local catalog operation.
        catalogChange = interruptedChange = null;
        loading = value;
        fromFile.setEnabled(!value);
        fromBot.setEnabled(!value);
        pickTracks.setEnabled(!value);
        pickTracks.setAlpha(value ? .5f : 1f);
        playlists.setEnabled(!value);
        playlistOptions.setEnabled(!value);
        saveList.setEnabled(!value);
        fromFile.setAlpha(value ? .5f : 1f);
        fromBot.setAlpha(value ? .5f : 1f);
        refresh();
    }

    private void update(MusicStore.Library result, boolean imported) {
        if (!available()) return;
        if (result != null) {
            library = result;
            library.tracks.add(new Track("tram", "Morning Tram", label(Shelf.FOCUS), 77000, Shelf.FOCUS, R.raw.mod_morning_tram));
            library.tracks.add(new Track("rain", "After Rain", label(Shelf.FOCUS), 83000, Shelf.FOCUS, R.raw.mod_after_rain));
            library.tracks.add(new Track("neon", "Neon Steps", label(Shelf.ENERGY), 67000, Shelf.ENERGY, R.raw.mod_neon_steps));
            library.tracks.add(new Track("orbit", "Low Orbit", label(Shelf.ENERGY), 74000, Shelf.ENERGY, R.raw.mod_low_orbit));
            if (imported) {
                if (!result.duplicate && mode == Shelf.ALL) select(Shelf.ALL);
                toast(result.duplicate ? R.string.ModMusicDuplicate : R.string.ModMusicAdded);
            }
        } else {
            toast(R.string.ModMusicError);
        }
        busy(false);
    }

    private void pickAudio() {
        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE)
                .setType("audio/*").addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        try {
            picking = true;
            startActivityForResult(intent, PICK_AUDIO);
        } catch (RuntimeException e) {
            picking = false;
            toast(R.string.ModMusicError);
        }
    }

    @Override public void onActivityResultFragment(int code, int result, Intent intent) {
        if (code != PICK_AUDIO || !picking) return;
        picking = false;
        if (!available() || result != Activity.RESULT_OK || intent == null || intent.getData() == null) return;
        beginCatalogChange();
        store.importFile(intent.getData(), value -> update(value, true));
    }

    void importBotAudio(File file, String title) {
        store.importBotAudio(file, title, value -> update(value, true));
    }

    void toast(int id) {
        if (available()) Toast.makeText(getParentActivity(), getString(id), Toast.LENGTH_SHORT).show();
    }

    private static boolean missingFromLibrary(MusicStore.Library snapshot, String key) {
        if (snapshot == null) return false;
        for (Track item : snapshot.tracks) {
            if (key.equals(item.key)) return false;
        }
        return true;
    }

    private PendingRemoval pendingRemoval;

    private final class PendingRemoval {
        final Track track;

        PendingRemoval(Track track) {
            this.track = track;
        }

        void complete(boolean removed, MusicStore.Library result) {
            if (pendingRemoval != this || !available()) return;
            pendingRemoval = null;
            // Another window may have removed it while this confirmation was open.
            if (removed || missingFromLibrary(result, track.key)) {
                player.forget(track.key);
                if (result == null) {
                    // The file is gone even if the subsequent catalog read failed.
                    // Do not display or requeue it from this screen's old snapshot.
                    for (int i = library.tracks.size() - 1; i >= 0; i--) {
                        if (track.key.equals(library.tracks.get(i).key)) library.tracks.remove(i);
                    }
                    library.likes.remove(track.key);
                    resolvedPlaylist = null;
                }
            }
            if (result != null) {
                update(result, false);
            } else {
                busy(false);
                if (canChangeLibrary()) toast(R.string.ModMusicError);
            }
        }
    }

    private void remove(Track track) {
        if (!canChangeLibrary() || track.resource != 0 || !library.tracks.contains(track)) return;
        SearchView source = searchView;
        AlertDialog confirm = new AlertDialog.Builder(getParentActivity(), getResourceProvider())
                .setTitle(getString(R.string.ModMusicRemove))
                .setMessage(getString(R.string.ModMusicRemoveHint))
                .setNegativeButton(getString(R.string.Cancel), null)
                .setPositiveButton(getString(R.string.Delete), (dialog, which) -> {
                    if (!acceptsMusicDialog(dialog) || !canChangeLibrary() || !sameSearch(source)
                            || !library.tracks.contains(track)) return;
                    busy(true);
                    pendingRemoval = new PendingRemoval(track);
                    store.remove(track, pendingRemoval::complete);
                }).create();
        DialogCapturePolicy.inherit(confirm, getParentActivity());
        showMusicDialog(confirm);
    }

    private class TrackAdapter extends BaseAdapter {
        @Override public int getCount() { return tracks.size(); }
        @Override public Track getItem(int position) { return tracks.get(position); }
        @Override public long getItemId(int position) { return position; }

        @Override public View getView(int position, View convert, ViewGroup parent) {
            TrackRow row = convert instanceof TrackRow previous ? previous : new TrackRow(parent.getContext());
            row.bind(getItem(position));
            return row;
        }
    }

    private final class TrackRow extends MusicMetaRow {
        final TextView title, detail;
        final ImageView disc, like, more;
        Track item;
        String secondary = "";
        int playbackIcon;
        boolean liked;
        int revision;

        TrackRow(Context context) {
            super(context, LocaleController.isRTL);
            setFocusable(true);
            setGravity(Gravity.CENTER_VERTICAL);
            skin.bind(this, (v, p) -> insetMusicCard(v, roundedAction(12, p.surface(), p), 1));
            // The background's insets leave wallpaper visible without placing text over the image.
            setLogicalPadding(dp(16), dp(7), dp(8), dp(7));
            disc = new ImageView(context);
            disc.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            addPart(disc, LayoutHelper.createLinear(46, 46));
            LinearLayout labels = column(context);
            title = skin.bind(single(context, 16, Color.TRANSPARENT),
                    (v, p) -> v.setTextColor(v.isActivated() ? p.surfaceAccent() : p.surfaceText()));
            detail = skin.bind(single(context, 13, Color.TRANSPARENT), (v, p) -> v.setTextColor(p.surfaceSecondary()));
            title.setGravity(LayoutHelper.getAbsoluteGravityStart());
            detail.setGravity(LayoutHelper.getAbsoluteGravityStart());
            labels.addView(title);
            labels.addView(detail);
            addPart(labels, LayoutHelper.createLinear(0, WRAP, 1f, 12, 0, 2, 0));
            like = icon(context, R.drawable.photo_star, R.string.ModMusicLiked, v -> {
                if (!canChangeLibrary() || mode != Shelf.ALL || revision != queryRevision || !tracks.contains(item)) return;
                Track target = item;
                boolean add = !liked;
                beginCatalogChange();
                store.setLiked(target, add, result -> update(result, false));
            });
            skin.bind(like, (v, p) -> {
                v.setColorFilter(v.isActivated() ? p.surfaceAccent() : p.surfaceSecondary());
                v.setBackground(roundedAction(12, Color.TRANSPARENT, p));
            });
            like.setFocusable(true);
            like.setAccessibilityDelegate(new View.AccessibilityDelegate() {
                @Override public void onInitializeAccessibilityNodeInfo(View host, AccessibilityNodeInfo info) {
                    super.onInitializeAccessibilityNodeInfo(host, info);
                    // ListView propagates row selection to children. A favorite is independent of focus.
                    info.setClassName("android.widget.ToggleButton");
                    info.setSelected(false);
                    info.setCheckable(true);
                    info.setChecked(liked);
                }
            });
            addPart(like, LayoutHelper.createLinear(48, 48));
            more = icon(context, R.drawable.ic_ab_other, R.string.AccDescrMoreOptions, v -> {
                if (!acceptsPlayerInput(v) || revision != queryRevision || !tracks.contains(item)) return;
                if (item instanceof OnlineMusicSearch.Song song) Browser.openUrl(getContext(), song.page);
                else trackMenu(item);
            });
            skin.bind(more, (v, p) -> {
                v.setColorFilter(p.surfaceText());
                v.setBackground(roundedAction(12, Color.TRANSPARENT, p));
            });
            more.setFocusable(true);
            addPart(more, LayoutHelper.createLinear(48, 48));
            setOnLongClickListener(v -> {
                if (!acceptsPlayerInput(v) || revision != queryRevision || item.source == Shelf.APPLE || !tracks.contains(item)) return false;
                if (!player.fullTrack()) return false;
                if (item.key.equals(player.current().key)) showPlayerMenu();
                else queueActions(item);
                return true;
            });
            setOnClickListener(v -> {
                if (!acceptsPlayerInput(v) || revision != queryRevision) return;
                int index = tracks.indexOf(item);
                if (index < 0) return;
                if (item instanceof OnlineMusicSearch.Song song && song.source == Shelf.APPLE) {
                    if (song.stream == null) Browser.openUrl(getContext(), song.page);
                    else player.select(java.util.Collections.singletonList(item), 0);
                } else player.select(tracks, index);
            });
            ModActionKeys.bindLongPress(this);
        }

        @Override protected void onMeasure(int widthSpec, int heightSpec) {
            // Reserve a useful title column before spending 46dp on purely decorative art.
            int actions = (like.getVisibility() == VISIBLE ? dp(48) : 0)
                    + (more.getVisibility() == VISIBLE ? dp(48) : 0);
            int afterArt = MeasureSpec.getSize(widthSpec) - getPaddingLeft() - getPaddingRight()
                    - actions - dp(46) - dp(14);
            boolean skipArt = MeasureSpec.getMode(widthSpec) != MeasureSpec.UNSPECIFIED
                    && afterArt < Math.max(dp(108), Math.ceil(title.getTextSize() * 5));
            int showArt = skipArt ? GONE : VISIBLE;
            if (disc.getVisibility() != showArt) disc.setVisibility(showArt);
            super.onMeasure(widthSpec, heightSpec);
        }

        void updatePlayback() {
            if (item == null) return;
            boolean active = player.current() != null && player.current().key.equals(item.key);
            if (title.isActivated() != active) {
                title.setActivated(active);
                skin.update(title);
            }
            // Show the current track in words as well as color, including when artwork is hidden.
            boolean playing = active && player.playing();
            String next = active ? getString(playing ? (player.buffering() ? R.string.Loading : R.string.ModMusicVisualPlaying)
                    : R.string.ModMusicVisualInPlayer) + " · " + secondary : secondary;
            if (!TextUtils.equals(detail.getText(), next)) detail.setText(next);
            if (item.source != Shelf.APPLE) {
                int icon = playing ? R.drawable.ic_action_pause : R.drawable.ic_action_play;
                if (playbackIcon != icon) {
                    disc.setImageResource(icon);
                    playbackIcon = icon;
                }
            }
        }

        void bind(Track track) {
            boolean nextLiked = library.likes.contains(track.key);
            if (item != null && (!item.key.equals(track.key) || revision != queryRevision)) {
                // A filtered ListView can rebind after ACTION_UP, before the posted click runs.
                cancelPendingInputEvents();
                setPressed(false);
                like.setPressed(false);
                more.setPressed(false);
            } else if (item != null && liked != nextLiked) {
                // A tap on the old star must not activate its new, opposite action.
                like.cancelPendingInputEvents();
                like.setPressed(false);
            }
            item = track;
            revision = queryRevision;
            disc.setTag(track);
            liked = nextLiked;
            title.setText(item.title.isEmpty() ? getString(R.string.ModMusicTitle) : item.title);
            secondary = (item.artist.isEmpty() ? label(item.source) : item.artist) + "  ·  " + clock(item.duration);
            disc.setColorFilter(Color.WHITE);
            disc.setBackground(Theme.createRoundRectDrawable(dp(10), switch (item.source) {
                case FOCUS -> 0xff574595;
                case ENERGY -> 0xffa7374f;
                case BOTS -> 0xff2b6091;
                default -> 0xff267458;
            }));
            like.setImageResource(liked ? R.drawable.photo_star_fill : R.drawable.photo_star);
            like.setActivated(liked);
            skin.update(like);
            boolean web = item instanceof OnlineMusicSearch.Song;
            String name = web ? null : queueLabel(item);
            like.setVisibility(web ? GONE : VISIBLE);
            like.setContentDescription(web ? null : LocaleController.formatString(
                    liked ? R.string.ModMusicRemoveFavorite : R.string.ModMusicAddFavorite, name));
            more.setVisibility(item instanceof OnlineMusicSearch.Song song && song.page == null ? GONE : VISIBLE);
            more.setImageResource(web ? R.drawable.msg_share : R.drawable.ic_ab_other);
            more.setContentDescription(web ? getString(item.source == Shelf.AUDIUS
                    ? R.string.ModAudiusOpen : R.string.ModMusicOpen)
                    : LocaleController.formatString(R.string.ModMusicQueueTrackActions, name));
            disc.setScaleType(item.source == Shelf.APPLE ? ImageView.ScaleType.CENTER_CROP : ImageView.ScaleType.CENTER);
            disc.setClipToOutline(true);
            if (item instanceof OnlineMusicSearch.Song song && song.source == Shelf.APPLE) {
                secondary = (song.artist.isEmpty() ? "" : song.artist + "  ·  ") + getString(song.stream == null
                        ? R.string.ModMusicNoPreview : R.string.ModMusicPreview);
                playbackIcon = 0; // A later local row must replace the asynchronously supplied cover.
                disc.setImageResource(R.drawable.ic_action_play);
                disc.clearColorFilter();
                catalog.showCover(song, disc);
            }
            updatePlayback();
        }
    }

    private boolean acceptsPlayerInput(View control) {
        return control.isAttachedToWindow() && currentCatalogWindow()
                && control.getRootView() == fragmentView.getRootView();
    }

    private ImageView playerControl(Context context, int image, int title, Runnable command) {
        ImageView button = plainIcon(context, image, title, control -> {
            if (acceptsPlayerInput(control)) command.run();
        });
        return skin.bind(button, (v, p) -> {
            v.setColorFilter(v.isActivated() ? p.surfaceAccent() : p.surfaceSecondary());
            v.setBackground(roundedAction(12, Color.TRANSPARENT, p));
        });
    }

    private Object titleSwipeTrack(View title) {
        if (!PersonalOption.MUSIC_TITLE_SWIPE.enabled() || now != title || !acceptsPlayerInput(title)
                || SharedConfig.appLocked || SharedConfig.isWaitingForPasscodeEnter
                || !title.hasWindowFocus() || !title.isShown() || !player.canSwipeTracks()) return null;
        return player.current(); // Media item's stable tag, not a rendered or translated title.
    }

    private boolean skipSeconds(View control, int seconds) {
        if (!acceptsPlayerInput(control)) return false;
        player.skipSeconds(seconds);
        return true;
    }

    private LinearLayout playerBar(Context context) {
        LinearLayout panel = new WinterMusicPanel(context);
        LinearLayout details = column(context);
        panel.addView(details, LayoutHelper.createLinear(MATCH, WRAP));
        skin.bind(panel, (v, p) -> {
            GradientDrawable card = new GradientDrawable();
            card.setColor(p.surface());
            card.setCornerRadius(dp(18));
            boolean darkBg = ColorUtils.calculateLuminance(p.surface() | 0xff000000) <= 0.18;
            card.setStroke(Math.max(1, dp(0.65f)),
                    ColorUtils.blendARGB(ColorUtils.setAlphaComponent(darkBg ? Color.WHITE : Color.BLACK, darkBg ? 26 : 18), p.surfaceAccent(), .22f));
            v.setBackground(card);
        });
        panel.setPadding(dp(10), dp(8), dp(10), dp(6));
        MusicMetaRow info = new MusicMetaRow(context, LocaleController.isRTL) {
            @Override protected void onMeasure(int widthSpec, int heightSpec) {
                // In split-screen the player and transport can share one row. Only count the
                // space available to this title, not the width of the whole activity.
                int w = MeasureSpec.getSize(widthSpec) - getPaddingLeft() - getPaddingRight();
                int minimum = dp(114) + (int) Math.ceil(now.minimumTitleWidth() * 1.68);
                int show = queueShortcut.isEnabled() && (MeasureSpec.getMode(widthSpec) == MeasureSpec.UNSPECIFIED
                        || w >= minimum) ? VISIBLE : GONE;
                if (queueShortcut.getVisibility() != show) {
                    if (show == GONE) {
                        queueShortcut.cancelPendingInputEvents();
                        queueShortcut.setPressed(false);
                        if (!isInTouchMode() && queueShortcut.isFocused() && now.isFocusable()) now.requestFocus();
                    }
                    queueShortcut.setVisibility(show);
                }
                // Below this width even elapsed-only text would crowd out the track name.
                // Keep the full time available through the seek control's accessibility node.
                int free = w - dp(12) - (options.getVisibility() == VISIBLE ? dp(48) : 0)
                        - (show == VISIBLE ? dp(54) : 0);
                int clockVisibility = MeasureSpec.getMode(widthSpec) == MeasureSpec.UNSPECIFIED
                        || free >= now.minimumTitleWidth() + time.minimumElapsedWidth() ? VISIBLE : GONE;
                if (time.getVisibility() != clockVisibility) time.setVisibility(clockVisibility);
                super.onMeasure(widthSpec, heightSpec);
            }
        };
        info.setGravity(Gravity.CENTER_VERTICAL);
        queueShortcut = playerControl(context, R.drawable.msg_list, R.string.ModMusicVisualOpenQueue, () -> {
            if (queueShortcut.isShown() && queueShortcut.isEnabled() && player.fullTrack()) showQueue();
        });
        queueShortcut.setEnabled(false);
        queueShortcut.setFocusable(true);
        ModActionKeys.bind(queueShortcut);
        skin.bind(queueShortcut, (v, p) -> {
            int fill = softAccent(p.surface(), p.rawAccent());
            v.setColorFilter(CustomUiDrawHelper.readableText(p.surfaceAccent(), fill));
            v.setBackground(roundedAction(12, fill, p));
        });
        info.addPart(queueShortcut, LayoutHelper.createLinear(48, 48, 2, 0, 4, 0));
        now = new MusicTextStack(context, 16, 13);
        now.setPadding(dp(6), dp(2), dp(6), dp(2));
        skin.bind(now, (v, p) -> {
            v.colors(p.surfaceText(), p.surfaceSecondary());
            v.setBackground(roundedAction(10, p.surface(), p));
        });
        time = skin.bind(new MusicTextStack.Clock(context), (v, p) -> v.setTextColor(p.surfaceSecondary()));
        time.setGravity(LayoutHelper.getAbsoluteGravityEnd() | Gravity.CENTER_VERTICAL);
        info.addPart(now, LayoutHelper.createLinear(0, WRAP, 1f, 4, 0, 4, 0));
        info.addPart(time, LayoutHelper.createLinear(0, WRAP, .45f, 0, 0, 4, 0));
        options = playerControl(context, R.drawable.ic_ab_other, R.string.ModMusicPlayer, this::showPlayerMenu);
        info.addPart(options, LayoutHelper.createLinear(48, 48));
        now.setOnClickListener(v -> {
            if (acceptsPlayerInput(v)) showPlayerMenu();
        });
        now.setFocusable(true);
        // A gesture belongs to the title only: leave the seek bar, controls, and native
        // click/keyboard/accessibility menu completely independent.
        now.setOnTouchListener(titleGesture = new MusicTitleSwipe(this::titleSwipeTrack, player::skipFromTitle));
        ModActionKeys.bind(options);
        ModActionKeys.bind(now);
        details.addView(info, LayoutHelper.createLinear(MATCH, WRAP));
        seek = new SeekBar(context);
        seek.setContentDescription(getString(R.string.ModMusicVisualSeek));
        seek.setAccessibilityDelegate(new View.AccessibilityDelegate() {
            @Override public void onInitializeAccessibilityNodeInfo(View host, AccessibilityNodeInfo info) {
                super.onInitializeAccessibilityNodeInfo(host, info); // Keep the native range and scroll actions.
                if (time.getVisibility() == View.GONE && !TextUtils.isEmpty(time.getContentDescription())) {
                    info.setContentDescription(LocaleController.formatString(
                            R.string.ModMusicVisualSeekTime, time.getContentDescription()));
                }
            }
        });
        skin.bind(seek, (v, p) -> {
            ColorStateList active = ColorStateList.valueOf(p.surfaceAccent());
            v.setProgressTintList(active);
            v.setThumbTintList(active);
            v.setSecondaryProgressTintList(ColorStateList.valueOf(p.surfaceSecondary()));
            v.setProgressBackgroundTintList(ColorStateList.valueOf(
                    CustomUiDrawHelper.ensureContrast(p.surfaceSecondary(), p.surface(), 3.0)));
        });
        seek.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar bar, int value, boolean user) {
                if (!user || !acceptsPlayerInput(bar)) return;
                if (seekGesture.isDragging()) {
                    if (seekGesture.isDraggingOn(player.current())) time.bind(clock(value), clock(bar.getMax()), null);
                } else {
                    // Android only sends onStopTrackingTouch for touch; keyboard and accessibility
                    // progress changes are already explicit seeks.
                    player.seek(value);
                }
            }
            @Override public void onStartTrackingTouch(SeekBar bar) {
                seekGesture.begin(acceptsPlayerInput(bar) ? player.current() : null);
            }
            @Override public void onStopTrackingTouch(SeekBar bar) {
                if (seekGesture.end(player.current()) && acceptsPlayerInput(bar)) player.seek(bar.getProgress());
                updateProgress();
            }
        });
        details.addView(seek, LayoutHelper.createLinear(MATCH, 48));
        LinearLayout bar = new LinearLayout(context);
        bar.setGravity(Gravity.CENTER);
        shuffle = playerControl(context, R.drawable.player_new_shuffle, R.string.ShuffleList, player::toggleShuffle);
        previous = playerControl(context, R.drawable.ic_action_previous, R.string.ModMusicPrev, () -> player.skip(-1));
        play = playerControl(context, R.drawable.ic_action_play, R.string.ModMusicPlay, player::toggle);
        skin.bind(play, (v, p) -> styleRoundButton(v, p, 24));
        forward = playerControl(context, R.drawable.ic_action_next, R.string.Next, () -> player.skip(1));
        repeat = playerControl(context, R.drawable.player_new_repeatall, R.string.AccDescrRepeatOff, player::cycleRepeat);
        previous.setOnLongClickListener(v -> skipSeconds(v, -15));
        forward.setOnLongClickListener(v -> skipSeconds(v, 15));
        ModActionKeys.bind(shuffle);
        ModActionKeys.bind(play);
        ModActionKeys.bind(repeat);
        ModActionKeys.bindLongPress(previous);
        ModActionKeys.bindLongPress(forward);
        bar.addView(shuffle, LayoutHelper.createLinear(0, 48, 1f));
        bar.addView(previous, LayoutHelper.createLinear(0, 48, 1f));
        bar.addView(play, LayoutHelper.createLinear(48, 48));
        bar.addView(forward, LayoutHelper.createLinear(0, 48, 1f));
        bar.addView(repeat, LayoutHelper.createLinear(0, 48, 1f));
        panel.addView(bar, LayoutHelper.createLinear(MATCH, 48));
        return panel;
    }

    private boolean showMusicDialog(AlertDialog dialog) {
        if (showDialog(dialog) == null) return false;
        ModActionKeys.enableButtons(dialog);
        return true;
    }

    private void choose(String title, String hint, String[] choices, int[] icons, java.util.function.IntConsumer onPick) {
        choose(title, hint, choices, icons, false, onPick);
    }

    private void choose(String title, String hint, String[] choices, int[] icons, boolean playlistNames,
                        java.util.function.IntConsumer onPick) {
        if (!available() || isPaused()) return;
        AlertDialog menu = new AlertDialog.Builder(getParentActivity(), getResourceProvider())
                .setTitle(title).setMessage(hint).setItems(choices, icons, (d, index) -> {
                    if (d instanceof AlertDialog current && acceptsMusicDialog(current)) onPick.accept(index);
                }).setNegativeButton(getString(R.string.Cancel), null).create();
        DialogCapturePolicy.inherit(menu, getParentActivity());
        if (!showMusicDialog(menu) || !menu.isShowing() || menu.getWindow() == null) return;
        // Telegram tags each visible cell with its original index, skipping null choices.
        View container = menu.getWindow().getDecorView();
        for (int i = 0; i < choices.length; i++) {
            if (choices[i] == null) continue;
            if (!(container.findViewWithTag(i) instanceof AlertDialog.AlertDialogCell cell)) continue;
            ModActionKeys.bind(cell);
            for (int child = 0; child < cell.getChildCount(); child++) {
                if (!(cell.getChildAt(child) instanceof TextView text)) continue;
                if (playlistNames && i > 0) {
                    // Similar playlist names often differ only at the end.
                    text.setEllipsize(TextUtils.TruncateAt.MIDDLE);
                } else {
                    // Keep the entire command, including its scope, in the existing 48dp target.
                    if (icons != null && icons[i] != 0) {
                        cell.setPadding(dp(16), 0, dp(16), 0);
                        text.setPadding(LocaleController.isRTL ? 0 : dp(44), 0, LocaleController.isRTL ? dp(44) : 0, 0);
                    }
                    text.setSingleLine(false);
                    text.setMaxLines(2);
                    text.setIncludeFontPadding(false);
                    text.setGravity(Gravity.CENTER_VERTICAL | (LocaleController.isRTL ? Gravity.RIGHT : Gravity.LEFT));
                }
            }
        }
    }

    private boolean acceptsMusicDialog(AlertDialog dialog) {
        return available() && ModDialogChoices.acceptsClick(this,
                AndroidUtilities.findActivity(dialog.getContext()), currentAccount, dialog);
    }

    private boolean canChangeLibrary() {
        return !loading && available() && fragmentView != null && ModDialogChoices.isCurrentOwner(this,
                AndroidUtilities.findActivity(fragmentView.getContext()), currentAccount);
    }

    private void playlistUpdated(MusicStore.Library result, int message, boolean openNew) {
        if (!available()) return;
        if (result == null) {
            busy(false);
            if (!isPaused()) toast(R.string.ModMusicPlaylistError);
            return;
        }
        update(result, false);
        if (isPaused()) return;
        if (openNew && result.createdPlaylistId != 0 && mode == Shelf.ALL) {
            select(Shelf.ALL, result.createdPlaylistId);
        }
        if (result.selectionChanged) message = R.string.ModMusicSelectionChanged;
        else if (result.playlistChanged) message = R.string.ModMusicPlaylistChanged;
        else if (result.nameConflict == MusicStore.NameConflict.TAKEN) message = R.string.ModMusicPlaylistNameTaken;
        else if (result.nameConflict == MusicStore.NameConflict.LIMIT) message = R.string.ModMusicPlaylistLimit;
        toast(message);
    }

    private void trackMenu(Track track) {
        if (!canChangeLibrary() || mode != Shelf.ALL || !library.tracks.contains(track)) return;
        MusicPlaylist playlist = MusicPlaylist.find(library.playlists, playlistId);
        boolean hasQueue = player.fullTrack();
        boolean current = hasQueue && track.key.equals(player.current().key);
        if (!hasQueue && playlist == null && track.resource != 0) {
            choosePlaylist(Collections.singletonList(track));
            return;
        }
        List<Track> snapshot = tracks;
        boolean filtered = !query.trim().isEmpty() || playlistOrder != Sort.ORIGINAL;
        int position = playlist != null && !filtered && playlist.inSavedOrder(snapshot) ? snapshot.indexOf(track) : -1;
        String[] choices = {getString(R.string.ModMusicPlaylistAdd),
                playlist != null ? getString(R.string.ModMusicPlaylistRemove)
                        : track.resource == 0 ? getString(R.string.ModMusicDeleteLocal) : null,
                position > 0 ? getString(R.string.ModMusicPlaylistMoveUp) : null,
                position >= 0 && position + 1 < snapshot.size() ? getString(R.string.ModMusicPlaylistMoveDown) : null,
                hasQueue ? getString(current ? R.string.ModMusicPlayer : R.string.ModMusicQueue) : null};
        int[] icons = {R.drawable.msg_add, R.drawable.msg_clear, R.drawable.caption_arrow_up,
                R.drawable.caption_arrow_down, R.drawable.msg_list};
        String hint = playlist != null && filtered && playlistTracks.size() > 1
                ? getString(R.string.ModMusicPlaylistOrderHint) : null;
        choose(queueLabel(track), hint, choices, icons, i -> {
            if (!canChangeLibrary() || mode != Shelf.ALL || snapshot != tracks
                    || playlist != MusicPlaylist.find(library.playlists, playlistId)) return;
            if (i == 0) {
                choosePlaylist(Collections.singletonList(track));
            } else if (i == 4 && hasQueue && player.fullTrack() && current == track.key.equals(player.current().key)) {
                queueActions(track);
            } else if (i == 1 && playlist == null) {
                remove(track);
            } else if (i == 1 && playlist.contains(track)) {
                beginCatalogChange();
                store.removeFromPlaylist(playlist, track, value ->
                        playlistUpdated(value, R.string.ModMusicPlaylistRemoved, false));
            } else if (position >= 0 && (i == 2 || i == 3)) {
                movePlaylistTrack(playlist, position, position + (i == 2 ? -1 : 1));
            }
        });
    }

    private TrackRow visibleTrack(int index) {
        int child = index + list.getHeaderViewsCount() - list.getFirstVisiblePosition();
        return list.getChildAt(child) instanceof TrackRow row ? row : null;
    }

    private void movePlaylistTrack(MusicPlaylist playlist, int from, int to) {
        if (to < 0 || to >= tracks.size()) return;
        long id = playlist.id;
        Track first = tracks.get(Math.min(from, to)), second = tracks.get(Math.max(from, to));
        String key = tracks.get(from).key;
        TrackRow row = visibleTrack(from);
        boolean focused = row != null && !list.isInTouchMode() && row.more.isFocused();
        int top = row == null ? 0 : row.getTop() - list.getPaddingTop();
        int height = row == null ? 0 : row.getHeight();
        beginCatalogChange();
        store.swapPlaylistTracks(playlist, first, second, result -> {
            playlistUpdated(result, R.string.ModMusicPlaylistReordered, false);
            if (result == null || result.playlistChanged || result.selectionChanged
                    || !canChangeLibrary() || mode != Shelf.ALL || playlistId != id
                    || !query.trim().isEmpty() || playlistOrder != Sort.ORIGINAL || search.hasFocus()
                    || to >= tracks.size() || !key.equals(tracks.get(to).key)) return;
            TrackRow target = visibleTrack(to);
            if (target == null || target.getTop() < 0 || target.getBottom() > list.getHeight()) {
                // At large font sizes a row can be taller than the viewport. Keep ⋯ fully visible.
                int offset = height > list.getHeight() ? (list.getHeight() - height) / 2 : top;
                list.setSelectionFromTop(to + list.getHeaderViewsCount(), offset);
            }
            if (focused) {
                AndroidUtilities.doOnPreDraw(list, () -> {
                    if (!canChangeLibrary() || library != result || playlistId != id || search.hasFocus()
                            || list.isInTouchMode() || mode != Shelf.ALL) return;
                    TrackRow moved = visibleTrack(to);
                    if (moved != null && key.equals(moved.item.key)) moved.more.requestFocus();
                });
            }
        });
    }

    private void openTrackPicker(MusicPlaylist destination) {
        if (!canChangeLibrary() || mode != Shelf.ALL) return;
        if (destination != MusicPlaylist.find(library.playlists, playlistId)) return;
        if (destination == null && !pickTracks.isShown()) return;
        Activity owner = getParentActivity();
        MusicStore.Library snapshot = library;
        long source = playlistId;
        MusicTrackSelection draft = new MusicTrackSelection(snapshot.tracks, destination);
        if (draft.limit() == 0 || !draft.hasCandidates()) {
            toast(draft.limit() == 0 ? R.string.ModMusicPlaylistTrackLimit : R.string.ModMusicPlaylistAllPresent);
            return;
        }
        MusicTrackPicker picker = new MusicTrackPicker(owner, skin, draft,
                () -> canChangeLibrary() && mode == Shelf.ALL && owner == getParentActivity()
                        && library == snapshot && playlistId == source,
                selection -> {
                    if (destination == null) choosePlaylist(selection);
                    else addSelection(destination, selection, true);
                });
        DialogCapturePolicy.inherit(picker, owner);
        showDialog(picker);
    }

    // Do not carry a confirmation across a new result set, even if the same tracks reappear.
    private boolean sameSearch(SearchView source) {
        return source != null && source == searchView && source.literal().equals(query);
    }

    private void saveShownTracks() {
        if (!canChangeLibrary() || mode != Shelf.ALL) return;
        if (tracks.size() > MusicPlaylist.MAX_TRACKS) {
            toast(R.string.ModMusicPlaylistTrackLimit);
            return;
        }
        if (!MusicPlaylist.canSaveQueue(tracks)) return;
        List<Track> selection = new ArrayList<>(tracks);
        SearchView source = searchView;
        if (source.hint() == null) {
            choosePlaylist(selection);
            return;
        }
        AlertDialog confirm = new AlertDialog.Builder(getParentActivity(), getResourceProvider())
                .setTitle(getString(R.string.ModMusicPlaylistAdd))
                .setMessage(source.hint() + "\n"
                        + LocaleController.formatString(R.string.ModMusicPlaylistSelection, selection.size()))
                .setNegativeButton(getString(R.string.Cancel), null)
                .setPositiveButton(getString(R.string.Next), (dialog, which) -> {
                    if (acceptsMusicDialog(dialog) && sameSearch(source)) choosePlaylist(selection);
                }).create();
        DialogCapturePolicy.inherit(confirm, getParentActivity());
        showMusicDialog(confirm);
    }

    private void choosePlaylist(List<Track> selection) {
        if (!canChangeLibrary() || mode != Shelf.ALL) return;
        SearchView source = searchView;
        MusicStore.Library snapshot = library;
        boolean browse = selection.isEmpty();
        String[] choices = new String[snapshot.playlists.size() + 1];
        choices[0] = getString(R.string.ModMusicPlaylistNew);
        for (int i = 0; i < snapshot.playlists.size(); i++) {
            MusicPlaylist p = snapshot.playlists.get(i);
            boolean selected = browse ? p.id == playlistId : containsAll(p, selection);
            choices[i + 1] = (selected ? "✓  " : "") + p.name;
        }
        String hint = browse ? getString(R.string.ModMusicPlaylistHint)
                : selection.size() == 1 ? queueLabel(selection.get(0))
                : LocaleController.formatString(R.string.ModMusicPlaylistSelection, selection.size());
        choose(getString(browse ? R.string.ModMusicPlaylists : R.string.ModMusicPlaylistAdd), hint, choices, null, true, index -> {
            if (!canChangeLibrary() || library != snapshot || mode != Shelf.ALL || !sameSearch(source)) return;
            if (index == 0) {
                namePlaylist(null, selection);
                return;
            }
            MusicPlaylist p = snapshot.playlists.get(index - 1);
            if (browse) select(Shelf.ALL, p.id);
            else addSelection(p, selection, false);
        });
    }

    private static boolean containsAll(MusicPlaylist playlist, List<Track> selection) {
        for (Track track : selection) if (!playlist.contains(track)) return false;
        return true;
    }

    private void addSelection(MusicPlaylist playlist, List<Track> selection, boolean fromOpenPlaylist) {
        SearchView source = searchView;
        List<Track> missing = new ArrayList<>();
        for (Track track : selection) if (!playlist.contains(track)) missing.add(track);
        if (missing.isEmpty()) {
            toast(selection.size() == 1 ? R.string.ModMusicPlaylistDuplicate : R.string.ModMusicPlaylistAllPresent);
            return;
        }
        if (missing.size() > playlist.remainingCapacity()) {
            toast(R.string.ModMusicPlaylistTrackLimit);
            return;
        }
        Runnable add = () -> {
            if (!canChangeLibrary() || mode != Shelf.ALL || !sameSearch(source)
                    || (fromOpenPlaylist && playlistId != playlist.id)
                    || playlist != MusicPlaylist.find(library.playlists, playlist.id)) return;
            beginCatalogChange();
            store.addToPlaylist(playlist, missing, value -> playlistUpdated(value,
                    missing.size() == 1 ? R.string.ModMusicPlaylistAdded : R.string.ModMusicPlaylistAddedMany, false));
        };
        if (!fromOpenPlaylist && selection.size() == 1) {
            add.run();
            return;
        }
        AlertDialog confirm = new AlertDialog.Builder(getParentActivity(), getResourceProvider())
                .setTitle(LocaleController.formatString(R.string.ModMusicPlaylistBatchTitle, playlist.name))
                .setMessage(LocaleController.formatString(R.string.ModMusicPlaylistBatchHint, missing.size()))
                .setNegativeButton(getString(R.string.Cancel), null)
                .setPositiveButton(getString(R.string.Add), (d, which) -> {
                    if (acceptsMusicDialog(d)) add.run();
                }).create();
        DialogCapturePolicy.inherit(confirm, getParentActivity());
        showMusicDialog(confirm);
    }

    private void confirmAppend(MusicPlaylist playlist, List<Track> queue) {
        if (!player.matchesAppendableQueue(queue)) {
            toast(R.string.ModMusicQueueChanged);
            return;
        }
        int count = playlist.queueTail(queue, playlistTracks).size();
        if (count == 0 || count + queue.size() > MusicPlaylist.MAX_TRACKS) {
            toast(count == 0 ? R.string.ModMusicQueueAlreadyPresent : R.string.ModMusicQueueAppendLimit);
            return;
        }
        Activity owner = getParentActivity();
        AlertDialog confirm = new AlertDialog.Builder(owner, getResourceProvider())
                .setTitle(LocaleController.formatString(R.string.ModMusicAppendTitle, playlist.name))
                .setMessage(LocaleController.formatString(R.string.ModMusicAppendHint, count))
                .setNegativeButton(getString(R.string.Cancel), null)
                .setPositiveButton(getString(R.string.Add), (dialog, which) -> {
                    if (!acceptsMusicDialog(dialog) || !canChangeLibrary() || mode != Shelf.ALL
                            || playlist != MusicPlaylist.find(library.playlists, playlistId)) return;
                    if (!player.matchesAppendableQueue(queue)) {
                        toast(R.string.ModMusicQueueChanged);
                        return;
                    }
                    int request = ++appendRequest;
                    MusicStore.Library snapshot = library;
                    store.load(result -> {
                        if (request != appendRequest || !canChangeLibrary() || mode != Shelf.ALL
                                || getParentActivity() != owner || library != snapshot || playlistId != playlist.id) return;
                        update(result, false);
                        if (result == null) return;
                        if (!playlist.sameSnapshot(MusicPlaylist.find(result.playlists, playlist.id))
                                || !playlist.inSavedOrder(playlistTracks)) {
                            toast(R.string.ModMusicPlaylistChanged);
                        } else if (!player.matchesAppendableQueue(queue)) {
                            toast(R.string.ModMusicQueueChanged);
                        } else if (player.appendPlaylist(queue, playlist, playlistTracks)) {
                            toast(R.string.ModMusicQueued);
                        } else {
                            toast(R.string.ModMusicQueueAppendError);
                        }
                    });
                }).create();
        DialogCapturePolicy.inherit(confirm, owner);
        showMusicDialog(confirm);
    }

    private void playlistMenu() {
        MusicPlaylist p = MusicPlaylist.find(library.playlists, playlistId);
        if (!canChangeLibrary() || mode != Shelf.ALL || p == null) return;
        List<Track> queue = !playlistTracks.isEmpty() && p.inSavedOrder(playlistTracks)
                ? player.appendableQueue() : Collections.emptyList();
        String[] choices = {getString(R.string.Rename), getString(R.string.ModMusicPlaylistDelete),
                getString(R.string.ModMusicPlaylistAddTracks),
                queue.isEmpty() ? null : getString(R.string.ModMusicAppendPlaylist)};
        choose(p.name, null, choices, null, index -> {
            if (!canChangeLibrary() || p != MusicPlaylist.find(library.playlists, playlistId)) return;
            if (index == 0) {
                namePlaylist(p, Collections.emptyList());
                return;
            }
            if (index == 2) {
                openTrackPicker(p);
                return;
            }
            if (index == 3 && !queue.isEmpty()) {
                confirmAppend(p, queue);
                return;
            }
            if (index != 1) return;
            AlertDialog confirm = new AlertDialog.Builder(getParentActivity(), getResourceProvider())
                    .setTitle(LocaleController.formatString(R.string.ModMusicPlaylistDeleteTitle, p.name))
                    .setMessage(getString(R.string.ModMusicPlaylistDeleteHint))
                    .setNegativeButton(getString(R.string.Cancel), null)
                    .setPositiveButton(getString(R.string.Delete), (d, which) -> {
                        if (!acceptsMusicDialog(d) || !canChangeLibrary()
                                || p != MusicPlaylist.find(library.playlists, playlistId)) return;
                        beginCatalogChange();
                        store.deletePlaylist(p, value -> playlistUpdated(value, R.string.ModMusicPlaylistDeleted, false));
                    }).create();
            DialogCapturePolicy.inherit(confirm, getParentActivity());
            showMusicDialog(confirm);
        });
    }

    private void namePlaylist(MusicPlaylist editing, List<Track> initial) {
        if (!canChangeLibrary()) return;
        SearchView source = searchView;
        if (editing == null && library.playlists.size() >= MusicPlaylist.MAX_LISTS) {
            toast(R.string.ModMusicPlaylistLimit);
            return;
        }
        Context context = getParentActivity();
        LinearLayout form = column(context);
        form.setPadding(dp(22), 0, dp(22), dp(4));
        EditText name = searchField(context);
        name.setHint(getString(R.string.ModMusicPlaylistName));
        name.setFilters(new InputFilter[]{new InputFilter.LengthFilter(MusicPlaylist.MAX_NAME)});
        name.setImeOptions(searchImeOptions(EditorInfo.IME_ACTION_DONE) | EditorInfo.IME_FLAG_NO_EXTRACT_UI);
        bindDialogSearch(name);
        bindDialogSearchFill(name, 12);
        name.setMinHeight(dp(48));
        if (editing != null) {
            name.setText(editing.name);
            name.selectAll();
        }
        form.addView(name, LayoutHelper.createLinear(MATCH, WRAP));
        AlertDialog dialog = new AlertDialog.Builder(context, getResourceProvider())
                .setTitle(getString(editing == null ? R.string.ModMusicPlaylistNew : R.string.ModMusicPlaylistRename))
                .setView(form)
                .setNegativeButton(getString(R.string.Cancel), (d, which) -> d.cancel())
                .setPositiveButton(getString(editing == null ? R.string.Create : R.string.Save), (d, which) -> {
                    if (!acceptsMusicDialog(d) || !canChangeLibrary() || !sameSearch(source)) return;
                    if (editing != null && editing != MusicPlaylist.find(library.playlists, playlistId)) return;
                    String value = MusicPlaylist.cleanName(name.getText().toString());
                    if (value.isEmpty()) {
                        name.setError(getString(R.string.ModMusicPlaylistRequired));
                        return;
                    }
                    if (MusicPlaylist.nameInUse(library.playlists, value, editing == null ? 0 : editing.id)) {
                        name.setError(getString(R.string.ModMusicPlaylistNameTaken));
                        return;
                    }
                    AndroidUtilities.hideKeyboard(name);
                    d.dismiss();
                    beginCatalogChange();
                    if (editing == null) {
                        store.createPlaylistFromSelection(value, initial, result ->
                                playlistUpdated(result, R.string.ModMusicPlaylistCreated, initial.isEmpty()));
                    } else {
                        store.renamePlaylist(editing, value, result ->
                                playlistUpdated(result, R.string.ModMusicPlaylistRenamed, false));
                    }
                }).create();
        dialog.setDismissDialogByButtons(false);
        dialog.setFocusable(true);
        DialogCapturePolicy.inherit(dialog, getParentActivity());
        name.setOnEditorActionListener((view, action, event) -> {
            if (action != EditorInfo.IME_ACTION_DONE) return false;
            View positive = dialog.getButton(DialogInterface.BUTTON_POSITIVE);
            if (positive != null && acceptsMusicDialog(dialog)) positive.performClick();
            return true;
        });
        if (showMusicDialog(dialog) && !AndroidUtilities.isAccessibilityScreenReaderEnabled()) {
            name.requestFocus();
            name.post(() -> {
                if (acceptsMusicDialog(dialog) && name.isFocused() && canChangeLibrary()) AndroidUtilities.showKeyboard(name);
            });
        }
    }

    private void chooseSort() {
        String[] labels = {getString(R.string.ModMusicOriginal), getString(R.string.ModMusicTitleSort),
                getString(R.string.ModMusicArtistSort), getString(R.string.ModMusicLongest), getString(R.string.ModMusicShortest)};
        int selected = (playlistId == 0 ? order : playlistOrder).ordinal();
        labels[selected] = "✓  " + labels[selected];
        choose(getString(R.string.SortBy), null, labels, null, index -> {
            if (playlistId == 0) order = Sort.values()[index];
            else playlistOrder = Sort.values()[index];
            refresh();
            list.setSelection(0);
        });
    }

    private static String speedLabel(float speed) {
        return java.text.NumberFormat.getNumberInstance().format(speed) + "×";
    }

    private void showPlayerMenu() {
        if (!player.fullTrack()) return;
        int left = player.sleepRemaining();
        String timer = getString(R.string.ModMusicTimer);
        if (left != 0) timer += ": " + (left < 0 ? getString(R.string.ModMusicTrackEnd) : clock(left));
        boolean saveQueue = !loading && MusicPlaylist.canSaveQueue(player.queue());
        String[] labels = {getString(R.string.ModMusicQueue),
                getString(R.string.ModMusicSpeed) + ": " + speedLabel(player.speed()), timer,
                player.seekable() ? getString(R.string.ModMusicBack15) : null,
                player.seekable() ? getString(R.string.ModMusicForward15) : null,
                saveQueue ? getString(R.string.ModMusicPlaylistSaveQueue) : null};
        int[] icons = {R.drawable.msg_list, R.drawable.msg_speed, R.drawable.msg_recent,
                R.drawable.ic_action_previous, R.drawable.ic_action_next, R.drawable.msg_add};
        choose(getString(R.string.ModMusicPlayer), getString(R.string.ModMusicQueueHint), labels, icons, index -> {
            if (!player.fullTrack()) return;
            switch (index) {
                case 0 -> showQueue();
                case 1 -> chooseSpeed();
                case 2 -> chooseTimer();
                case 3 -> player.skipSeconds(-15);
                case 4 -> player.skipSeconds(15);
                case 5 -> {
                    if (!saveQueue || !canChangeLibrary()) return;
                    // Queue order or eligibility may have changed while the player menu was open.
                    List<Track> current = player.queue();
                    if (!MusicPlaylist.canSaveQueue(current)) return;
                    if (mode == Shelf.ALL && !library.playlists.isEmpty()) choosePlaylist(current);
                    else namePlaylist(null, current);
                }
            }
        });
    }

    private void chooseSpeed() {
        float[] speeds = {.5f, .75f, 1f, 1.25f, 1.5f, 1.75f, 2f};
        String[] labels = new String[speeds.length];
        for (int i = 0; i < speeds.length; i++) {
            labels[i] = (player.speed() == speeds[i] ? "✓  " : "") + speedLabel(speeds[i]);
        }
        choose(getString(R.string.ModMusicSpeed), null, labels, null, i -> player.setSpeed(speeds[i]));
    }

    private void chooseTimer() {
        int[] minutes = {0, -1, 15, 30, 45, 60};
        String[] labels = new String[minutes.length];
        labels[0] = getString(R.string.ModMusicTimerOff);
        labels[1] = getString(R.string.ModMusicTrackEnd);
        for (int i = 2; i < minutes.length; i++) {
            labels[i] = LocaleController.formatPluralString("Minutes", minutes[i]);
        }
        choose(getString(R.string.ModMusicTimer), null, labels, null, i -> player.setSleep(minutes[i]));
    }

    private enum QueueAction {
        NEXT(R.string.ModMusicPlayNext, R.drawable.ic_action_next),
        LAST(R.string.ModMusicPlayLast, R.drawable.msg_add),
        REMOVE(R.string.ModMusicUnqueue, R.drawable.msg_clear);

        final int label, icon;

        QueueAction(int label, int icon) {
            this.label = label;
            this.icon = icon;
        }
    }

    private boolean applyQueueAction(Track selected, QueueAction action) {
        if (!available() || isPaused() || !player.fullTrack() || selected.source == Shelf.APPLE
                || player.current().key.equals(selected.key)) return false;
        if (action == QueueAction.REMOVE) {
            if (!player.contains(selected.key)) return false;
            player.forget(selected.key);
            return true;
        }
        return player.enqueue(selected, action == QueueAction.NEXT);
    }

    private void queueActions(Track track) {
        if (!player.fullTrack() || track.source == Shelf.APPLE || !available()) return;
        if (player.current().key.equals(track.key)) {
            showPlayerMenu();
            return;
        }
        List<Track> snapshot = tracks;
        boolean queued = player.contains(track.key);
        String[] labels = {getString(R.string.ModMusicPlayNext), getString(R.string.ModMusicPlayLast),
                queued ? getString(R.string.ModMusicUnqueue) : null};
        boolean manual = player.shuffled() || player.repeatMode() == Player.REPEAT_MODE_ONE;
        choose(track.title, manual ? getString(R.string.ModMusicQueueManual) : null, labels,
                new int[]{QueueAction.NEXT.icon, QueueAction.LAST.icon, QueueAction.REMOVE.icon}, index -> {
                    if (snapshot != tracks || !tracks.contains(track)) return;
                    if (applyQueueAction(track, QueueAction.values()[index])) toast(R.string.ModMusicQueued);
                });
    }

    static String queueLabel(Track track) {
        String title = track.title.isEmpty() ? getString(R.string.ModMusicTitle) : track.title;
        return title + (track.artist.isEmpty() ? "" : " · " + track.artist);
    }

    private record QueueViewport(String key, int position, int top) {}
    private record QueueKeyboardFocus(String key, boolean options, int dialogTop) {}

    private final class QueuePane extends FrameLayout {
        private static final int ROW_HEIGHT = 64;
        private final LinearLayout listPage, actionsPage, empty, queueSearchBar;
        private final TextView emptyMessage, emptyClear, actionTitle, actionHint;
        private final int emptyMatchesHeight;
        private final ListView rows;
        private final EditText field;
        private final QueueAdapter items;
        private ImageView jump;
        private AlertDialog dialog;
        private Track editing;
        private QueueViewport viewport;
        private QueueKeyboardFocus keyboardFocus;
        private int focusEpoch;

        QueuePane(Context context, List<Track> queue) {
            super(context);
            setFocusableInTouchMode(true);
            listPage = column(context);
            actionsPage = column(context);
            rows = new ListView(context);
            rows.setDivider(null);
            rows.setNestedScrollingEnabled(true);
            rows.setItemsCanFocus(true);
            items = new QueueAdapter(queue);

            field = searchField(context);
            queueSearchBar = queue.size() > 1 ? searchBar(context) : null;
            if (queueSearchBar != null) {
                listPage.addView(queueSearchBar, LayoutHelper.createLinear(MATCH, 48, 16, 0, 16, 4));
            }
            empty = column(context);
            empty.setGravity(Gravity.CENTER);
            empty.setPadding(dp(16), dp(12), dp(16), dp(12));
            empty.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
            emptyMessage = text(context, 15, Color.TRANSPARENT, false);
            emptyMessage.setGravity(Gravity.CENTER);
            empty.addView(emptyMessage, LayoutHelper.createLinear(MATCH, WRAP));
            emptyClear = text(context, 14, Color.TRANSPARENT, true);
            emptyClear.setGravity(Gravity.CENTER);
            emptyClear.setText(getString(R.string.ModMusicQueueClear));
            bindDialogRipple(emptyClear);
            emptyClear.setFocusable(true);
            emptyClear.setMinimumHeight(dp(48));
            emptyClear.setOnClickListener(v -> clearSearch());
            ModActionKeys.bind(emptyClear);
            empty.addView(emptyClear, LayoutHelper.createLinear(MATCH, WRAP));
            int height = ROW_HEIGHT * Math.min(5, queue.size());
            emptyMatchesHeight = dp(Math.min(144, height));
            listPage.addView(empty, LayoutHelper.createLinear(MATCH, WRAP, 16, 2, 16, 6));
            listPage.addView(rows, LayoutHelper.createLinear(MATCH, height));
            rows.setEmptyView(empty);
            rows.setAdapter(items);
            updateEmpty();
            rows.setSelection(items.startPosition());

            actionTitle = dialogText(context, 16, Theme.key_dialogTextBlack, true);
            actionTitle.setMaxLines(2);
            actionTitle.setEllipsize(TextUtils.TruncateAt.END);
            actionsPage.addView(actionTitle, LayoutHelper.createLinear(MATCH, WRAP, 23, 0, 23, 6));
            actionHint = dialogText(context, 14, Theme.key_dialogTextGray, false);
            actionsPage.addView(actionHint, LayoutHelper.createLinear(MATCH, WRAP, 23, 0, 23, 6));
            for (QueueAction action : QueueAction.values()) {
                addAction(context, action.label, action.icon, v -> performAction(action));
            }
            addAction(context, R.string.ModMusicQueueBack, R.drawable.msg_arrow_back, v -> returnToQueue());
            actionsPage.setVisibility(GONE);
            applyPalette();
            addView(listPage, LayoutHelper.createFrame(MATCH, WRAP));
            addView(actionsPage, LayoutHelper.createFrame(MATCH, WRAP));
        }

        private LinearLayout searchBar(Context context) {
            LinearLayout bar = new LinearLayout(context);
            bindDialogSearchFill(bar, 13);
            field.setBackground(null);
            bindDialogSearch(field);
            field.setImeOptions(field.getImeOptions() | EditorInfo.IME_FLAG_NO_EXTRACT_UI);
            // Older TextViews don't pass the numpad Enter key to the editor action listener.
            field.setOnKeyListener((v, key, event) ->
                    key == KeyEvent.KEYCODE_NUMPAD_ENTER && handleEnter(event));
            field.setOnEditorActionListener((v, action, event) -> {
                if (event != null) return handleEnter(event);
                if (action != EditorInfo.IME_ACTION_DONE) return false;
                AndroidUtilities.hideKeyboard(field);
                return true;
            });
            ImageView clear = dialogIcon(context, R.drawable.msg_clear_input, R.string.ClearButton,
                    Theme.key_dialogSearchIcon, v -> clearSearch());
            clear.setFocusable(true);
            clear.setVisibility(GONE);
            // Separate controls share a slot; a delayed press cannot turn a jump into an edit.
            jump = dialogIcon(context, R.drawable.msg_filled_data_music, R.string.ModMusicQueueCurrent,
                    Theme.key_dialogTextBlue, v -> revealCurrent());
            bar.addView(field, LayoutHelper.createLinear(0, MATCH, 1f));
            bar.addView(clear, LayoutHelper.createLinear(48, MATCH));
            bar.addView(jump, LayoutHelper.createLinear(48, MATCH));
            field.addTextChangedListener(new TextWatcher() {
                @Override public void afterTextChanged(Editable s) {
                    cancelPress(clear);
                    cancelPress(emptyClear);
                    clear.setVisibility(s.length() == 0 ? GONE : VISIBLE);
                    String query = s.toString();
                    items.setQuery(query);
                    updateEmpty();
                    if (items.getCount() > 0) rows.setSelection(query.trim().isEmpty() ? items.startPosition() : 0);
                }
                @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
                @Override public void onTextChanged(CharSequence s, int start, int before, int count) {}
            });
            return bar;
        }

        private boolean handleEnter(KeyEvent event) {
            int key = event.getKeyCode();
            if ((key != KeyEvent.KEYCODE_ENTER && key != KeyEvent.KEYCODE_NUMPAD_ENTER)
                    || !event.hasNoModifiers()) return false;
            if (event.getAction() == KeyEvent.ACTION_UP && !event.isCanceled() && isOpen() && editing == null) {
                AndroidUtilities.hideKeyboard(field);
            }
            return true;
        }

        private void addAction(Context context, int label, int drawable, OnClickListener listener) {
            AlertDialog.AlertDialogCell button = new AlertDialog.AlertDialogCell(context, getResourceProvider());
            button.setTextAndIcon(getString(label), drawable);
            button.setContentDescription(getString(label));
            button.setFocusable(true);
            button.setOnClickListener(listener);
            ModActionKeys.bind(button);
            actionsPage.addView(button, LayoutHelper.createLinear(MATCH, 48));
        }

        private void cancelPress(View control) {
            control.cancelPendingInputEvents();
            control.setPressed(false);
        }

        private void clearSearch() {
            if (isOpen() && editing == null) field.setText("");
        }

        private void updateJump() {
            if (jump == null) return;
            cancelPress(jump);
            int position = field.length() == 0 && items.queue.size() > 5 ? items.currentIndex() : -1;
            jump.setVisibility(position < 0 ? GONE : VISIBLE);
            jump.setContentDescription(position < 0 ? null : LocaleController.formatString(
                    R.string.ModMusicQueueShowCurrent, queueLabel(items.current), position + 1));
        }

        private void revealCurrent() {
            if (!isOpen() || editing != null || !jump.isShown()
                    || field.length() != 0 || items.current == null || items.current != player.current()) return;
            int position = items.currentIndex();
            if (position < 0) return;
            int epoch = ++focusEpoch;
            Track target = items.current;
            boolean keyboard = !isInTouchMode() && jump.hasFocus();
            rows.setSelectionFromTop(position, 0);
            AndroidUtilities.doOnPreDraw(rows, () -> {
                if (epoch != focusEpoch || !isOpen() || editing != null
                        || target != player.current() || field.length() != 0) return;
                if (!(rows.getChildAt(position - rows.getFirstVisiblePosition()) instanceof QueueRow row)
                        || !row.track.key.equals(target.key)) return;
                // The dialog can clip the inner list on small screens, notably at the last track.
                row.requestRectangleOnScreen(new Rect(0, 0, row.getWidth(), row.getHeight()), true);
                if (keyboard && jump.hasFocus() && !isInTouchMode()) row.label.requestFocus();
            });
        }

        private void updateEmpty() {
            boolean noTracks = items.queue.isEmpty();
            emptyMessage.setText(getString(noTracks ? R.string.ModMusicQueueNoTracks : R.string.ModMusicQueueEmpty));
            empty.setMinimumHeight(noTracks ? dp(72) : emptyMatchesHeight);
            emptyClear.setVisibility(noTracks ? GONE : VISIBLE);
            if (queueSearchBar != null) {
                if (noTracks && field.isFocused()) {
                    AndroidUtilities.hideKeyboard(field);
                    requestFocus();
                }
                queueSearchBar.setVisibility(noTracks ? GONE : VISIBLE);
                updateJump();
            }
        }

        private void applyPalette() {
            int surface = getThemedColor(Theme.key_dialogBackground);
            int rawAccent = skin.colors().rawAccent();
            int fill = softAccent(surface, rawAccent);
            empty.setBackground(Theme.createRoundRectDrawable(dp(16), fill));
            emptyMessage.setTextColor(CustomUiDrawHelper.readableText(getThemedColor(Theme.key_dialogTextGray), fill));
            emptyClear.setTextColor(CustomUiDrawHelper.readableText(rawAccent, fill));
            for (int i = 0; i < rows.getChildCount(); i++) {
                if (rows.getChildAt(i) instanceof QueueRow row) row.paintState();
            }
        }

        private boolean isOpen() {
            return visibleQueue == this && acceptsMusicDialog(dialog);
        }

        private void play(Track track) {
            if (!isOpen() || editing != null || !player.fullTrack() || !player.contains(track.key)) return;
            dialog.dismiss();
            player.playQueued(track.key);
        }

        private boolean edit(Track track) {
            if (!isOpen() || editing != null || track.source == Shelf.APPLE || !player.fullTrack()
                    || player.current().key.equals(track.key) || !player.contains(track.key)) return false;
            View first = rows.getChildAt(0);
            viewport = new QueueViewport(first instanceof QueueRow row ? row.track.key : null,
                    rows.getFirstVisiblePosition(), first == null ? 0 : first.getTop() - rows.getPaddingTop());
            View focused = rows.findFocus();
            ScrollView scroll = dialogScrollView();
            keyboardFocus = !isInTouchMode() && focused != null
                    && focused.getParent() instanceof QueueRow row && row.track.key.equals(track.key)
                    ? new QueueKeyboardFocus(track.key, focused == row.options, scroll == null ? 0 : scroll.getScrollY()) : null;
            focusEpoch++;
            editing = track;
            actionTitle.setText(queueLabel(track));
            String hint = getString(R.string.ModMusicQueueRemoveHint);
            if (player.shuffled() || player.repeatMode() == Player.REPEAT_MODE_ONE) {
                hint += "\n" + getString(R.string.ModMusicQueueEditModes);
            }
            actionHint.setText(hint);
            AndroidUtilities.hideKeyboard(field);
            requestFocus();
            listPage.cancelPendingInputEvents();
            listPage.setVisibility(GONE);
            if (Build.VERSION.SDK_INT >= 28) {
                actionsPage.setAccessibilityPaneTitle(LocaleController.formatString(
                        R.string.ModMusicQueueTrackActions, queueLabel(track)));
            }
            actionsPage.setVisibility(VISIBLE);
            if (Build.VERSION.SDK_INT < 28) {
                actionsPage.sendAccessibilityEvent(AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED);
            }
            return true;
        }

        private void performAction(QueueAction action) {
            if (!isOpen() || editing == null) return;
            boolean changed = player.contains(editing.key) && applyQueueAction(editing, action);
            returnToQueue();
            if (changed) toast(R.string.ModMusicQueued);
        }

        private boolean returnToQueue() {
            if (editing == null) return false;
            // Do not carry queued button clicks over to the next track's action page.
            actionsPage.cancelPendingInputEvents();
            QueueViewport anchor = viewport;
            QueueKeyboardFocus focus = keyboardFocus;
            editing = null;
            viewport = null;
            keyboardFocus = null;
            if (isOpen()) {
                items.replaceQueue(player.queue());
                updateEmpty();
            }
            // A short dialog can move focus to its ScrollView, then the search field,
            // when the focused action disappears. Hold it here until the row is laid out.
            if (focus != null && isOpen() && !isInTouchMode() && actionsPage.hasFocus()) {
                requestFocus();
            }
            actionsPage.setVisibility(GONE);
            listPage.setVisibility(VISIBLE);
            int position = MusicCatalog.restoreQueuePosition(items.queue, items.positions, anchor.key(), anchor.position());
            if (position >= 0) rows.setSelectionFromTop(position, anchor.top());
            if (focus != null && isOpen()) restoreKeyboardFocus(focus);
            return true;
        }

        private ScrollView dialogScrollView() {
            for (android.view.ViewParent p = getParent(); p != null; p = p.getParent()) {
                if (p instanceof ScrollView scroll) return scroll;
            }
            return null;
        }

        private void restoreKeyboardFocus(QueueKeyboardFocus focus) {
            int epoch = focusEpoch;
            AndroidUtilities.doOnPreDraw(rows, () -> {
                if (epoch != focusEpoch || !isOpen() || editing != null || isInTouchMode() || !isFocused()) return;
                // The Back button can scroll the outer dialog independently of the queue.
                ScrollView scroll = dialogScrollView();
                if (scroll != null) scroll.scrollTo(scroll.getScrollX(), focus.dialogTop());
                for (int i = 0; i < rows.getChildCount(); i++) {
                    if (!(rows.getChildAt(i) instanceof QueueRow row) || !focus.key().equals(row.track.key)) continue;
                    View control = focus.options() && row.options.getVisibility() == VISIBLE ? row.options : row.label;
                    // Requesting focus on a clipped control could scroll the restored viewport.
                    Rect visible = new Rect();
                    if (control.getLocalVisibleRect(visible)
                            && visible.width() == control.getWidth() && visible.height() == control.getHeight()) {
                        control.requestFocus();
                    }
                    break;
                }
            });
        }

        private void onHostPaused() {
            focusEpoch++;
            cancelPendingInputEvents();
            cancelHeldKey(this);
            // An attached sheet can keep this dialog open while the fragment is paused.
            returnToQueue();
        }

        private void updateCurrent(Track track) {
            if (track == null || track.source == Shelf.APPLE) {
                if (editing != null) returnToQueue();
                if (!items.queue.isEmpty()) {
                    items.replaceQueue(java.util.Collections.emptyList());
                    updateEmpty();
                }
            } else if (items.queue.isEmpty()) {
                items.replaceQueue(player.queue());
                updateEmpty();
            } else {
                if (items.updateCurrent(track)) {
                    updateJump();
                    // A normal track transition only changes the indicator, not the row bindings.
                    for (int i = 0; i < rows.getChildCount(); i++) {
                        if (rows.getChildAt(i) instanceof QueueRow row) row.updateCurrent(track);
                    }
                }
                if (editing != null && editing.key.equals(track.key)) returnToQueue();
            }
        }

        private final class QueueAdapter extends BaseAdapter {
            private List<Track> queue;
            private List<Integer> positions;
            private String query = "";
            private Track current = player.current();

            QueueAdapter(List<Track> queue) {
                this.queue = queue;
                positions = MusicCatalog.queuePositions(queue, "");
            }

            void setQuery(String text) {
                query = text;
                positions = MusicCatalog.queuePositions(queue, query);
                notifyDataSetChanged();
            }

            void replaceQueue(List<Track> snapshot) {
                if (queue.equals(snapshot) && current == player.current()) return;
                queue = snapshot;
                current = player.current();
                setQuery(query);
            }

            boolean updateCurrent(Track track) {
                if (current == track) return false;
                current = track;
                return true;
            }

            int currentIndex() {
                if (current != null) {
                    for (int i = 0; i < queue.size(); i++) {
                        if (current.key.equals(queue.get(i).key)) return i;
                    }
                }
                return -1;
            }

            int startPosition() {
                return Math.max(0, currentIndex() - 1);
            }

            @Override public int getCount() { return positions.size(); }
            @Override public Track getItem(int i) { return queue.get(positions.get(i)); }
            @Override public long getItemId(int i) { return positions.get(i); }
            @Override public View getView(int i, View convert, ViewGroup parent) {
                QueueRow row = convert instanceof QueueRow previous ? previous : new QueueRow(parent.getContext());
                Track track = getItem(i);
                row.bind(track, positions.get(i) + 1, current != null && current.key.equals(track.key));
                return row;
            }
        }

        private final class QueueRow extends MusicMetaRow {
            private final MusicTextStack label;
            private final ImageView options;
            private Track track;
            private int number;
            private boolean current;
            private final PressGuard labelPress = new PressGuard();
            private final PressGuard optionsPress = new PressGuard();

            // Native View clicks remain available to touch, keyboard and accessibility.
            @SuppressLint("ClickableViewAccessibility")
            QueueRow(Context context) {
                super(context, LocaleController.isRTL);
                setGravity(Gravity.CENTER_VERTICAL);
                setMinimumHeight(dp(ROW_HEIGHT));
                setLogicalPadding(dp(12), dp(4), dp(8), dp(4));
                label = new MusicTextStack(context, 16, 13);
                label.setPadding(dp(LocaleController.isRTL ? 8 : 12), dp(4), dp(LocaleController.isRTL ? 12 : 8), dp(4));
                label.setFocusable(true);
                label.setOnClickListener(v -> {
                    if (labelPress.matchesTrack()) play(track);
                });
                label.setOnLongClickListener(v -> labelPress.matchesTrack() && edit(track));
                label.setOnTouchListener(labelPress);
                ModActionKeys.bindLongPress(label);
                addPart(label, LayoutHelper.createLinear(0, WRAP, 1f));
                options = dialogIcon(context, R.drawable.ic_ab_other, R.string.AccDescrMoreOptions, Theme.key_dialogIcon, v -> {
                    if (optionsPress.matchesTrack()) edit(track);
                });
                options.setOnTouchListener(optionsPress);
                options.setFocusable(true);
                addPart(options, LayoutHelper.createLinear(48, 48));
            }

            void bind(Track track, int number, boolean current) {
                if (this.track != null && !this.track.key.equals(track.key)) {
                    cancelPress(label);
                    cancelPress(options);
                }
                this.track = track;
                this.number = number;
                render(current);
            }

            void updateCurrent(Track playing) {
                boolean active = playing != null && playing.key.equals(track.key);
                if (current == active) return;
                // The current row has no actions menu. Do not drop a keyboard user into the
                // search field when playback advances to the row they were navigating.
                if (active && !isInTouchMode() && options.isFocused()) label.requestFocus();
                render(active);
            }

            private void render(boolean current) {
                this.current = current;
                String name = queueLabel(track);
                String title = track.title.isEmpty() ? getString(R.string.ModMusicTitle) : track.title;
                String source = track.artist.isEmpty() ? label(track.source) : track.artist;
                int format = current ? R.string.ModMusicVisualCurrentAt : R.string.ModMusicVisualQueueMeta;
                label.bind(title, LocaleController.formatString(format, number, source),
                        LocaleController.formatString(format, number, name));
                label.setSelected(current);
                paintState();
                options.setContentDescription(LocaleController.formatString(R.string.ModMusicQueueActionsAtPosition, name, number));
                options.setVisibility(current || track.source == Shelf.APPLE ? GONE : VISIBLE);
            }

            void paintState() {
                int surface = getThemedColor(Theme.key_dialogBackground);
                int rawAccent = skin.colors().rawAccent();
                int fill = current ? softAccent(surface, rawAccent) : surface;
                int accent = CustomUiDrawHelper.readableText(rawAccent, fill);
                label.colors(current ? accent : CustomUiDrawHelper.readableText(
                                getThemedColor(Theme.key_dialogTextBlack), fill),
                        CustomUiDrawHelper.readableText(getThemedColor(Theme.key_dialogTextGray), fill));
                StateListDrawable body = new StateListDrawable();
                body.addState(new int[]{android.R.attr.state_focused}, controlShape(12, fill, accent, 2));
                body.addState(new int[0], controlShape(12, current ? fill : Color.TRANSPARENT, accent, 0));
                label.setBackground(new RippleDrawable(
                        ColorStateList.valueOf(ColorUtils.setAlphaComponent(accent, 36)),
                        body, controlShape(12, Color.WHITE, 0, 0)));
            }

            private final class PressGuard implements OnTouchListener {
                private String pressedKey;

                boolean matchesTrack() {
                    return pressedKey == null || pressedKey.equals(track.key);
                }

                // Only consume stale gestures; the View dispatches valid clicks itself.
                @SuppressLint("ClickableViewAccessibility")
                @Override public boolean onTouch(View view, MotionEvent event) {
                    switch (event.getActionMasked()) {
                        case MotionEvent.ACTION_DOWN -> pressedKey = track.key;
                        case MotionEvent.ACTION_CANCEL -> pressedKey = null;
                        case MotionEvent.ACTION_UP -> {
                            boolean changed = !matchesTrack();
                            pressedKey = null;
                            if (changed) {
                                // A filter refresh recycled this View between DOWN and UP.
                                cancelPress(view);
                                return true;
                            }
                        }
                    }
                    return false;
                }
            }
        }
    }

    private void showQueue() {
        if (!available() || isPaused() || visibleQueue != null) return;
        List<Track> queue = player.queue();
        if (queue.isEmpty()) return;
        Context context = getParentActivity();
        QueuePane pane = new QueuePane(context, queue);
        AlertDialog dialog = new AlertDialog.Builder(context, getResourceProvider()) {
            @Override
            protected AlertDialog createAlertDialog(Context context, int style, Theme.ResourcesProvider provider) {
                return new AlertDialog(context, style, provider) {
                    @Override public void onBackPressed() {
                        if (!pane.returnToQueue()) super.onBackPressed();
                    }

                    @Override public void dismiss() {
                        if (visibleQueue == pane) visibleQueue = null;
                        pane.cancelPendingInputEvents();
                        super.dismiss();
                    }
                };
            }
        }.setTitle(getString(R.string.ModMusicQueue))
                .setView(pane)
                .setNegativeButton(getString(R.string.Close), null).create();
        pane.dialog = dialog;
        DialogCapturePolicy.inherit(dialog, context);
        if (showMusicDialog(dialog)) visibleQueue = pane;
    }

    private final Runnable tick = this::updateProgress;

    private void updateProgress() {
        AndroidUtilities.cancelRunOnUIThread(tick);
        Track current = player.current();
        if (destroyed || current == null || controls == null) return;
        int position = player.position();
        if (!seekGesture.isDraggingOn(current)) {
            seek.setProgress(position);
            seek.setSecondaryProgress(player.buffered());
            time.bind(clock(position), clock(seek.getMax()),
                    player.playing() && player.buffering() ? getString(R.string.Loading) : null);
        }
        if (!isPaused() && player.playing()) AndroidUtilities.runOnUIThread(tick, 500);
    }

    private void refreshPlayer() {
        if (controls == null || destroyed) return;
        Track track = player.current();
        seekGesture.trackChanged(track);
        if (visibleQueue != null) visibleQueue.updateCurrent(track);
        controls.setVisibility(track == null ? View.GONE : View.VISIBLE);
        if (track != null) {
            boolean preview = track.source == Shelf.APPLE;
            if (queueShortcut.isEnabled() == preview) {
                if (preview && !queueShortcut.isInTouchMode() && queueShortcut.isFocused()) play.requestFocus();
                queueShortcut.setEnabled(!preview);
                ((View) queueShortcut.getParent()).requestLayout();
            }
            options.setVisibility(preview ? View.GONE : View.VISIBLE);
            options.setActivated(player.sleepRemaining() != 0 || player.speed() != 1f);
            skin.update(options);
            now.setClickable(!preview);
            now.setFocusable(!preview);
            previous.setVisibility(preview ? View.GONE : View.VISIBLE);
            forward.setVisibility(preview ? View.GONE : View.VISIBLE);
            shuffle.setVisibility(preview ? View.GONE : View.VISIBLE);
            repeat.setVisibility(preview ? View.GONE : View.VISIBLE);
            shuffle.setSelected(player.shuffled());
            shuffle.setActivated(player.shuffled());
            skin.update(shuffle);
            int mode = player.repeatMode();
            repeat.setImageResource(mode == Player.REPEAT_MODE_ONE
                    ? R.drawable.player_new_repeatone : R.drawable.player_new_repeatall);
            repeat.setSelected(mode != Player.REPEAT_MODE_OFF);
            repeat.setActivated(repeat.isSelected());
            skin.update(repeat);
            repeat.setContentDescription(getString(mode == Player.REPEAT_MODE_ONE ? R.string.AccDescrRepeatOne
                    : mode == Player.REPEAT_MODE_ALL ? R.string.AccDescrRepeatList : R.string.AccDescrRepeatOff));
            String title = track.title.isEmpty() ? getString(R.string.ModMusicTitle) : track.title;
            String source = preview ? getString(R.string.ModMusicPreview) : label(track.source);
            String subtitle = track.artist.isEmpty() ? source
                    : preview ? source + " · " + track.artist : track.artist;
            now.bind(title, subtitle, LocaleController.formatString(R.string.ModMusicVisualNowPlaying, title, subtitle));
            play.setContentDescription(getString(player.playing() ? R.string.ModMusicPause : R.string.ModMusicPlay));
            play.setImageResource(player.playing() ? R.drawable.ic_action_pause : R.drawable.ic_action_play);
            seek.setEnabled(player.seekable());
            seek.setMax(player.duration());
        }
        updateProgress();
        // Only the playing indicator and title tint change. Leave the header and artwork alone.
        for (int i = 0; i < list.getChildCount(); i++) {
            if (list.getChildAt(i) instanceof TrackRow row) row.updatePlayback();
        }
    }

    private boolean currentCatalogWindow() {
        return available() && fragmentView != null && ModDialogChoices.isCurrentOwner(this,
                AndroidUtilities.findActivity(fragmentView.getContext()), currentAccount);
    }

    @Override public void didReceivedNotification(int id, int account, Object... args) {
        if (id == NotificationCenter.customUiStyleChangedFork) refreshSkin();
    }

    private void refreshSkin() {
        if (!destroyed && skin != null) skin.use(LumaScreenPalette.from(getResourceProvider()));
        if (!destroyed && visibleQueue != null) visibleQueue.applyPalette();
    }

    @Override public void onThemeColorsChanged() {
        super.onThemeColorsChanged();
        refreshSkin();
    }

    @Override public void onResume() {
        super.onResume();
        refreshSkin();
        if (!store.active()) finishFragment();
        else {
            // A detached screen may have missed completion. Reconcile from the serial
            // queue, never repeat a mutation. The first valid result retires this ticket.
            PendingRemoval request = pendingRemoval;
            Object interrupted = interruptedChange;
            if ((request != null || interrupted != null) && currentCatalogWindow()) {
                View window = fragmentView;
                store.load(result -> {
                    if (fragmentView != window || !currentCatalogWindow()) return;
                    if (request != null) request.complete(false, result);
                    else if (catalogChange == interrupted) update(result, false);
                });
            }
            player.reconcileExpiredSleep();
            refreshPlayer();
        }
    }

    private static void cancelHeldKey(View root) {
        // A hardware release may arrive after an immediate pause/resume round-trip.
        View held = root == null ? null : root.findFocus();
        if (held != null && held.isPressed()) {
            held.cancelLongPress();
            held.setPressed(false);
        }
    }

    @Override public void onPause() {
        interruptedChange = catalogChange;
        appendRequest++;
        cancelSubmitInput();
        if (titleGesture != null) titleGesture.interrupt();
        seekGesture.interrupt();
        // Drop posted taps even if the same screen is resumed before the callback runs.
        if (controls != null) controls.cancelPendingInputEvents();
        if (list != null) list.cancelPendingInputEvents();
        cancelHeldKey(fragmentView);
        if (getVisibleDialog() instanceof MusicTrackPicker picker) picker.dismiss();
        AndroidUtilities.cancelRunOnUIThread(tick);
        if (player != null) player.pause();
        super.onPause();
        if (visibleQueue != null) visibleQueue.onHostPaused();
    }

    @Override public void onFragmentDestroy() {
        destroyed = true;
        NotificationCenter.getGlobalInstance().removeObserver(this, NotificationCenter.customUiStyleChangedFork);
        catalogChange = interruptedChange = null;
        pendingRemoval = null;
        if (visibleQueue != null) visibleQueue.dialog.dismiss();
        catalog.close();
        AndroidUtilities.cancelRunOnUIThread(tick);
        if (bot != null) bot.close();
        if (player != null) player.close();
        super.onFragmentDestroy();
    }

    private static void insetMusicCard(View view, android.graphics.drawable.Drawable background, int verticalDp) {
        // Some Drawable implementations assign padding on setBackground; retain layout-specific insets.
        int left = view.getPaddingLeft(), top = view.getPaddingTop();
        int right = view.getPaddingRight(), bottom = view.getPaddingBottom();
        view.setBackground(new InsetDrawable(background, dp(6), dp(verticalDp), dp(6), dp(verticalDp)));
        view.setPadding(left, top, right, bottom);
    }

    private static void paintImportAction(TextView button, boolean primary, boolean rtl, LumaScreenPalette p) {
        int fill = primary ? p.accentFill() : softAccent(p.surface(), p.rawAccent());
        int text = primary ? p.onAccent() : CustomUiDrawHelper.readableText(p.surfaceText(), fill);
        int icon = primary ? p.onAccent() : CustomUiDrawHelper.ensureContrast(p.surfaceAccent(), fill, 3.0);
        button.setTextColor(text);
        android.graphics.drawable.Drawable glyph = button.getCompoundDrawables()[rtl ? 2 : 0];
        if (glyph != null) glyph.mutate().setTint(icon);
        button.setBackground(roundedAction(12, fill, p));
    }

    private static int softAccent(int background, int accent) {
        return ColorUtils.blendARGB(background, accent, .13f);
    }

    private static String clock(int ms) {
        return String.format(Locale.ROOT, "%d:%02d", ms / 60000, ms / 1000 % 60);
    }

    private static LinearLayout column(Context context) {
        LinearLayout result = new LinearLayout(context);
        result.setOrientation(LinearLayout.VERTICAL);
        result.setLayoutDirection(LocaleController.isRTL ? View.LAYOUT_DIRECTION_RTL : View.LAYOUT_DIRECTION_LTR);
        return result;
    }

    private static TextView text(Context context, int size, int color, boolean bold) {
        TextView label = new TextView(context);
        label.setTextSize(size);
        label.setTextColor(color);
        if (bold) label.setTypeface(AndroidUtilities.bold());
        return label;
    }

    static TextView single(Context context, int size, int color) {
        TextView label = text(context, size, color, size >= 15);
        label.setSingleLine();
        label.setEllipsize(TextUtils.TruncateAt.END);
        return label;
    }

    private void bindDialogSearch(EditText field) {
        ThemeBind.textColor(field, Theme.key_dialogSearchText, getResourceProvider());
        ThemeBind.hintTextColor(field, Theme.key_dialogSearchHint, getResourceProvider());
    }

    private void bindDialogSearchFill(View field, int radius) {
        int key = Theme.key_dialogSearchBackground;
        ThemeBind.fillBackground(field, Theme.createRoundRectDrawable(dp(radius), getThemedColor(key)),
                ThemeBind.of(key), getResourceProvider());
    }

    private void bindDialogRipple(View view) {
        int key = Theme.key_dialogButtonSelector;
        ThemeBind.selectorBackground(view, Theme.createSelectorDrawable(getThemedColor(key)),
                null, ThemeBind.of(key), getResourceProvider());
    }

    private TextView dialogText(Context context, int size, int key, boolean bold) {
        TextView view = text(context, size, Color.TRANSPARENT, bold);
        ThemeBind.textColor(view, key, getResourceProvider());
        return view;
    }

    private ImageView dialogIcon(Context context, int image, int description, int key, View.OnClickListener click) {
        ImageView button = plainIcon(context, image, description, click);
        ModActionKeys.bind(button);
        ThemeBind.colorFilter(button, key, getResourceProvider(), PorterDuff.Mode.SRC_IN);
        bindDialogRipple(button);
        return button;
    }

    private ImageView icon(Context context, int image, int description, View.OnClickListener click) {
        return icon(context, image, description, click, skin);
    }

    static ImageView icon(Context context, int image, int description, View.OnClickListener click,
                          LumaScreenPalette.Bindings bindings) {
        ImageView button = plainIcon(context, image, description, click);
        bindings.bind(button, (v, p) -> {
            v.setColorFilter(p.text());
            v.setBackground(Theme.createSelectorDrawable(p.selector(), Theme.RIPPLE_MASK_ALL));
        });
        ModActionKeys.bind(button);
        return button;
    }

    private static ImageView plainIcon(Context context, int image, int description, View.OnClickListener click) {
        ImageButton button = new ImageButton(context, null, 0);
        button.setPadding(0, 0, 0, 0);
        button.setImageResource(image);
        button.setScaleType(ImageView.ScaleType.CENTER);
        button.setContentDescription(getString(description));
        button.setOnClickListener(click);
        return button;
    }

    private static void styleRoundButton(ImageView button, LumaScreenPalette p, int radius) {
        button.setBackground(roundedAction(radius, p.accentFill(), p));
        button.setColorFilter(p.onAccent());
    }

    private TextView action(Context context, int title, int icon, View.OnClickListener click) {
        Button button = new Button(context, null, 0);
        button.setAllCaps(false);
        button.setTextSize(15);
        button.setTypeface(AndroidUtilities.bold());
        button.setText(getString(title));
        button.setGravity(Gravity.CENTER);
        // The application can force RTL without Android's supportsRtl flag.
        boolean rtl = LocaleController.isRTL;
        button.setCompoundDrawablesWithIntrinsicBounds(rtl ? 0 : icon, 0, rtl ? icon : 0, 0);
        button.setCompoundDrawablePadding(dp(4));
        button.setMinHeight(dp(48));
        button.setPadding(dp(10), dp(4), dp(10), dp(4));
        skin.bind(button, (v, p) -> {
            v.setTextColor(p.surfaceText());
            v.getCompoundDrawables()[rtl ? 2 : 0].mutate().setTint(p.surfaceAccent());
            v.setBackground(roundedAction(14, p.surface(), p));
        });
        button.setOnClickListener(click);
        ModActionKeys.bind(button);
        return button;
    }
}
