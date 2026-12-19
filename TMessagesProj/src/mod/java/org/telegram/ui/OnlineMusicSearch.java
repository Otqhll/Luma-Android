package org.telegram.ui;

import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.os.SystemClock;
import android.widget.ImageView;

import org.json.JSONArray;
import org.json.JSONObject;
import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.forkgram.MusicCatalog;
import org.telegram.messenger.forkgram.MusicCatalog.Shelf;
import org.telegram.messenger.forkgram.MusicCatalog.Track;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.lang.ref.WeakReference;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Consumer;
import java.util.function.Function;

import javax.net.ssl.HttpsURLConnection;

/** A user-initiated public catalog query. No Telegram identifiers, device files or disk cache. */
final class OnlineMusicSearch {
    static final class Song extends Track {
        final String page, stream, artwork;
        private Bitmap cover;
        private boolean requested;
        private long retryArtworkAfter;
        private WeakReference<ImageView> target;

        Song(JSONObject entry) {
            super("apple-" + entry.optLong("trackId"), MusicCatalog.clean(entry.optString("trackName")),
                    MusicCatalog.clean(entry.optString("artistName")), 30000, Shelf.APPLE, 0);
            page = MusicLinks.validate(entry.optString("trackViewUrl"), MusicLinks.Purpose.TRACK);
            stream = MusicLinks.validate(entry.optString("previewUrl"), MusicLinks.Purpose.PREVIEW);
            artwork = MusicLinks.validate(entry.optString("artworkUrl100"), MusicLinks.Purpose.COVER);
        }

        Song(JSONObject entry, JSONObject user) {
            super("audius-" + entry.optString("id"), MusicCatalog.clean(entry.optString("title")),
                    MusicCatalog.clean(user.optString("name")), entry.optInt("duration") * 1000, Shelf.AUDIUS, 0);
            stream = MusicLinks.stream(entry.optString("id", ""));
            page = MusicLinks.audiusPage(entry.optString("permalink"));
            artwork = null;
        }
    }

    private final ExecutorService worker = Executors.newFixedThreadPool(3);
    private volatile int generation;

    void clear() {
        generation++;
    }

    void close() {
        clear();
        worker.shutdownNow();
    }

    void soundCloudTitle(MusicLinks.SoundCloud link, Consumer<String> done) {
        request(link.oEmbed(), data -> {
            if (!"rich".equals(data.optString("type")) || !"SoundCloud".equals(data.optString("provider_name"))
                    || !(data.opt("title") instanceof String title)) return null;
            String name = MusicCatalog.clean(title);
            return name.isEmpty() ? null : name;
        }, done);
    }

    void search(Shelf provider, String query, Consumer<List<Track>> done) {
        String url = switch (provider) {
            case AUDIUS -> MusicLinks.audius(query);
            case APPLE -> MusicLinks.search(query);
            default -> null;
        };
        request(url, data -> songs(provider, data), done);
    }

    private <T> void request(String url, Function<JSONObject, T> parse, Consumer<T> done) {
        if (url == null) {
            done.accept(null);
            return;
        }
        int token = ++generation;
        worker.execute(() -> {
            if (token != generation) return;
            try {
                String response = new String(read(url, 1024 * 1024), StandardCharsets.UTF_8);
                T result = parse.apply(new JSONObject(response));
                AndroidUtilities.runOnUIThread(() -> { if (token == generation) done.accept(result); });
            } catch (Exception e) {
                AndroidUtilities.runOnUIThread(() -> { if (token == generation) done.accept(null); });
            }
        });
    }

