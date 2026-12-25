package org.telegram.messenger.forkgram;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.text.Collator;
import java.text.Normalizer;
import java.util.AbstractList;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.RandomAccess;
import java.util.Set;
import java.util.function.IntFunction;
import java.util.regex.Pattern;

/** No paths, account identifiers or Telegram objects in the presentation model. */
public final class MusicCatalog {
    public enum Shelf { ALL, LIKED, FILES, BOTS }
    public static final long MAX_TRACK = 64L * 1024 * 1024;
    public static final long MAX_LIBRARY = 512L * 1024 * 1024;
    private static final Pattern LOCAL_DIGEST = Pattern.compile("[0-9a-f]{64}");
    private static final Pattern QUERY_SEPARATOR = Pattern.compile("[\\s–—-]+");
    private static final Pattern LATIN_ACCENTS = Pattern.compile("(?<=[a-z])\\p{M}+");
    private static final String EN_KEYS = "`qwertyuiop[]asdfghjkl;'zxcvbnm,.";
    private static final String RU_KEYS = "ёйцукенгшщзхъфывапролджэячсмитьбю";

    public static class Track {
        public final String key, title, artist;
        public final int duration, resource;
        public final Shelf source;
        private final String keywords, folded;

        public Track(String key, String title, String artist, int duration, Shelf source, int resource) {
            this.key = key;
            this.title = title == null ? "" : title;
            this.artist = artist == null ? "" : artist;
            this.duration = duration;
            this.source = source;
            this.resource = resource;
            keywords = normalize(this.title + " " + this.artist);
            // Local metadata is indexed once.
            folded = foldAccents(keywords);
        }
    }

    private static String normalize(String text) {
        return text == null ? "" : text.toLowerCase(Locale.ROOT).replace('ё', 'е').trim();
    }

    private static String[] queryWords(String query) {
        String normalized = normalize(query);
        if (normalized.isEmpty()) return new String[0];
        String[] raw = QUERY_SEPARATOR.split(normalized);
        int count = 0;
        for (String w : raw) {
            if (!w.isEmpty()) count++;
        }
        if (count == raw.length) return raw;
        String[] words = new String[count];
        int index = 0;
        for (String w : raw) {
            if (!w.isEmpty()) words[index++] = w;
        }
        return words;
    }

    private static boolean matches(Track track, String[] words) {
        return matches(track.keywords, words);
    }

    private static boolean matches(String keywords, String[] words) {
        for (String word : words) {
            if (!keywords.contains(word)) return false;
        }
        return true;
    }

    /** A read-only view of the original playback indices, including when the queue is shuffled. */
    public static List<Integer> queuePositions(List<Track> queue, String query) {
        if (queue == null || queue.isEmpty()) return new QueuePositions(null, 0);
        int count = queue.size();
        String[] words = queryWords(query);
        if (words.length == 0) {
            return new QueuePositions(null, count);
        }
        List<Integer> direct = queuePositions(queue, words, false);
        if (!direct.isEmpty() || query == null || query.length() < 2 || query.length() > 96) return direct;
        return queuePositions(queue, queryWords(foldAccents(normalize(query))), true);
    }

    private static List<Integer> queuePositions(List<Track> queue, String[] words, boolean folded) {
        int count = queue.size();
        int[] offsets = null;
        int found = 0, index = 0;
        for (Track track : queue) {
            if (track != null && ((!folded && matches(track, words)) || (folded && matches(track.folded, words)))) {
                if (offsets == null && index != found) {
                    // Consecutive hits at the start do not need to store their indices.
                    offsets = new int[Math.min(count, Math.max(16, found + 1))];
                    for (int i = 0; i < found; i++) offsets[i] = i;
                }
                if (offsets != null) {
                    if (found == offsets.length) {
                        int extra = Math.min(count - found, Math.max(1, found / 2));
                        offsets = Arrays.copyOf(offsets, found + extra);
                    }
                    offsets[found] = index;
                }
                found++;
            }
            index++;
        }
        return new QueuePositions(offsets, found);
    }

    private static final class QueuePositions extends AbstractList<Integer> implements RandomAccess {
        private final int[] offsets;
        private final int size;

        QueuePositions(int[] offsets, int size) {
            this.offsets = offsets;
            this.size = size;
        }

        int indexAt(int index) {
            return offsets == null ? index : offsets[index];
        }

