package org.telegram.ui;

import android.content.ContentResolver;
import android.content.Context;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;

import androidx.media3.common.AudioAttributes;
import androidx.media3.common.C;
import androidx.media3.common.MediaItem;
import androidx.media3.common.Player;
import androidx.media3.common.Timeline;
import androidx.media3.datasource.ByteArrayDataSource;
import androidx.media3.exoplayer.DefaultRenderersFactory;
import androidx.media3.exoplayer.ExoPlayer;
import androidx.media3.exoplayer.source.ProgressiveMediaSource;

import org.telegram.messenger.ApplicationLoader;
import org.telegram.messenger.forkgram.MusicCatalog;
import org.telegram.messenger.forkgram.MusicCatalog.Shelf;
import org.telegram.messenger.forkgram.MusicCatalog.Track;
import org.telegram.messenger.forkgram.MusicPlaylist;
import org.telegram.messenger.forkgram.MusicStore;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** One lazy, folder-scoped player. Media3 owns the queue, audio focus and headset events. */
final class MusicPlayback implements Player.Listener {
    private final Context context = ApplicationLoader.applicationContext;
    private final MusicStore store;
    private final Runnable changed, error;
    private ExoPlayer player;
    private int repeat = Player.REPEAT_MODE_OFF;
    private boolean shuffle;
    private float speed = 1f;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private long sleepAt;
    private boolean stopAfterTrack;
    private final Runnable sleep = this::stopOnTimer;

    private void stopOnTimer() {
        sleepAt = 0;
        pause();
        changed.run();
    }

    MusicPlayback(MusicStore store, Runnable changed, Runnable error) {
        this.store = store;
        this.changed = changed;
        this.error = error;
    }

