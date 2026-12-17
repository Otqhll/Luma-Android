package org.telegram.ui;

import static org.telegram.messenger.AndroidUtilities.dp;
import static org.telegram.messenger.LocaleController.getString;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.text.Editable;
import android.text.InputFilter;
import android.text.InputType;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;
import android.widget.BaseAdapter;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.SeekBar;
import android.widget.TextView;
import android.widget.Toast;

import androidx.media3.common.Player;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.R;
import org.telegram.messenger.browser.Browser;
import org.telegram.messenger.forkgram.MusicCatalog;
import org.telegram.messenger.forkgram.MusicCatalog.Shelf;
import org.telegram.messenger.forkgram.MusicCatalog.Sort;
import org.telegram.messenger.forkgram.MusicCatalog.Track;
import org.telegram.messenger.forkgram.MusicStore;
import org.telegram.ui.ActionBar.ActionBar;
import org.telegram.ui.ActionBar.AlertDialog;
import org.telegram.ui.ActionBar.BaseFragment;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Components.DialogCapturePolicy;
import org.telegram.ui.Components.LayoutHelper;

import java.io.File;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Locale;

/** A local virtual folder, independent of Telegram's server-side chat filters. */
public final class MusicFolderActivity extends BaseFragment {
    private static final int PICK_AUDIO = 5732;
    private static final int BG = 0xff101412, PANEL = 0xff212824, INK = 0xffbdc8c2, GREEN = 0xff63ed9b;
    private static final int MATCH = LayoutHelper.MATCH_PARENT, WRAP = LayoutHelper.WRAP_CONTENT;
    private final EnumMap<Shelf, TextView> chips = new EnumMap<>(Shelf.class);
    private final OnlineMusicSearch catalog = new OnlineMusicSearch();
    private List<Track> results = new ArrayList<>();
    private Shelf mode = Shelf.ALL;
    private boolean searching, submitted, failed;
    private ListView list;
    private String query = "";
    private LinearLayout local;
    private View localFilters, forward, previous;
    private TextView myMusic, audius, apple, submit, networkHint;
    private MusicStore store;
    private MusicPlayback player;
    private MusicBotImport bot;
    private MusicStore.Library library = new MusicStore.Library();
    private Shelf shelf = Shelf.ALL;
    private List<Track> tracks = new ArrayList<>();
    private TrackAdapter adapter;
    private QueueAdapter visibleQueue;
    private EditText search;
    private TextView fromFile, fromBot, heading, now, time;
    private View controls;
    private ImageView play, shuffle, repeat, options, sort;
    private Sort order = Sort.ORIGINAL;
    private SeekBar seek;
    private boolean seeking, loading, destroyed, picking;

    public MusicFolderActivity(int account) {
        setCurrentAccount(account);
    }

    @Override public boolean onFragmentCreate() {
        store = new MusicStore(currentAccount);
        if (!store.active() || !super.onFragmentCreate()) return false;
        player = new MusicPlayback(store, this::refreshPlayer, () -> toast(R.string.ModMusicPlayError));
        bot = new MusicBotImport(this);
        return true;
    }

