package org.telegram.messenger.forkgram;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.text.Collator;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.function.IntFunction;

/** No paths, account identifiers or Telegram objects in the presentation model. */
public final class MusicCatalog {
    public enum Shelf { ALL, LIKED, FILES, BOTS, FOCUS, ENERGY, AUDIUS, APPLE }
    public static final long MAX_TRACK = 64L * 1024 * 1024;
    public static final long MAX_LIBRARY = 512L * 1024 * 1024;

    public static class Track {
        public final String key, title, artist;
        public final int duration, resource;
        public final Shelf source;
        private final String keywords;

        public Track(String key, String title, String artist, int duration, Shelf source, int resource) {
            this.key = key;
            this.title = title;
            this.artist = artist;
            this.duration = duration;
            this.source = source;
            this.resource = resource;
            keywords = normalize(title + " " + artist);
        }
    }

    private static String normalize(String text) {
        return text.toLowerCase(Locale.ROOT).replace('ё', 'е').trim();
    }

    private static String[] queryWords(String query) {
        return normalize(query).split("[\\s–—-]+");
    }

    private static boolean matches(Track track, String[] words) {
        for (String word : words) {
            if (!track.keywords.contains(word)) return false;
        }
        return true;
    }

    /** Keep the original playback indices, including when the queue is shuffled. */
    public static List<Integer> queuePositions(List<Track> queue, String query) {
        String[] words = queryWords(query);
        ArrayList<Integer> positions = new ArrayList<>();
        for (int i = 0; i < queue.size(); i++) {
            if (matches(queue.get(i), words)) positions.add(i);
        }
        return positions;
    }

    public static List<Track> filter(List<Track> tracks, Set<String> likes, Shelf shelf, String query) {
        String[] words = queryWords(query);
        ArrayList<Track> result = new ArrayList<>();
        for (Track track : tracks) {
            if (shelf == Shelf.LIKED ? !likes.contains(track.key) : shelf != Shelf.ALL && track.source != shelf) continue;
            if (matches(track, words)) result.add(track);
        }
        return result;
    }

    public enum Sort { ORIGINAL, TITLE, ARTIST, LONGEST, SHORTEST }

    /** Sort a filtered copy only. The library and the playing queue have their own order. */
    public static void sort(List<Track> tracks, Sort order) {
        if (order == Sort.ORIGINAL || tracks.size() < 2) return;
        if (order == Sort.LONGEST || order == Sort.SHORTEST) {
            tracks.sort((a, b) -> {
                if (a.duration <= 0 || b.duration <= 0) return Boolean.compare(a.duration <= 0, b.duration <= 0);
                return order == Sort.LONGEST ? Integer.compare(b.duration, a.duration) : Integer.compare(a.duration, b.duration);
            });
        } else {
            Collator collator = Collator.getInstance();
            collator.setStrength(Collator.SECONDARY);
            tracks.sort((a, b) -> {
                String left = order == Sort.ARTIST ? a.artist : a.title;
                String right = order == Sort.ARTIST ? b.artist : b.title;
                if (left.isEmpty() || right.isEmpty()) return Boolean.compare(left.isEmpty(), right.isEmpty());
                return collator.compare(left, right);
            });
        }
    }

    /** Reuse the prepared playlist only if the visible results still have the same order. */
    public static boolean matchesQueue(List<Track> tracks, int count, IntFunction<String> keyAt) {
        if (count != tracks.size()) return false;
        for (int i = 0; i < count; i++) {
            if (!tracks.get(i).key.equals(keyAt.apply(i))) return false;
        }
        return true;
    }

    public static String clean(String text) {
        if (text == null) return "";
        StringBuilder result = new StringBuilder();
        for (int i = 0; i < text.length() && result.length() < 120;) {
            int c = text.codePointAt(i);
            i += Character.charCount(c);
            if (Character.isISOControl(c) || Character.getType(c) == Character.FORMAT) continue;
            result.appendCodePoint(c);
        }
        return result.toString().trim();
    }

    static boolean isDigest(String key) {
        return key != null && key.matches("[0-9a-f]{64}");
    }

    // Enforce the bound on bytes actually read. A document provider need not report an accurate size.
    static String copy(InputStream in, OutputStream out, long remaining) throws IOException {
        MessageDigest hash;
        try {
            hash = MessageDigest.getInstance("SHA-256");
        } catch (NoSuchAlgorithmException e) {
            throw new AssertionError(e);
        }
        byte[] buffer = new byte[32768];
        long total = 0;
        for (int n; (n = in.read(buffer)) != -1;) {
            total += n;
            if (n == 0 || total > MAX_TRACK || total > remaining) throw new IOException();
            hash.update(buffer, 0, n);
            out.write(buffer, 0, n);
        }
        if (total == 0) throw new IOException();
        StringBuilder digest = new StringBuilder(64);
        for (byte b : hash.digest()) {
            digest.append(Character.forDigit((b & 255) >> 4, 16)).append(Character.forDigit(b & 15, 16));
        }
        return digest.toString();
    }

    private MusicCatalog() {}
}