        @Override public Integer get(int index) {
            if (index < 0 || index >= size) throw new IndexOutOfBoundsException();
            return indexAt(index);
        }

        @Override public int size() {
            return size;
        }
    }

    private static boolean onShelf(Track track, Set<String> likes, Shelf shelf) {
        if (track == null || shelf == null) return false;
        if (shelf == Shelf.LIKED) return likes != null && track.key != null && likes.contains(track.key);
        return shelf == Shelf.ALL || track.source == shelf;
    }

    public static List<Track> filter(List<Track> tracks, Set<String> likes, Shelf shelf, String query) {
        if (tracks == null || tracks.isEmpty()) return new ArrayList<>();
        String[] words = queryWords(query);
        ArrayList<Track> result = new ArrayList<>();
        for (Track track : tracks) {
            if (!onShelf(track, likes, shelf)) continue;
            if (matches(track, words)) result.add(track);
        }
        return result;
    }

    public enum Match { DIRECT, ACCENTS, KEYBOARD }
    public record LocalResults(List<Track> tracks, Match match, String correctedQuery) {}

    /** Only the local library uses alternatives. Exact results are never reordered or widened. */
    public static LocalResults searchLocal(List<Track> tracks, Set<String> likes, Shelf shelf, String query) {
        if (tracks == null || tracks.isEmpty()) {
            return new LocalResults(new ArrayList<>(), Match.DIRECT, null);
        }
        List<Track> direct = filter(tracks, likes, shelf, query);
        if (!direct.isEmpty() || query == null || query.length() < 2 || query.length() > 96) {
            return new LocalResults(direct, Match.DIRECT, null);
        }
        String raw = query.trim().toLowerCase(Locale.ROOT);
        String[] plain = queryWords(foldAccents(raw));
        String corrected = otherKeyboard(raw);
        String[] other = corrected == null ? null : queryWords(corrected);
        List<Track> accentHits = new ArrayList<>(), keyboardHits = new ArrayList<>();
        for (Track track : tracks) {
            if (!onShelf(track, likes, shelf)) continue;
            if (matches(track.folded, plain)) accentHits.add(track);
            else if (accentHits.isEmpty() && other != null && matches(track.folded, other)) keyboardHits.add(track);
        }
        if (!accentHits.isEmpty()) return new LocalResults(accentHits, Match.ACCENTS, null);
        if (!keyboardHits.isEmpty()) return new LocalResults(keyboardHits, Match.KEYBOARD, corrected);
        return new LocalResults(direct, Match.DIRECT, null);
    }

    private static String foldAccents(String value) {
        // No Unicode normalization or regex allocation for plain EN/RU.
        for (int i = 0; i < value.length(); i++) {
            char c = value.charAt(i);
            if (c < 128 || (c >= 'а' && c <= 'я')) continue;
            // Keep marks on non-Latin bases; Cyrillic й must not turn into и.
            String decomposed = Normalizer.normalize(value, Normalizer.Form.NFD);
            String plain = LATIN_ACCENTS.matcher(decomposed).replaceAll("");
            String folded = Normalizer.normalize(plain, Normalizer.Form.NFC).replace('ё', 'е');
            return value.equals(folded) ? value : folded;
        }
        return value;
    }

    private static String otherKeyboard(String raw) {
        StringBuilder text = new StringBuilder(raw.length());
        boolean latin = false, russian = false;
        int letters = 0;
        for (int i = 0; i < raw.length(); i++) {
            char c = raw.charAt(i);
            int index;
            if ((index = EN_KEYS.indexOf(c)) >= 0) {
                if (russian) return null;
                latin = true;
                if (c >= 'a' && c <= 'z') letters++;
                text.append(RU_KEYS.charAt(index));
            } else if ((index = RU_KEYS.indexOf(c)) >= 0) {
                if (latin) return null;
                russian = true;
                letters++;
                text.append(EN_KEYS.charAt(index));
            } else if (c == ' ' || c == '-' || c == '–' || c == '—' || (c >= '0' && c <= '9')) {
                text.append(c);
            } else {
                return null;
            }
        }
        return letters >= 3 ? text.toString() : null;
    }