    private void createPlayer() {
        DefaultRenderersFactory renderers = new DefaultRenderersFactory(context)
                .setExtensionRendererMode(DefaultRenderersFactory.EXTENSION_RENDERER_MODE_ON);
        player = new ExoPlayer.Builder(context, renderers)
                .setAudioAttributes(new AudioAttributes.Builder().setUsage(C.USAGE_MEDIA)
                        .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC).build(), true)
                .setHandleAudioBecomingNoisy(true)
                .build();
        player.addListener(this);
    }

    @Override public void onPlayWhenReadyChanged(boolean playWhenReady, int reason) {
        if (!playWhenReady && stopAfterTrack && reason == Player.PLAY_WHEN_READY_CHANGE_REASON_END_OF_MEDIA_ITEM) {
            setSleep(0);
        }
    }

    @Override public void onEvents(Player source, Player.Events events) {
        if (source != player) return;
        if (!store.active()) {
            close();
            return;
        }
        if (source.getPlaybackState() == Player.STATE_ENDED && source.getPlayWhenReady()) {
            player.pause();
        }
        if (events.contains(Player.EVENT_PLAYER_ERROR) && player.getPlayerError() != null) {
            player.pause();
            error.run();
        }
        if (events.containsAny(Player.EVENT_MEDIA_ITEM_TRANSITION, Player.EVENT_PLAYBACK_STATE_CHANGED,
                Player.EVENT_PLAY_WHEN_READY_CHANGED, Player.EVENT_TIMELINE_CHANGED,
                Player.EVENT_REPEAT_MODE_CHANGED, Player.EVENT_SHUFFLE_MODE_ENABLED_CHANGED,
                Player.EVENT_POSITION_DISCONTINUITY, Player.EVENT_PLAYER_ERROR)) {
            changed.run();
        }
    }

    Track current() {
        MediaItem item = player == null ? null : player.getCurrentMediaItem();
        return item == null || item.localConfiguration == null ? null : (Track) item.localConfiguration.tag;
    }

    boolean playing() {
        return player != null && player.getPlayWhenReady() && player.getPlayerError() == null
                && player.getPlaybackState() != Player.STATE_ENDED;
    }

    boolean buffering() {
        return player != null && player.getPlaybackState() == Player.STATE_BUFFERING;
    }

    int position() {
        return player == null ? 0 : (int) player.getCurrentPosition();
    }

    int buffered() {
        return player == null ? 0 : (int) player.getBufferedPosition();
    }

    int duration() {
        Track track = current();
        if (track == null) return 0;
        long duration = player.getDuration();
        return duration > 0 && duration <= Integer.MAX_VALUE ? (int) duration : track.duration;
    }

    void seek(int ms) {
        if (player != null && player.isCurrentMediaItemSeekable()) player.seekTo(ms);
    }

    boolean seekable() {
        return player != null && player.isCurrentMediaItemSeekable();
    }

    private MediaItem item(Track track) {
        Uri uri;
        if (track instanceof OnlineMusicSearch.Song song) {
            if (song.stream == null) throw new IllegalArgumentException();
            uri = Uri.parse(song.stream);
        } else if (track.resource != 0) {
            uri = new Uri.Builder().scheme(ContentResolver.SCHEME_ANDROID_RESOURCE)
                    .authority(context.getPackageName()).appendPath(Integer.toString(track.resource)).build();
        } else {
            uri = Uri.fromFile(store.audio(track));
        }
        return new MediaItem.Builder().setMediaId(track.key).setUri(uri).setTag(track).build();
    }

    void select(List<Track> list, int index) {
        if (!store.active() || index < 0 || index >= list.size()) return;
        Track track = list.get(index);
        try {
            if (player == null) createPlayer();
            if (MusicCatalog.matchesQueue(list, player.getMediaItemCount(), i -> player.getMediaItemAt(i).mediaId)) {
                if (index == player.getCurrentMediaItemIndex()) toggle();
                else playAt(index);
                return;
            }
            boolean preview = track.source == Shelf.APPLE;
            if (preview) setSleep(0);
            player.setPlaybackSpeed(preview ? 1f : speed);
            player.setRepeatMode(preview ? Player.REPEAT_MODE_OFF : repeat);
            player.setShuffleModeEnabled(!preview && shuffle);
            if (preview) {
                // A preview never queues the next result. Keep Apple's origin and redirect checks
                // even on seeks, with just this short clip held in memory by the loading thread.
                ProgressiveMediaSource.Factory previews = new ProgressiveMediaSource.Factory(() ->
                        new ByteArrayDataSource(new ByteArrayDataSource.UriResolver() {
                            private byte[] clip;
                            @Override public byte[] resolve(Uri uri) throws java.io.IOException {
                                if (clip == null) clip = OnlineMusicSearch.readPreview(uri.toString());
                                return clip;
                            }
                        }));
                player.setMediaSource(previews.createMediaSource(item(track)));
            } else {
                ArrayList<MediaItem> items = new ArrayList<>(list.size());
                for (Track entry : list) items.add(item(entry));
                player.setMediaItems(items, index, 0);
            }
            player.prepare();
            player.play();
        } catch (RuntimeException e) {
            close();
            error.run();
        }
    }

    void skip(int direction) {
        Track track = current();
        if (track == null || track.source == Shelf.APPLE || !store.active()) return;
        int next = adjacentIndex(direction);
        if (next != C.INDEX_UNSET) playAt(next);
    }

    boolean canSwipeTracks() {
        return fullTrack() && player.getMediaItemCount() > 1 && player.getPlayerError() == null
                && player.isCommandAvailable(Player.COMMAND_SEEK_TO_MEDIA_ITEM)
                && player.getPlaybackState() != Player.STATE_IDLE && player.getPlaybackState() != Player.STATE_ENDED;
    }

    void skipFromTitle(int direction) {
        if (!canSwipeTracks()) return;
        int next = adjacentIndex(direction);
        // Keep a paused track paused. A title gesture is never a request to start a player.
        if (next != C.INDEX_UNSET) player.seekToDefaultPosition(next);
    }

    private int adjacentIndex(int direction) {
        Timeline timeline = player.getCurrentTimeline();
        int index = player.getCurrentMediaItemIndex();
        // Manual skips wrap even when automatic repeat is disabled or set to a single track.
        return direction > 0 ? timeline.getNextWindowIndex(index, Player.REPEAT_MODE_ALL, shuffle)
                : timeline.getPreviousWindowIndex(index, Player.REPEAT_MODE_ALL, shuffle);
    }

    private void playAt(int index) {
        player.seekToDefaultPosition(index);
        if (player.getPlaybackState() == Player.STATE_IDLE) player.prepare();
        player.play();
    }

    boolean fullTrack() {
        Track track = current();
        return track != null && track.source != Shelf.APPLE && store.active();
    }

    float speed() {
        return speed;
    }

    void setSpeed(float value) {
        if (!fullTrack() || !(value >= 0.5f && value <= 2f)) return;
        player.setPlaybackSpeed(value);
        speed = value;
        changed.run();
    }

    // -1 pauses at the next item boundary, zero clears the timer.
    void setSleep(int minutes) {
        if (minutes != 0 && (!fullTrack() || minutes < -1 || minutes > 120)) return;
        handler.removeCallbacks(sleep);
        stopAfterTrack = minutes == -1;
        if (player != null) player.setPauseAtEndOfMediaItems(stopAfterTrack);
        long delay = minutes * 60_000L;
        sleepAt = minutes > 0 ? SystemClock.elapsedRealtime() + delay : 0;
        if (minutes > 0) handler.postDelayed(sleep, delay);
        changed.run();
    }

    void reconcileExpiredSleep() {
        // Handler deadlines use uptime, while the displayed timer counts real elapsed time.
        if (sleepAt > 0 && sleepAt <= SystemClock.elapsedRealtime()) {
            handler.removeCallbacks(sleep);
            stopOnTimer();
        }
    }

    int sleepRemaining() {
        if (stopAfterTrack) return -1;
        return (int) Math.max(0, sleepAt - SystemClock.elapsedRealtime());
    }

    void skipSeconds(int seconds) {
        if (!fullTrack() || !seekable()) return;
        long to = position() + seconds * 1000L;
        seek((int) Math.max(0, Math.min(to, duration() > 0 ? duration() : Integer.MAX_VALUE)));
    }

    List<Track> queue() {
        ArrayList<Track> result = new ArrayList<>();
        if (!fullTrack()) return result;
        Timeline timeline = player.getCurrentTimeline();
        int i = timeline.getFirstWindowIndex(shuffle);
        while (i != C.INDEX_UNSET) {
            result.add((Track) player.getMediaItemAt(i).localConfiguration.tag);
            i = timeline.getNextWindowIndex(i, Player.REPEAT_MODE_OFF, shuffle);
        }
        return result;
    }

    private boolean acceptsPlaylist() {
        return fullTrack() && player.isCommandAvailable(Player.COMMAND_CHANGE_MEDIA_ITEMS)
                && player.getPlayerError() == null && player.getPlaybackState() != Player.STATE_ENDED
                && !player.getShuffleModeEnabled() && player.getRepeatMode() != Player.REPEAT_MODE_ONE
                && player.getMediaItemCount() < MusicPlaylist.MAX_TRACKS;
    }

    List<Track> appendableQueue() {
        if (!acceptsPlaylist()) return Collections.emptyList();
        List<Track> order = queue();
        return MusicPlaylist.canSaveQueue(order) ? order : Collections.emptyList();
    }

    boolean matchesAppendableQueue(List<Track> expected) {
        return acceptsPlaylist() && !expected.isEmpty() && MusicCatalog.matchesQueue(expected,
                player.getMediaItemCount(), i -> player.getMediaItemAt(i).mediaId)
                && MusicPlaylist.canSaveQueue(queue());
    }

    boolean appendPlaylist(List<Track> expected, MusicPlaylist playlist, List<Track> saved) {
        if (!matchesAppendableQueue(expected)) return false;
        List<Track> tail = playlist.queueTail(expected, saved);
        if (tail.isEmpty() || expected.size() + tail.size() > MusicPlaylist.MAX_TRACKS) return false;
        try {
            // One timeline change. Do not select, prepare, seek, start, or change playback modes.
            ArrayList<MediaItem> items = new ArrayList<>(tail.size());
            for (Track track : tail) items.add(item(track));
            player.addMediaItems(items);
            return true;
        } catch (RuntimeException e) {
            return false;
        }
    }

    boolean contains(String key) {
        return indexOf(key) != C.INDEX_UNSET;
    }

    private int indexOf(String key) {
        if (player != null) {
            for (int i = 0; i < player.getMediaItemCount(); i++) {
                if (key.equals(player.getMediaItemAt(i).mediaId)) return i;
            }
        }
        return C.INDEX_UNSET;
    }

    void playQueued(String key) {
        if (!fullTrack()) return;
        int index = indexOf(key);
        if (index != C.INDEX_UNSET) playAt(index);
    }

    boolean enqueue(Track track, boolean next) {
        if (!fullTrack() || track.source == Shelf.APPLE || track.key.equals(current().key)) return false;
        int from = indexOf(track.key);
        int target = next ? player.getCurrentMediaItemIndex() + 1 : player.getMediaItemCount();
        try {
            if (from == C.INDEX_UNSET) {
                player.addMediaItem(target, item(track));
            } else {
                // Media3 uses the target index after removing the old occurrence.
                int destination = from < target ? target - 1 : target;
                if (from != destination) player.moveMediaItem(from, destination);
                else if (!shuffle && repeat != Player.REPEAT_MODE_ONE) return false;
            }
            if (shuffle) toggleShuffle();
            if (repeat == Player.REPEAT_MODE_ONE) cycleRepeat();
            return true;
        } catch (RuntimeException e) {
            error.run();
            return false;
        }
    }

    boolean shuffled() {
        return shuffle;
    }

    void toggleShuffle() {
        if (current() == null || current().source == Shelf.APPLE) return;
        shuffle = !shuffle;
        player.setShuffleModeEnabled(shuffle);
    }

    int repeatMode() {
        return repeat;
    }

    void cycleRepeat() {
        if (current() == null || current().source == Shelf.APPLE) return;
        repeat = switch (repeat) {
            case Player.REPEAT_MODE_OFF -> Player.REPEAT_MODE_ALL;
            case Player.REPEAT_MODE_ALL -> Player.REPEAT_MODE_ONE;
            default -> Player.REPEAT_MODE_OFF;
        };
        player.setRepeatMode(repeat);
    }

    void forget(String key) {
        int index = indexOf(key);
        if (index == C.INDEX_UNSET) return;
        if (player.getMediaItemCount() == 1) close();
        else player.removeMediaItem(index); // Media3 chooses the surviving current item without rebuilding the queue.
    }

    void toggle() {
        if (player == null || !store.active()) return;
        if (playing()) {
            pause();
            return;
        }
        if (player.getPlaybackState() == Player.STATE_ENDED) player.seekTo(0);
        if (player.getPlaybackState() == Player.STATE_IDLE) player.prepare();
        player.play();
    }

    void pause() {
        if (player != null) player.pause();
    }

    void close() {
        if (player == null) return;
        handler.removeCallbacks(sleep);
        sleepAt = 0;
        stopAfterTrack = false;
        player.removeListener(this);
        player.release();
        player = null;
        changed.run();
    }
}
