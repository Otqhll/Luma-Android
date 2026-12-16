package org.telegram.ui;

import android.content.ContentResolver;
import android.content.Context;
import android.net.Uri;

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
import org.telegram.messenger.forkgram.MusicStore;

import java.util.ArrayList;
import java.util.List;

/** One lazy, folder-scoped player. Media3 owns the queue, audio focus and headset events. */
final class MusicPlayback implements Player.Listener {
    private final Context context = ApplicationLoader.applicationContext;
    private final MusicStore store;
    private final Runnable changed, error;
    private ExoPlayer player;
    private int repeat = Player.REPEAT_MODE_OFF;
    private boolean shuffle;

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
        Timeline timeline = player.getCurrentTimeline();
        int index = player.getCurrentMediaItemIndex();
        // Manual skips wrap even when automatic repeat is disabled or set to a single track.
        int next = direction > 0 ? timeline.getNextWindowIndex(index, Player.REPEAT_MODE_ALL, shuffle)
                : timeline.getPreviousWindowIndex(index, Player.REPEAT_MODE_ALL, shuffle);
        if (next != C.INDEX_UNSET) playAt(next);
    }

    private void playAt(int index) {
        player.seekToDefaultPosition(index);
        if (player.getPlaybackState() == Player.STATE_IDLE) player.prepare();
        player.play();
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
        if (player == null) return;
        for (int i = 0; i < player.getMediaItemCount(); i++) {
            if (!key.equals(player.getMediaItemAt(i).mediaId)) continue;
            if (i == player.getCurrentMediaItemIndex()) close();
            else player.removeMediaItem(i);
            return;
        }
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
        player.removeListener(this);
        player.release();
        player = null;
        changed.run();
    }
}