    @Override public View createView(Context context) {
        actionBar.setTitle(getString(R.string.ModMusicTitle));
        actionBar.setBackButtonImage(R.drawable.ic_ab_back);
        actionBar.setBackgroundColor(BG);
        actionBar.setTitleColor(Color.WHITE);
        actionBar.setItemsColor(Color.WHITE, false);
        actionBar.setActionBarMenuOnItemClick(new ActionBar.ActionBarMenuOnItemClick() {
            @Override public void onItemClick(int id) {
                if (id == -1) finishFragment();
            }
        });

        LinearLayout root = column(context);
        root.setFocusableInTouchMode(true);
        root.setBackground(new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{0xff1c3d31, BG, BG}));
        fragmentView = root;
        // ListView may detach or steal focus from an editable header on every filter pass.
        list = new ListView(context);
        list.setDivider(null);
        list.setSelector(android.R.color.transparent);
        list.setVerticalScrollBarEnabled(false);
        root.addView(header(context), LayoutHelper.createLinear(MATCH, WRAP));
        list.addHeaderView(browse(context), null, false);
        list.setAdapter(adapter = new TrackAdapter());
        root.addView(list, LayoutHelper.createLinear(MATCH, 0, 1f));
        controls = playerBar(context);
        root.addView(controls, LayoutHelper.createLinear(MATCH, WRAP, 10, 4, 10, 10));
        refreshPlayer();
        busy(true);
        store.load(result -> update(result, false));
        return root;
    }

    private static EditText searchField(Context context) {
        EditText field = new EditText(context);
        field.setFocusableInTouchMode(true);
        field.setFilters(new InputFilter[]{new InputFilter.LengthFilter(120)});
        field.setSingleLine(true);
        field.setSaveEnabled(false);
        field.setTextSize(15);
        field.setHint(getString(R.string.ModMusicSearch));
        field.setPadding(dp(14), 0, dp(14), 0);
        field.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        field.setImeOptions(EditorInfo.IME_ACTION_DONE | EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING);
        if (Build.VERSION.SDK_INT >= 26) field.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO);
        return field;
    }

    private LinearLayout header(Context context) {
        LinearLayout head = column(context);
        head.setFocusableInTouchMode(true);
        head.setPadding(dp(16), dp(8), dp(16), dp(4));
        LinearLayout modes = new LinearLayout(context);
        modes.setBackground(Theme.createRoundRectDrawable(dp(16), 0xff101b17));
        modes.setPadding(dp(4), dp(4), dp(4), dp(4));
        myMusic = mode(context, R.string.ModMusicLocal, Shelf.ALL);
        audius = mode(context, R.string.ModAudius, Shelf.AUDIUS);
        apple = mode(context, R.string.ModMusicOnline, Shelf.APPLE);
        modes.addView(myMusic, LayoutHelper.createLinear(0, 44, 1f));
        modes.addView(audius, LayoutHelper.createLinear(0, 44, 1f));
        modes.addView(apple, LayoutHelper.createLinear(0, 44, 1f));
        head.addView(modes, LayoutHelper.createLinear(MATCH, WRAP, 0, 0, 0, 12));

        LinearLayout searchBar = new LinearLayout(context);
        search = searchField(context);
        search.setTextColor(Color.WHITE);
        search.setHintTextColor(INK);
        search.setBackground(Theme.createRoundRectDrawable(dp(13), PANEL));
        search.setText(query);
        search.addTextChangedListener(new TextWatcher() {
            @Override public void afterTextChanged(Editable s) {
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
        search.setOnEditorActionListener((v, actionId, event) -> {
            if (actionId == EditorInfo.IME_ACTION_SEARCH || actionId == EditorInfo.IME_ACTION_DONE
                    || event != null && event.getKeyCode() == android.view.KeyEvent.KEYCODE_ENTER
                    && event.getAction() == android.view.KeyEvent.ACTION_UP) {
                if (mode != Shelf.ALL) findMusic();
                else AndroidUtilities.hideKeyboard(search);
                return true;
            }
            return false;
        });
        submit = text(context, 14, BG, true);
        submit.setText(getString(R.string.ModMusicSubmit));
        submit.setGravity(Gravity.CENTER);
        submit.setBackground(Theme.createRoundRectDrawable(dp(13), GREEN));
        submit.setOnClickListener(v -> findMusic());
        searchBar.addView(search, LayoutHelper.createLinear(0, 46, 1f));
        searchBar.addView(submit, LayoutHelper.createLinear(82, 46, 8, 0, 0, 0));
        head.addView(searchBar, LayoutHelper.createLinear(MATCH, WRAP));
        return head;
    }

    private LinearLayout browse(Context context) {
        LinearLayout head = column(context);
        head.setPadding(dp(16), dp(8), dp(16), dp(4));
        local = column(context);
        head.addView(local, LayoutHelper.createLinear(MATCH, WRAP));
        TextView mixes = text(context, 19, Color.WHITE, true);
        mixes.setText(getString(R.string.ModMusicCurated));
        local.addView(mixes, LayoutHelper.createLinear(MATCH, WRAP, 0, 0, 0, 10));
        LinearLayout albums = new LinearLayout(context);
        albums.addView(album(context, Shelf.FOCUS, R.string.ModMusicFocus, 0xff6147bc, 0xff253858),
                LayoutHelper.createLinear(0, 116, 1f, 0, 0, 5, 0));
        albums.addView(album(context, Shelf.ENERGY, R.string.ModMusicEnergy, 0xffb64037, 0xff632250),
                LayoutHelper.createLinear(0, 116, 1f, 5, 0, 0, 0));
        local.addView(albums, LayoutHelper.createLinear(MATCH, WRAP));

        LinearLayout actions = new LinearLayout(context);
        fromFile = action(context, R.string.ModMusicFromFile, R.drawable.msg_add, v -> pickAudio());
        fromBot = action(context, R.string.ModMusicFromBot, R.drawable.msg_bot, v -> bot.open());
        actions.addView(fromFile, LayoutHelper.createLinear(0, WRAP, 1f, 0, 0, 5, 0));
        actions.addView(fromBot, LayoutHelper.createLinear(0, WRAP, 1f, 5, 0, 0, 0));
        local.addView(actions, LayoutHelper.createLinear(MATCH, WRAP, 0, 12, 0, 0));
        TextView hint = text(context, 12, INK, false);
        hint.setText(getString(R.string.ModMusicHint));
        local.addView(hint, LayoutHelper.createLinear(MATCH, WRAP, 0, 8, 0, 12));

        networkHint = text(context, 14, INK, false);
        head.addView(networkHint, LayoutHelper.createLinear(MATCH, WRAP, 0, 0, 0, 12));
        HorizontalScrollView scroll = new HorizontalScrollView(context);
        localFilters = scroll;
        scroll.setHorizontalScrollBarEnabled(false);
        LinearLayout tabs = new LinearLayout(context);
        chips.clear();
        for (Shelf item : new Shelf[]{Shelf.ALL, Shelf.LIKED, Shelf.FILES, Shelf.BOTS}) {
            TextView tab = text(context, 14, Color.WHITE, true);
            tab.setText(label(item));
            tab.setGravity(Gravity.CENTER);
            tab.setPadding(dp(15), 0, dp(15), 0);
            tab.setOnClickListener(v -> select(item));
            tabs.addView(tab, LayoutHelper.createLinear(WRAP, 40, 0, 0, 7, 0));
            chips.put(item, tab);
        }
        scroll.addView(tabs);
        head.addView(scroll, LayoutHelper.createLinear(MATCH, WRAP, 0, 12, 0, 0));
        heading = text(context, 17, Color.WHITE, true);
        LinearLayout row = new LinearLayout(context);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.addView(heading, LayoutHelper.createLinear(0, WRAP, 1f));
        sort = icon(context, R.drawable.msg_list, R.string.SortBy, v -> chooseSort());
        row.addView(sort, LayoutHelper.createLinear(48, 48));
        head.addView(row, LayoutHelper.createLinear(MATCH, WRAP, 0, 6, 0, 0));
        showMode();
        return head;
    }

    private TextView mode(Context context, int label, Shelf target) {
        TextView button = single(context, 14, INK);
        button.setTypeface(AndroidUtilities.bold());
        button.setGravity(Gravity.CENTER);
        button.setText(getString(label));
        button.setOnClickListener(v -> {
            if (mode == target) return;
            mode = target;
            resetResults();
            if (mode == Shelf.ALL && !query.trim().isEmpty()) shelf = Shelf.ALL;
            list.setSelection(0);
            showMode();
            refresh();
        });
        return button;
    }

    private void resetResults() {
        catalog.clear();
        results = new ArrayList<>();
        submitted = searching = failed = false;
    }

    private void showMode() {
        boolean online = mode != Shelf.ALL;
        for (TextView tab : new TextView[]{myMusic, audius, apple}) {
            boolean active = tab == (online ? (mode == Shelf.AUDIUS ? audius : apple) : myMusic);
            tab.setTextColor(active ? BG : INK);
            tab.setSelected(active);
            tab.setBackground(Theme.createRoundRectDrawable(dp(13), active ? GREEN : Color.TRANSPARENT));
        }
        networkHint.setText(getString(mode == Shelf.AUDIUS ? R.string.ModAudiusHint : R.string.ModMusicOnlineHint));
        local.setVisibility(online || !query.trim().isEmpty() ? View.GONE : View.VISIBLE);
        localFilters.setVisibility(online ? View.GONE : View.VISIBLE);
        networkHint.setVisibility(online ? View.VISIBLE : View.GONE);
        submit.setVisibility(online ? View.VISIBLE : View.GONE);
        sort.setVisibility(online ? View.GONE : View.VISIBLE);
        enableSearch();
        search.setHint(getString(online ? R.string.ModMusicFind : R.string.ModMusicSearch));
        search.setImeOptions(EditorInfo.IME_ACTION_SEARCH | EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING);
    }

    private void enableSearch() {
        submit.setEnabled(!searching && !query.trim().isEmpty());
        submit.setAlpha(submit.isEnabled() ? 1f : .45f);
    }

    private void findMusic() {
        if (searching || !available() || mode == Shelf.ALL || query.trim().isEmpty()) return;
        resetResults();
        list.setSelection(0);
        AndroidUtilities.hideKeyboard(search);
        searching = submitted = true;
        enableSearch();
        refresh();
        catalog.search(mode, query, found -> {
            if (!available() || mode == Shelf.ALL) return;
            searching = false;
            enableSearch();
            if (found == null) {
                failed = true;
            } else results = found;
            refresh();
        });
    }

    private View album(Context context, Shelf type, int title, int start, int end) {
        FrameLayout card = new FrameLayout(context);
        GradientDrawable bg = new GradientDrawable(GradientDrawable.Orientation.TL_BR, new int[]{start, end});
        bg.setCornerRadius(dp(17));
        card.setBackground(bg);
        card.setClipToOutline(true);
        View grooves = new View(context) {
            final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
            @Override protected void onDraw(Canvas canvas) {
                float x = getWidth() * .84f, y = getHeight() * .25f;
                paint.setStyle(Paint.Style.FILL);
                paint.setColor(0x990e1019);
                canvas.drawCircle(x, y, dp(60), paint);
                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeWidth(dp(1));
                paint.setColor(0x33ffffff);
                for (int r = 22; r <= 58; r += 4) canvas.drawCircle(x, y, dp(r), paint);
                paint.setStyle(Paint.Style.FILL);
                paint.setColor(type == Shelf.FOCUS ? 0xffb7afff : 0xffffc582);
                canvas.drawCircle(x, y, dp(18), paint);
                paint.setColor(BG);
                canvas.drawCircle(x, y, dp(4), paint);
            }
        };
        card.addView(grooves, LayoutHelper.createFrame(MATCH, MATCH));
        TextView name = text(context, 18, Color.WHITE, true);
        name.setText(getString(title));
        name.setShadowLayer(dp(4), 0, dp(1), 0xaa000000);
        card.addView(name, LayoutHelper.createFrame(MATCH, WRAP, Gravity.BOTTOM, 12, 0, 8, 12));
        ImageView launch = icon(context, R.drawable.ic_action_play, R.string.ModMusicSound, v -> {
            select(type);
            if (!tracks.isEmpty()) player.select(tracks, 0);
        });
        launch.setBackground(Theme.createRoundRectDrawable(dp(22), GREEN));
        launch.setColorFilter(BG);
        card.addView(launch, LayoutHelper.createFrame(42, 42, Gravity.TOP | Gravity.LEFT, 10, 10, 0, 0));
        card.setOnClickListener(v -> select(type));
        return card;
    }

    private void select(Shelf type) {
        shelf = type;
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
        });
    }

    private void refresh() {
        if (adapter == null || destroyed) return;
        if (mode != Shelf.ALL) {
            tracks = results;
            heading.setText(searching ? getString(R.string.Loading) : failed ? getString(R.string.ModMusicNetworkError)
                    : !submitted ? getString(mode == Shelf.AUDIUS ? R.string.ModAudiusBrowse : R.string.ModMusicBrowse)
                    : tracks.isEmpty() ? getString(R.string.ModMusicNone)
                    : label(mode) + "  ·  " + tracks.size());
            adapter.notifyDataSetChanged();
            return;
        }
        local.setVisibility(query.trim().isEmpty() ? View.VISIBLE : View.GONE);
        tracks = MusicCatalog.filter(library.tracks, library.likes, shelf, query);
        MusicCatalog.sort(tracks, order);
        sort.setColorFilter(order == Sort.ORIGINAL ? INK : GREEN);
        for (Shelf key : chips.keySet()) {
            TextView chip = chips.get(key);
            chip.setSelected(key == shelf);
            chip.setTextColor(key == shelf ? BG : Color.WHITE);
            chip.setBackground(Theme.createRoundRectDrawable(dp(22), key == shelf ? GREEN : PANEL));
        }
        heading.setText(loading ? getString(R.string.Loading) : tracks.isEmpty() ? getString(R.string.ModMusicEmpty)
                : label(shelf) + "  ·  " + tracks.size());
        adapter.notifyDataSetChanged();
    }

    boolean available() {
        return !destroyed && !isFinished && store.active() && getParentActivity() != null;
    }

    void busy(boolean value) {
        loading = value;
        fromFile.setEnabled(!value);
        fromBot.setEnabled(!value);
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
                if (mode == Shelf.ALL) select(Shelf.ALL);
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
        busy(true);
        store.importFile(intent.getData(), value -> update(value, true));
    }

    void importBotAudio(File file, String title) {
        store.importBotAudio(file, title, value -> update(value, true));
    }

    void toast(int id) {
        if (available()) Toast.makeText(getParentActivity(), getString(id), Toast.LENGTH_SHORT).show();
    }

    private void remove(Track track) {
        if (loading || track.resource != 0 || !available()) return;
        AlertDialog confirm = new AlertDialog.Builder(getParentActivity(), getResourceProvider())
                .setTitle(getString(R.string.ModMusicRemove))
                .setMessage(getString(R.string.ModMusicRemoveHint))
                .setNegativeButton(getString(R.string.Cancel), null)
                .setPositiveButton(getString(R.string.Delete), (dialog, which) -> {
                    player.forget(track.key);
                    busy(true);
                    store.remove(track, result -> update(result, false));
                }).create();
        DialogCapturePolicy.inherit(confirm, getParentActivity());
        showDialog(confirm);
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

    private final class TrackRow extends LinearLayout {
        final TextView title, detail;
        final ImageView disc, like, delete;
        Track item;

        TrackRow(Context context) {
            super(context);
            setGravity(Gravity.CENTER_VERTICAL);
            setPadding(dp(16), dp(7), dp(8), dp(7));
            setBackground(Theme.createSelectorDrawable(0x24ffffff, Theme.RIPPLE_MASK_ALL));
            disc = new ImageView(context);
            addView(disc, LayoutHelper.createLinear(46, 46));
            LinearLayout labels = column(context);
            title = single(context, 16, Color.WHITE);
            detail = single(context, 13, INK);
            labels.addView(title);
            labels.addView(detail);
            addView(labels, LayoutHelper.createLinear(0, WRAP, 1f, 12, 0, 2, 0));
            like = icon(context, R.drawable.photo_star, R.string.ModMusicLiked, v -> {
                if (loading || !available()) return;
                busy(true);
                store.toggleLike(item, result -> update(result, false));
            });
            addView(like, LayoutHelper.createLinear(46, 46));
            delete = icon(context, R.drawable.msg_delete, R.string.ModMusicRemove, v -> {
                if (item instanceof OnlineMusicSearch.Song song) Browser.openUrl(getContext(), song.page);
                else remove(item);
            });
            addView(delete, LayoutHelper.createLinear(46, 46));
            setOnLongClickListener(v -> {
                if (!available() || isPaused() || item.source == Shelf.APPLE) return false;
                if (!player.fullTrack()) return false;
                if (item.key.equals(player.current().key)) showPlayerMenu();
                else queueActions(item);
                return true;
            });
            setOnClickListener(v -> {
                if (!available() || isPaused()) return;
                if (item instanceof OnlineMusicSearch.Song song && song.source == Shelf.APPLE) {
                    if (song.stream == null) Browser.openUrl(getContext(), song.page);
                    else player.select(java.util.Collections.singletonList(item), 0);
                } else player.select(tracks, tracks.indexOf(item));
            });
        }

        void updatePlayback() {
            boolean active = player.current() != null && player.current().key.equals(item.key);
            title.setTextColor(active ? GREEN : Color.WHITE);
            if (item.source != Shelf.APPLE) {
                disc.setImageResource(active && player.playing() ? R.drawable.ic_action_pause : R.drawable.ic_action_play);
            }
        }

        void bind(Track track) {
            item = track;
            disc.setTag(track);
            boolean liked = library.likes.contains(item.key);
            updatePlayback();
            title.setText(item.title.isEmpty() ? getString(R.string.ModMusicTitle) : item.title);
            detail.setText((item.artist.isEmpty() ? label(item.source) : item.artist) + "  ·  " + clock(item.duration));
            disc.setColorFilter(Color.WHITE);
            disc.setBackground(Theme.createRoundRectDrawable(dp(10), switch (item.source) {
                case FOCUS -> 0xff574595;
                case ENERGY -> 0xffa7374f;
                case BOTS -> 0xff2b6091;
                default -> 0xff267458;
            }));
            like.setImageResource(liked ? R.drawable.photo_star_fill : R.drawable.photo_star);
            like.setColorFilter(liked ? GREEN : INK);
            like.setSelected(liked);
            boolean web = item instanceof OnlineMusicSearch.Song;
            like.setVisibility(web ? GONE : VISIBLE);
            delete.setVisibility(item.resource == 0 && (!(item instanceof OnlineMusicSearch.Song song)
                    || song.page != null) ? VISIBLE : GONE);
            delete.setImageResource(web ? R.drawable.msg_share : R.drawable.msg_delete);
            delete.setContentDescription(getString(item.source == Shelf.AUDIUS ? R.string.ModAudiusOpen
                    : web ? R.string.ModMusicOpen : R.string.ModMusicRemove));
            disc.setScaleType(item.source == Shelf.APPLE ? ImageView.ScaleType.CENTER_CROP : ImageView.ScaleType.CENTER);
            disc.setClipToOutline(true);
            if (item instanceof OnlineMusicSearch.Song song && song.source == Shelf.APPLE) {
                detail.setText(song.artist + "  ·  " + getString(song.stream == null
                        ? R.string.ModMusicNoPreview : R.string.ModMusicPreview));
                disc.setImageResource(R.drawable.ic_action_play);
                disc.clearColorFilter();
                catalog.showCover(song, disc);
            }
        }
    }

    private View playerBar(Context context) {
        LinearLayout panel = column(context);
        panel.setBackground(Theme.createRoundRectDrawable(dp(16), 0xff234337));
        panel.setPadding(dp(10), dp(8), dp(10), dp(6));
        LinearLayout info = new LinearLayout(context);
        info.setGravity(Gravity.CENTER_VERTICAL);
        now = single(context, 15, Color.WHITE);
        time = single(context, 12, INK);
        info.addView(now, LayoutHelper.createLinear(0, WRAP, 1f, 6, 0, 6, 0));
        info.addView(time, LayoutHelper.createLinear(WRAP, WRAP, 0, 0, 6, 0));
        options = icon(context, R.drawable.ic_ab_other, R.string.ModMusicPlayer, v -> showPlayerMenu());
        info.addView(options, LayoutHelper.createLinear(44, 44));
        now.setOnClickListener(v -> showPlayerMenu());
        panel.addView(info, LayoutHelper.createLinear(MATCH, WRAP));
        seek = new SeekBar(context);
        seek.setProgressTintList(ColorStateList.valueOf(GREEN));
        seek.setSecondaryProgressTintList(ColorStateList.valueOf(0x66ffffff));
        seek.setThumbTintList(ColorStateList.valueOf(GREEN));
        seek.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar bar, int value, boolean user) {
                if (user) time.setText(clock(value) + " / " + clock(bar.getMax()));
            }
            @Override public void onStartTrackingTouch(SeekBar bar) { seeking = true; }
            @Override public void onStopTrackingTouch(SeekBar bar) {
                seeking = false;
                player.seek(bar.getProgress());
                updateProgress();
            }
        });
        panel.addView(seek, LayoutHelper.createLinear(MATCH, 32));
        LinearLayout bar = new LinearLayout(context);
        bar.setGravity(Gravity.CENTER);
        shuffle = icon(context, R.drawable.player_new_shuffle, R.string.ShuffleList, v -> player.toggleShuffle());
        previous = icon(context, R.drawable.ic_action_previous, R.string.ModMusicPrev, v -> player.skip(-1));
        play = icon(context, R.drawable.ic_action_play, R.string.ModMusicPlay, v -> player.toggle());
        play.setBackground(Theme.createRoundRectDrawable(dp(24), GREEN));
        play.setColorFilter(BG);
        forward = icon(context, R.drawable.ic_action_next, R.string.Next, v -> player.skip(1));
        repeat = icon(context, R.drawable.player_new_repeatall, R.string.AccDescrRepeatOff, v -> player.cycleRepeat());
        previous.setOnLongClickListener(v -> { player.skipSeconds(-15); return true; });
        forward.setOnLongClickListener(v -> { player.skipSeconds(15); return true; });
        bar.addView(shuffle, LayoutHelper.createLinear(0, 48, 1f));
        bar.addView(previous, LayoutHelper.createLinear(0, 48, 1f));
        bar.addView(play, LayoutHelper.createLinear(48, 48));
        bar.addView(forward, LayoutHelper.createLinear(0, 48, 1f));
        bar.addView(repeat, LayoutHelper.createLinear(0, 48, 1f));
        panel.addView(bar, LayoutHelper.createLinear(MATCH, 48));
        return panel;
    }

    private void choose(String title, String hint, String[] choices, int[] icons, java.util.function.IntConsumer onPick) {
        if (!available() || isPaused()) return;
        AlertDialog menu = new AlertDialog.Builder(getParentActivity(), getResourceProvider())
                .setTitle(title).setMessage(hint).setItems(choices, icons, (d, index) -> {
                    if (available() && !isPaused()) onPick.accept(index);
                }).setNegativeButton(getString(R.string.Cancel), null).create();
        DialogCapturePolicy.inherit(menu, getParentActivity());
        showDialog(menu);
    }

    private void chooseSort() {
        String[] labels = {getString(R.string.ModMusicOriginal), getString(R.string.ModMusicTitleSort),
                getString(R.string.ModMusicArtistSort), getString(R.string.ModMusicLongest), getString(R.string.ModMusicShortest)};
        labels[order.ordinal()] = "✓  " + labels[order.ordinal()];
        choose(getString(R.string.SortBy), null, labels, null, index -> {
            order = Sort.values()[index];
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
        if (left != 0) timer += "  ·  " + (left < 0 ? getString(R.string.ModMusicTrackEnd) : clock(left));
        String[] labels = {getString(R.string.ModMusicQueue),
                getString(R.string.ModMusicSpeed) + "  ·  " + speedLabel(player.speed()), timer,
                player.seekable() ? getString(R.string.ModMusicBack15) : null,
                player.seekable() ? getString(R.string.ModMusicForward15) : null};
        int[] icons = {R.drawable.msg_list, R.drawable.msg_speed, R.drawable.msg_recent,
                R.drawable.ic_action_previous, R.drawable.ic_action_next};
        choose(getString(R.string.ModMusicPlayer), getString(R.string.ModMusicQueueHint), labels, icons, index -> {
            if (!player.fullTrack()) return;
            switch (index) {
                case 0 -> showQueue();
                case 1 -> chooseSpeed();
                case 2 -> chooseTimer();
                case 3 -> player.skipSeconds(-15);
                case 4 -> player.skipSeconds(15);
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

    private void queueActions(Track track) {
        if (!player.fullTrack() || track.source == Shelf.APPLE || !available()) return;
        if (player.current().key.equals(track.key)) {
            showPlayerMenu();
            return;
        }
        boolean queued = player.contains(track.key);
        String[] labels = {getString(R.string.ModMusicPlayNext), getString(R.string.ModMusicPlayLast),
                queued ? getString(R.string.ModMusicUnqueue) : null};
        boolean manual = player.shuffled() || player.repeatMode() == Player.REPEAT_MODE_ONE;
        choose(track.title, manual ? getString(R.string.ModMusicQueueManual) : null, labels,
                new int[]{R.drawable.ic_action_next, R.drawable.msg_add, R.drawable.msg_clear}, index -> {
                    if (!player.fullTrack() || player.current().key.equals(track.key)) return;
                    if (index == 2) player.forget(track.key);
                    else if (!player.enqueue(track, index == 0)) return;
                    toast(R.string.ModMusicQueued);
                });
    }

    private final class QueueAdapter extends BaseAdapter {
        private final List<Track> queue;
        private List<Integer> positions;
        private Track current = player.current();

        QueueAdapter(List<Track> queue) {
            this.queue = queue;
            positions = MusicCatalog.queuePositions(queue, "");
        }

        void filter(String query, ListView rows) {
            positions = MusicCatalog.queuePositions(queue, query);
            notifyDataSetChanged();
            if (!positions.isEmpty()) rows.setSelection(query.trim().isEmpty() ? startPosition() : 0);
        }

        void updateCurrent(Track track) {
            if (current == track) return;
            current = track;
            notifyDataSetChanged();
        }

        int startPosition() {
            if (current == null) return 0;
            for (int i = 0; i < queue.size(); i++) {
                if (current.key.equals(queue.get(i).key)) return Math.max(0, i - 1);
            }
            return 0;
        }

        @Override public int getCount() { return positions.size(); }
        @Override public Track getItem(int i) { return queue.get(positions.get(i)); }
        @Override public long getItemId(int i) { return positions.get(i); }
        @Override public boolean hasStableIds() { return true; }
        @Override public View getView(int i, View convert, ViewGroup parent) {
            TextView row = convert instanceof TextView text ? text : single(parent.getContext(), 16, INK);
            Track track = getItem(i);
            boolean active = current != null && current.key.equals(track.key);
            row.setTextColor(getThemedColor(active ? Theme.key_dialogTextBlue : Theme.key_dialogTextBlack));
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(dp(24), 0, dp(24), 0);
            row.setHeight(dp(50));
            String label = track.title + (track.artist.isEmpty() ? "" : " · " + track.artist);
            row.setText((active ? "▶  " : (getItemId(i) + 1) + "   ") + label);
            row.setContentDescription(active ? getString(R.string.ModMusicQueueCurrent) + ": " + label : null);
            row.setTag(track);
            return row;
        }
    }

    private LinearLayout queueSearch(Context context, QueueAdapter queue, ListView rows) {
        LinearLayout bar = new LinearLayout(context);
        bar.setBackground(Theme.createRoundRectDrawable(dp(13), getThemedColor(Theme.key_dialogSearchBackground)));
        EditText field = searchField(context);
        field.setBackground(null);
        field.setTextColor(getThemedColor(Theme.key_dialogSearchText));
        field.setHintTextColor(getThemedColor(Theme.key_dialogSearchHint));
        field.setImeOptions(field.getImeOptions() | EditorInfo.IME_FLAG_NO_EXTRACT_UI);
        field.setOnEditorActionListener((v, action, event) -> {
            if (action != EditorInfo.IME_ACTION_DONE) return false;
            AndroidUtilities.hideKeyboard(field);
            return true;
        });
        ImageView clear = icon(context, R.drawable.msg_clear_input, R.string.ClearButton, v -> field.setText(""));
        clear.setColorFilter(getThemedColor(Theme.key_dialogSearchIcon));
        clear.setVisibility(View.GONE);
        bar.addView(field, LayoutHelper.createLinear(0, MATCH, 1f));
        bar.addView(clear, LayoutHelper.createLinear(48, MATCH));
        field.addTextChangedListener(new TextWatcher() {
            @Override public void afterTextChanged(Editable s) {
                clear.setVisibility(s.length() == 0 ? View.GONE : View.VISIBLE);
                queue.filter(s.toString(), rows);
            }
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) {}
        });
        return bar;
    }

    private void showQueue() {
        List<Track> queue = player.queue();
        if (queue.isEmpty() || !available()) return;
        Context context = getParentActivity();
        LinearLayout content = column(context);
        content.setFocusableInTouchMode(true);
        QueueAdapter items = new QueueAdapter(queue);
        ListView rows = new ListView(context);
        rows.setDivider(null);
        rows.setNestedScrollingEnabled(true);
        rows.setAdapter(items);
        int height = Math.min(250, 50 * queue.size());
        if (queue.size() > 1) {
            content.addView(queueSearch(context, items, rows), LayoutHelper.createLinear(MATCH, 48, 16, 0, 16, 4));
            TextView empty = text(context, 15, getThemedColor(Theme.key_dialogTextGray), false);
            empty.setText(getString(R.string.ModMusicQueueEmpty));
            empty.setGravity(Gravity.CENTER);
            empty.setPadding(dp(16), 0, dp(16), 0);
            empty.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
            content.addView(empty, LayoutHelper.createLinear(MATCH, height));
            rows.setEmptyView(empty);
        }
        content.addView(rows, LayoutHelper.createLinear(MATCH, height));
        AlertDialog dialog = new AlertDialog.Builder(context, getResourceProvider())
                .setTitle(getString(R.string.ModMusicQueue))
                .setView(content)
                .setNegativeButton(getString(R.string.Close), null).create();
        rows.setOnItemClickListener((parent, v, i, id) -> {
            dialog.dismiss();
            if (available() && !isPaused() && v.getTag() instanceof Track track) player.playQueued(track.key);
        });
        rows.setOnItemLongClickListener((parent, v, i, id) -> {
            dialog.dismiss();
            if (available() && !isPaused() && v.getTag() instanceof Track track) queueActions(track);
            return true;
        });
        rows.setSelection(items.startPosition());
        DialogCapturePolicy.inherit(dialog, getParentActivity());
        if (showDialog(dialog, d -> {
            if (visibleQueue == items) visibleQueue = null;
        }) != null) visibleQueue = items;
    }

    private final Runnable tick = this::updateProgress;

    private void updateProgress() {
        AndroidUtilities.cancelRunOnUIThread(tick);
        Track current = player.current();
        if (destroyed || current == null || controls == null) return;
        int position = player.position();
        if (!seeking) {
            seek.setProgress(position);
            seek.setSecondaryProgress(player.buffered());
            time.setText(player.playing() && player.buffering() ? getString(R.string.Loading)
                    : clock(position) + " / " + clock(seek.getMax()));
        }
        if (!isPaused() && player.playing()) AndroidUtilities.runOnUIThread(tick, 500);
    }

    private void refreshPlayer() {
        if (controls == null || destroyed) return;
        Track track = player.current();
        if (visibleQueue != null) visibleQueue.updateCurrent(track);
        controls.setVisibility(track == null ? View.GONE : View.VISIBLE);
        if (track != null) {
            boolean preview = track.source == Shelf.APPLE;
            options.setVisibility(preview ? View.GONE : View.VISIBLE);
            options.setColorFilter(player.sleepRemaining() != 0 || player.speed() != 1f ? GREEN : Color.WHITE);
            now.setClickable(!preview);
            previous.setVisibility(preview ? View.GONE : View.VISIBLE);
            forward.setVisibility(preview ? View.GONE : View.VISIBLE);
            shuffle.setVisibility(preview ? View.GONE : View.VISIBLE);
            repeat.setVisibility(preview ? View.GONE : View.VISIBLE);
            shuffle.setSelected(player.shuffled());
            shuffle.setColorFilter(player.shuffled() ? GREEN : INK);
            int mode = player.repeatMode();
            repeat.setImageResource(mode == Player.REPEAT_MODE_ONE
                    ? R.drawable.player_new_repeatone : R.drawable.player_new_repeatall);
            repeat.setSelected(mode != Player.REPEAT_MODE_OFF);
            repeat.setColorFilter(repeat.isSelected() ? GREEN : INK);
            repeat.setContentDescription(getString(mode == Player.REPEAT_MODE_ONE ? R.string.AccDescrRepeatOne
                    : mode == Player.REPEAT_MODE_ALL ? R.string.AccDescrRepeatList : R.string.AccDescrRepeatOff));
            String title = track.title.isEmpty() ? getString(R.string.ModMusicTitle) : track.title;
            now.setText((preview ? getString(R.string.ModMusicPreview) + " · " : "") + title
                    + (track.artist.isEmpty() ? "" : " · " + track.artist));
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

    @Override public void onResume() {
        super.onResume();
        if (!store.active()) finishFragment();
        else refreshPlayer();
    }

    @Override public void onPause() {
        AndroidUtilities.cancelRunOnUIThread(tick);
        if (player != null) player.pause();
        super.onPause();
    }

    @Override public void onFragmentDestroy() {
        destroyed = true;
        visibleQueue = null;
        catalog.close();
        AndroidUtilities.cancelRunOnUIThread(tick);
        if (bot != null) bot.close();
        if (player != null) player.close();
        super.onFragmentDestroy();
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

    private static TextView single(Context context, int size, int color) {
        TextView label = text(context, size, color, size >= 15);
        label.setSingleLine();
        label.setEllipsize(TextUtils.TruncateAt.END);
        return label;
    }

    private static ImageView icon(Context context, int image, int description, View.OnClickListener click) {
        ImageView button = new ImageView(context);
        button.setImageResource(image);
        button.setScaleType(ImageView.ScaleType.CENTER);
        button.setColorFilter(Color.WHITE);
        button.setBackground(Theme.createSelectorDrawable(0x33ffffff, Theme.RIPPLE_MASK_ALL));
        button.setContentDescription(getString(description));
        button.setOnClickListener(click);
        return button;
    }

    private static TextView action(Context context, int title, int icon, View.OnClickListener click) {
        TextView button = text(context, 15, Color.WHITE, true);
        button.setText(getString(title));
        button.setGravity(Gravity.CENTER);
        button.setCompoundDrawablesWithIntrinsicBounds(icon, 0, 0, 0);
        button.getCompoundDrawables()[0].mutate().setTint(GREEN);
        button.setCompoundDrawablePadding(dp(4));
        button.setMinHeight(dp(48));
        button.setPadding(dp(10), dp(4), dp(10), dp(4));
        button.setBackground(Theme.createSimpleSelectorRoundRectDrawable(dp(14), PANEL, 0x33ffffff, Color.WHITE));
        button.setOnClickListener(click);
        return button;
    }
}
