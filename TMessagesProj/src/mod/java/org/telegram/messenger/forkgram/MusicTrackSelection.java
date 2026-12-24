package org.telegram.messenger.forkgram;

import org.telegram.messenger.forkgram.MusicCatalog.Shelf;
import org.telegram.messenger.forkgram.MusicCatalog.Track;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** An in-memory draft for one local library snapshot. Filters never alter the selection. */
public final class MusicTrackSelection {
    public enum Change { ADDED, REMOVED, LIMIT, UNAVAILABLE }

    private final Map<String, Track> local = new HashMap<>();
    private final List<Track> rows = new ArrayList<>();
    private final LinkedHashMap<Track, Integer> selected = new LinkedHashMap<>();

    private final int limit;

    public MusicTrackSelection(List<Track> catalog) {
        this(catalog, null);
    }

    public MusicTrackSelection(List<Track> catalog, MusicPlaylist destination) {
        limit = destination == null ? MusicPlaylist.MAX_TRACKS : Math.max(0, destination.remainingCapacity());
        if (catalog != null) {
            for (Track track : catalog) {
                if (!MusicPlaylist.isLocal(track) || local.containsKey(track.key)) continue;
                if (destination != null && destination.contains(track)) continue;
                local.put(track.key, track);
                rows.add(track);
            }
        }
    }

    public List<Track> matches(String query) {
        return MusicCatalog.searchLocal(rows, Collections.emptySet(), Shelf.ALL, query).tracks();
    }

    public int limit() {
        return limit;
    }

    public boolean hasCandidates() {
        return !rows.isEmpty();
    }

    public int count() {
        return selected.size();
    }

    /** One-based badge number, or zero when not selected. */
    public int number(Track track) {
        Integer position = selected.get(track);
        return position == null ? 0 : position;
    }

    public Change toggle(Track track) {
        if (track == null || local.get(track.key) != track) return Change.UNAVAILABLE;
        if (selected.remove(track) != null) {
            int order = 0;
            for (Map.Entry<Track, Integer> entry : selected.entrySet()) entry.setValue(++order);
            return Change.REMOVED;
        }
        if (selected.size() >= limit) return Change.LIMIT;
        selected.put(track, selected.size() + 1);
        return Change.ADDED;
    }

    public List<Track> snapshot() {
        return new ArrayList<>(selected.keySet());
    }
}
