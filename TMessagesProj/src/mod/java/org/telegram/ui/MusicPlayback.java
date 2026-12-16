package org.telegram.ui;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.res.AssetFileDescriptor;
import android.media.AudioAttributes;
import android.media.AudioManager;
import android.media.MediaPlayer;
import android.os.Build;

import org.telegram.messenger.ApplicationLoader;
import org.telegram.messenger.forkgram.MusicCatalog.Track;
import org.telegram.messenger.forkgram.MusicStore;

import java.io.FileInputStream;
import java.util.ArrayList;
import java.util.List;

/** Local tracks stay on device. Remote tracks stream without joining the local library. */
final class MusicPlayback {
    private final Context context = ApplicationLoader.applicationContext;
    private final AudioManager audio = (AudioManager) context.getSystemService(Context.AUDIO_SERVICE);
    private final MusicStore store;
    private final Runnable changed, error;
    private final List<Track> queue = new ArrayList<>();
    private final AudioManager.OnAudioFocusChangeListener focus = change -> {
        if (change < 0) pause();
    };
    private final BroadcastReceiver unplugged = new BroadcastReceiver() {
        @Override public void onReceive(Context context, Intent intent) {
            if (AudioManager.ACTION_AUDIO_BECOMING_NOISY.equals(intent.getAction())) pause();
        }
    };
    private MediaPlayer player;
    private int index;
    private boolean prepared, wantPlay, listening;

    MusicPlayback(MusicStore store, Runnable changed, Runnable error) {
        this.store = store;
        this.changed = changed;
        this.error = error;
    }

    Track current() {
        return queue.isEmpty() ? null : queue.get(index);
    }

    boolean playing() {
        return wantPlay;
    }

    int position() {
        return prepared ? player.getCurrentPosition() : 0;
    }

    int duration() {
        return prepared && player.getDuration() > 0 ? player.getDuration() : current().duration;
    }

    void seek(int ms) {
        if (prepared) player.seekTo(ms);
    }

    void select(List<Track> list, int position) {
        if (position < 0 || position >= list.size()) return;
        boolean same = current() != null && current().key.equals(list.get(position).key);
        queue.clear();
        queue.addAll(list);
        index = position;
        if (same) toggle();
        else prepare();
    }

    void skip(int delta) {
        if (queue.isEmpty()) return;
        index = (index + delta + queue.size()) % queue.size();
        prepare();
    }

    void forget(String key) {
        for (int i = 0; i < queue.size(); i++) {
            if (!queue.get(i).key.equals(key)) continue;
            if (i == index) {
                close();
            } else {
                queue.remove(i);
                if (i < index) index--;
            }
            return;
        }
    }

    private void prepare() {
        release();
        Track track = current();
        if (track == null || !store.active()) return;
        try {
            player = new MediaPlayer();
            player.setAudioAttributes(new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build());
            if (track instanceof OnlineMusicSearch.Song song) {
                if (song.stream == null) throw new IllegalArgumentException();
                if (song.source == org.telegram.messenger.forkgram.MusicCatalog.Shelf.AUDIUS) {
                    // Audius routes each request to a signed CDN URL, which can expire.
                    player.setDataSource(song.stream);
                } else {
                    player.setDataSource(context, android.net.Uri.parse(song.stream),
                            java.util.Collections.singletonMap("android-allow-cross-domain-redirect", "0"));
                }
            } else if (track.resource != 0) {
                try (AssetFileDescriptor afd = context.getResources().openRawResourceFd(track.resource)) {
                    player.setDataSource(afd.getFileDescriptor(), afd.getStartOffset(), afd.getLength());
                }
            } else {
                try (FileInputStream in = new FileInputStream(store.audio(track))) {
                    player.setDataSource(in.getFD());
                }
            }
            player.setOnPreparedListener(p -> {
                if (p != player) return;
                prepared = true;
                if (wantPlay) start();
            });
            player.setOnErrorListener((p, what, extra) -> {
                if (p == player) fail();
                return true;
            });
            player.setOnCompletionListener(p -> {
                if (p != player || !wantPlay) return;
                if (index + 1 < queue.size()) skip(1);
                else {
                    pause();
                    seek(0);
                }
            });
            wantPlay = true;
            player.prepareAsync();
            changed.run();
        } catch (Exception e) {
            fail();
        }
    }

    private void start() {
        if (!store.active() || audio == null || audio.requestAudioFocus(focus, AudioManager.STREAM_MUSIC,
                AudioManager.AUDIOFOCUS_GAIN) != AudioManager.AUDIOFOCUS_REQUEST_GRANTED) {
            fail();
            return;
        }
        try {
            if (!listening) {
                IntentFilter filter = new IntentFilter(AudioManager.ACTION_AUDIO_BECOMING_NOISY);
                if (Build.VERSION.SDK_INT >= 33) context.registerReceiver(unplugged, filter, Context.RECEIVER_NOT_EXPORTED);
                else context.registerReceiver(unplugged, filter);
                listening = true;
            }
            player.start();
            wantPlay = true;
            changed.run();
        } catch (RuntimeException e) {
            fail();
        }
    }

    void toggle() {
        if (wantPlay) pause();
        else if (prepared) start();
        else if (player != null) {
            wantPlay = true;
            changed.run();
        }
    }

    void pause() {
        wantPlay = false;
        if (prepared && player.isPlaying()) player.pause();
        abandonFocus();
        changed.run();
    }

    private void abandonFocus() {
        if (listening) {
            context.unregisterReceiver(unplugged);
            listening = false;
        }
        if (audio != null) audio.abandonAudioFocus(focus);
    }

    private void fail() {
        close();
        error.run();
    }

    private void release() {
        wantPlay = prepared = false;
        if (player != null) {
            player.release();
            player = null;
        }
        abandonFocus();
    }

    void close() {
        release();
        queue.clear();
        changed.run();
    }
}
