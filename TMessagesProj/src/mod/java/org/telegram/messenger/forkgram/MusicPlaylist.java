package org.telegram.messenger.forkgram;

import org.telegram.messenger.forkgram.MusicCatalog.Shelf;
import org.telegram.messenger.forkgram.MusicCatalog.Track;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/** A snapshot of local references in playback order, never audio or remote URLs. */
public final class MusicPlaylist {
    public static final int MAX_NAME = 48;
    public static final int MAX_LISTS = 32;
    public static final int MAX_TRACKS = 512;

    public final long id;
    public final String name;
    private final Set<String> keys;

    MusicPlaylist(long id, String name, List<String> keys) {
        this.id = id;
        this.name = name == null ? "" : name;
        LinkedHashSet<String> copy = new LinkedHashSet<>();
        if (keys != null) {
            for (String key : keys) {
                if (key != null) copy.add(key);
            }
        }
        this.keys = Collections.unmodifiableSet(copy);
    }

    public int remainingCapacity() {
        return Math.max(0, MAX_TRACKS - keys.size());
    }

    /** Never move past a missing track or a track hidden by a filter. */
    public boolean inSavedOrder(List<Track> displayed) {
        if (displayed == null || displayed.size() != keys.size()) return false;
        int index = 0;
        for (String key : keys) {
            Track track = displayed.get(index++);
            if (track == null || !key.equals(track.key)) return false;
        }
        return true;
    }

    /** Set.equals ignores order, but a different order means the confirmation is stale. */
    public boolean sameSnapshot(MusicPlaylist other) {
        return other != null && id == other.id && name.equals(other.name)
                && keys.size() == other.keys.size()
                && new ArrayList<>(keys).equals(new ArrayList<>(other.keys));
    }

    public boolean contains(Track track) {
        return track != null && track.key != null && keys.contains(track.key);
    }

    /** Resolve fresh metadata after an import, deletion or a locale change. */
    public List<Track> resolve(List<Track> library) {
        if (library == null || library.isEmpty() || keys.isEmpty()) return new ArrayList<>();
        Map<String, Track> local = new HashMap<>();
        for (Track track : library) {
            if (isLocal(track) && keys.contains(track.key)) local.put(track.key, track);
        }
        List<Track> result = new ArrayList<>(keys.size());
        for (String key : keys) {
            Track track = local.get(key);
            if (track != null) result.add(track);
        }
        return result;
    }

    static boolean isLocal(Track track) {
        if (track == null || track.key == null) return false;
        return (track.source == Shelf.FILES || track.source == Shelf.BOTS)
                && track.resource == 0 && MusicCatalog.isDigest(track.key);
    }

    public static boolean canSaveQueue(List<Track> tracks) {
        if (tracks == null || tracks.isEmpty() || tracks.size() > MAX_TRACKS) return false;
        for (Track track : tracks) if (!isLocal(track)) return false;
        return true;
    }

    /** Append missing tracks in the saved order, never the temporary sort or search order. */
    public List<Track> queueTail(List<Track> queue, List<Track> saved) {
        if (!canSaveQueue(queue) || !canSaveQueue(saved) || !inSavedOrder(saved)) return Collections.emptyList();
        Set<String> seen = new LinkedHashSet<>();
        for (Track track : queue) seen.add(track.key);
        ArrayList<Track> tail = new ArrayList<>();
        for (Track track : saved) if (seen.add(track.key)) tail.add(track);
        return tail;
    }

    public static String cleanName(String name) {
        if (name == null || name.length() > MAX_NAME) return "";
        StringBuilder text = new StringBuilder();
        int separator = 0;
        for (int i = 0; i < name.length();) {
            int cp = name.codePointAt(i);
            i += Character.charCount(cp);
            int type = Character.getType(cp);
            if (Character.isSpaceChar(cp) || Character.isWhitespace(cp) || cp == 0x2800
                    || cp == 0x115f || cp == 0x1160 || cp == 0x3164 || cp == 0xffa0) {
                if (text.length() != 0) separator = ' ';
            } else if (cp == 0x200c || cp == 0x200d) {
                // Keep joiners inside emoji and shaped words, never as a standalone name.
                if (text.length() != 0 && separator != ' ') separator = cp;
            } else if (cp == 0x034f || (cp >= 0x180b && cp <= 0x180d) || cp == 0x180f
                    || (cp >= 0xfe00 && cp <= 0xfe0f) || (cp >= 0xe0100 && cp <= 0xe01ef)
                    || type == Character.NON_SPACING_MARK
                    || type == Character.COMBINING_SPACING_MARK
                    || type == Character.ENCLOSING_MARK) {
                // A variation selector or combining mark without a base would create a blank row.
                if (text.length() != 0 && separator == 0) text.appendCodePoint(cp);
            } else if (!Character.isISOControl(cp) && type != Character.FORMAT && type != Character.SURROGATE) {
                if (separator != 0) text.appendCodePoint(separator);
                separator = 0;
                text.appendCodePoint(cp);
            }
        }
        String normalized = Normalizer.normalize(text, Normalizer.Form.NFC);
        return normalized.length() <= MAX_NAME ? normalized : "";
    }

    static String nameKey(String name) {
        return cleanName(name).toLowerCase(Locale.ROOT);
    }

    public static boolean nameInUse(List<MusicPlaylist> playlists, String name, long exceptId) {
        if (playlists == null) return false;
        String key = nameKey(name);
        if (key.isEmpty()) return false;
        for (MusicPlaylist playlist : playlists) {
            if (playlist != null && playlist.id != exceptId && key.equals(nameKey(playlist.name))) return true;
        }
        return false;
    }

    public static MusicPlaylist find(List<MusicPlaylist> playlists, long id) {
        if (playlists == null) return null;
        for (MusicPlaylist playlist : playlists) if (playlist != null && playlist.id == id) return playlist;
        return null;
    }
}