    private static List<Track> songs(Shelf provider, JSONObject response) {
        boolean full = provider == Shelf.AUDIUS;
        JSONArray entries = response.optJSONArray(full ? "data" : "results");
        if (entries == null) return null;
        ArrayList<Track> results = new ArrayList<>();
        HashSet<String> ids = new HashSet<>();
        for (int i = 0; i < Math.min(25, entries.length()); i++) {
            JSONObject data = entries.optJSONObject(i);
            if (data == null) continue;
            Song song;
            if (full) {
                JSONObject user = data.optJSONObject("user");
                JSONObject access = data.optJSONObject("access");
                if (user == null || data.isNull("id") || !data.optBoolean("is_streamable")
                        || data.optBoolean("is_stream_gated") || data.optBoolean("is_delete")
                        || !data.optBoolean("is_available", true) || data.optBoolean("is_unlisted")
                        || (access != null && !access.optBoolean("stream", true))
                        || data.optLong("duration") <= 0 || data.optLong("duration") > 86400) continue;
                song = new Song(data, user);
                if (song.stream == null) continue;
            } else {
                if (data.optLong("trackId") <= 0 || !"song".equals(data.optString("kind"))) continue;
                song = new Song(data);
                if (song.page == null) continue;
            }
            if (!song.title.isEmpty() && ids.add(song.key)) results.add(song);
        }
        return results;
    }

    void showCover(Song song, ImageView image) {
        if (song.cover != null) {
            image.setImageBitmap(song.cover);
            return;
        }
        if (song.artwork == null || worker.isShutdown()) return;
        song.target = new WeakReference<>(image);
        if (song.requested || SystemClock.elapsedRealtime() < song.retryArtworkAfter) return;
        song.requested = true;
        int token = generation;
        worker.execute(() -> {
            Bitmap decoded = null;
            if (token == generation) {
                try {
                    byte[] data = read(song.artwork, 128 * 1024);
                    BitmapFactory.Options dims = new BitmapFactory.Options();
                    dims.inJustDecodeBounds = true;
                    BitmapFactory.decodeByteArray(data, 0, data.length, dims);
                    if (dims.outWidth > 0 && dims.outHeight > 0 && dims.outWidth <= 256 && dims.outHeight <= 256) {
                        decoded = BitmapFactory.decodeByteArray(data, 0, data.length);
                    }
                } catch (IOException ignored) {
                    // Keep the local music icon if artwork is unavailable.
                }
            }
            Bitmap bitmap = decoded;
            AndroidUtilities.runOnUIThread(() -> {
                song.requested = false;
                if (token != generation) return;
                if (bitmap == null) {
                    // Retry on a subsequent row bind, never by polling or immediate retries.
                    song.retryArtworkAfter = SystemClock.elapsedRealtime() + 10_000L;
                    return;
                }
                song.cover = bitmap;
                ImageView target = song.target == null ? null : song.target.get();
                if (target != null && target.getTag() == song) target.setImageBitmap(bitmap);
            });
        });
    }

    static byte[] readPreview(String url) throws IOException {
        if (MusicLinks.validate(url, MusicLinks.Purpose.PREVIEW) == null) throw new IOException();
        return read(url, 3 * 1024 * 1024);
    }

    private static byte[] read(String url, int limit) throws IOException {
        HttpsURLConnection conn = (HttpsURLConnection) new URL(url).openConnection();
        try {
            conn.setRequestProperty("Accept", "application/json, image/jpeg, */*");
            conn.setRequestProperty("User-Agent", "Luma/1.0 (Android)");
            conn.setInstanceFollowRedirects(false);
            conn.setUseCaches(false);
            conn.setConnectTimeout(7000);
            conn.setReadTimeout(9000);
            if (conn.getResponseCode() != 200 || conn.getContentLength() > limit) throw new IOException();
            try (InputStream in = conn.getInputStream(); ByteArrayOutputStream bytes = new ByteArrayOutputStream()) {
                byte[] buffer = new byte[8192];
                for (int n; (n = in.read(buffer)) != -1;) {
                    if (Thread.currentThread().isInterrupted() || n <= 0 || bytes.size() + n > limit) throw new IOException();
                    bytes.write(buffer, 0, n);
                }
                return bytes.toByteArray();
            }
        } finally {
            conn.disconnect();
        }
    }
}