    /** Restore the visible track by playback key after an edit, or keep the nearest surviving row. */
    public static int restoreQueuePosition(List<Track> queue, List<Integer> positions,
                                           String anchorKey, int previousPosition) {
        if (positions == null || positions.isEmpty()) return -1;
        if (anchorKey != null && queue != null) {
            for (int i = 0; i < positions.size(); i++) {
                int index;
                if (positions instanceof QueuePositions fast) {
                    index = fast.indexAt(i);
                } else {
                    Integer boxed = positions.get(i);
                    if (boxed == null) continue;
                    index = boxed;
                }
                if (index >= 0 && index < queue.size()) {
                    Track track = queue.get(index);
                    if (track != null && anchorKey.equals(track.key)) return i;
                }
            }
        }
        return Math.max(0, Math.min(previousPosition, positions.size() - 1));
    }

    public enum Sort { ORIGINAL, TITLE, ARTIST, LONGEST, SHORTEST }

    /** Sort a filtered copy only. The library and the playing queue have their own order. */
    public static void sort(List<Track> tracks, Sort order) {
        if (tracks == null || order == null || order == Sort.ORIGINAL || tracks.size() < 2) return;
        if (order == Sort.LONGEST || order == Sort.SHORTEST) {
            tracks.sort((a, b) -> {
                if (a == null || b == null) return Boolean.compare(a == null, b == null);
                if (a.duration <= 0 || b.duration <= 0) return Boolean.compare(a.duration <= 0, b.duration <= 0);
                return order == Sort.LONGEST ? Integer.compare(b.duration, a.duration) : Integer.compare(a.duration, b.duration);
            });
        } else {
            Collator collator = Collator.getInstance();
            collator.setStrength(Collator.SECONDARY);
            tracks.sort((a, b) -> {
                if (a == null || b == null) return Boolean.compare(a == null, b == null);
                String left = order == Sort.ARTIST ? a.artist : a.title;
                String right = order == Sort.ARTIST ? b.artist : b.title;
                if (left.isEmpty() || right.isEmpty()) return Boolean.compare(left.isEmpty(), right.isEmpty());
                return collator.compare(left, right);
            });
        }
    }

    /** Reuse the prepared playlist only if the visible results still have the same order. */
    public static boolean matchesQueue(List<Track> tracks, int count, IntFunction<String> keyAt) {
        if (tracks == null || keyAt == null || count != tracks.size()) return false;
        for (int i = 0; i < count; i++) {
            Track track = tracks.get(i);
            if (track == null || track.key == null || !track.key.equals(keyAt.apply(i))) return false;
        }
        return true;
    }

    public static String clean(String text) {
        if (text == null) return "";
        StringBuilder result = new StringBuilder();
        for (int i = 0; i < text.length();) {
            int c = text.codePointAt(i);
            int charCount = Character.charCount(c);
            i += charCount;
            if (Character.isISOControl(c) || Character.getType(c) == Character.FORMAT
                    || Character.getType(c) == Character.SURROGATE) {
                continue;
            }
            if (result.length() == 0 && c <= ' ') continue;
            if (result.length() + charCount > 120) break;
            result.appendCodePoint(c);
        }
        return result.toString().trim();
    }

    static boolean isDigest(String key) {
        return key != null && LOCAL_DIGEST.matcher(key).matches();
    }

    // Enforce the bound on bytes actually read. A document provider need not report an accurate size.
    static String copy(InputStream in, OutputStream out, long remaining) throws IOException {
        return fingerprint(in, out, remaining, false).key();
    }

    record Fingerprint(String key, boolean writtenFully) {}

    /** Classify duplicates without writing beyond the storage cap; still cap total bytes read. */
    static Fingerprint fingerprint(InputStream in, OutputStream out, long remaining, boolean allowPartial) throws IOException {
        remaining = Math.max(0, remaining);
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
            if (n == 0 || total > MAX_TRACK || (!allowPartial && total > remaining)) throw new IOException();
            hash.update(buffer, 0, n);
            int toWrite = (int) Math.min(n, Math.max(0, remaining - (total - n)));
            if (toWrite > 0) out.write(buffer, 0, toWrite);
        }
        if (total == 0) throw new IOException();
        StringBuilder digest = new StringBuilder(64);
        for (byte b : hash.digest()) {
            digest.append(Character.forDigit((b & 255) >> 4, 16)).append(Character.forDigit(b & 15, 16));
        }
        return new Fingerprint(digest.toString(), total <= remaining);
    }

    private MusicCatalog() {}
}
