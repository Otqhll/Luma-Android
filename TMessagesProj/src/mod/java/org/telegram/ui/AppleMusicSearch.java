package org.telegram.ui;

import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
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
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Consumer;

import javax.net.ssl.HttpsURLConnection;

/** A user-initiated public catalog query. No Telegram identifiers, device files or disk cache. */
final class AppleMusicSearch {
    static final class Song extends Track {
        final String page, preview, artwork;
        private Bitmap cover;
        private boolean requested;

        Song(JSONObject entry) {
            super("apple-" + entry.optLong("trackId"), MusicCatalog.clean(entry.optString("trackName")),
                    MusicCatalog.clean(entry.optString("artistName")), 30000, Shelf.APPLE, 0);
            page = MusicLinks.validate(entry.optString("trackViewUrl"), MusicLinks.Purpose.TRACK);
            preview = MusicLinks.validate(entry.optString("previewUrl"), MusicLinks.Purpose.PREVIEW);
            artwork = MusicLinks.validate(entry.optString("artworkUrl100"), MusicLinks.Purpose.COVER);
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

    void search(String query, Consumer<List<Track>> done) {
        String url = MusicLinks.search(query);
        if (url == null) return;
        int token = ++generation;
        worker.execute(() -> {
            if (token != generation) return;
            try {
                String response = new String(read(url, 512 * 1024), StandardCharsets.UTF_8);
                JSONArray entries = new JSONObject(response).getJSONArray("results");
                ArrayList<Track> results = new ArrayList<>();
                HashSet<String> ids = new HashSet<>();
                for (int i = 0; i < Math.min(20, entries.length()); i++) {
                    JSONObject data = entries.optJSONObject(i);
                    if (data == null || data.optLong("trackId") <= 0 || !"song".equals(data.optString("kind"))) continue;
                    Song song = new Song(data);
                    if (song.page != null && !song.title.isEmpty() && ids.add(song.key)) results.add(song);
                }
                AndroidUtilities.runOnUIThread(() -> { if (token == generation) done.accept(results); });
            } catch (Exception e) {
                AndroidUtilities.runOnUIThread(() -> { if (token == generation) done.accept(null); });
            }
        });
    }

    void showCover(Song song, ImageView image, Runnable changed) {
        if (song.cover != null) image.setImageBitmap(song.cover);
        if (song.requested || song.artwork == null || worker.isShutdown()) return;
        song.requested = true;
        int token = generation;
        worker.execute(() -> {
            if (token != generation) return;
            try {
                byte[] data = read(song.artwork, 128 * 1024);
                BitmapFactory.Options dims = new BitmapFactory.Options();
                dims.inJustDecodeBounds = true;
                BitmapFactory.decodeByteArray(data, 0, data.length, dims);
                if (dims.outWidth <= 0 || dims.outHeight <= 0 || dims.outWidth > 256 || dims.outHeight > 256) return;
                Bitmap bitmap = BitmapFactory.decodeByteArray(data, 0, data.length);
                AndroidUtilities.runOnUIThread(() -> {
                    if (token != generation || bitmap == null) return;
                    song.cover = bitmap;
                    changed.run();
                });
            } catch (IOException ignored) {
                // Keep the local music icon if artwork is unavailable.
            }
        });
    }

    private static byte[] read(String url, int limit) throws IOException {
        HttpsURLConnection conn = (HttpsURLConnection) new URL(url).openConnection();
        try {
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
