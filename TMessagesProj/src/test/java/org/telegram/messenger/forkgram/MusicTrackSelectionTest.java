package org.telegram.messenger.forkgram;

import static org.junit.Assert.*;
import static org.telegram.messenger.forkgram.MusicTrackSelection.Change.*;

import org.junit.Test;
import org.telegram.messenger.forkgram.MusicCatalog.Shelf;
import org.telegram.messenger.forkgram.MusicCatalog.Track;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Random;

public class MusicTrackSelectionTest {
    private static Track song(int id) {
        return new Track(String.format(Locale.ROOT, "%064x", id), "Ёжик", "Город — " + id, 12000,
                id % 2 == 0 ? Shelf.FILES : Shelf.BOTS, 0);
    }

    @Test public void searchKeepsPickOrderAndEqualTitlesDistinct() {
        Track a = song(1), b = song(2), c = new Track(String.format(Locale.ROOT, "%064x", 3), "Train", "Street", 100, Shelf.FILES, 0);
        MusicTrackSelection picks = new MusicTrackSelection(List.of(a, b, c));
        assertEquals(0, picks.count());
        assertEquals(ADDED, picks.toggle(c));
        assertEquals(List.of(a, b), picks.matches("ЕЖИК город"));
        assertEquals(ADDED, picks.toggle(b));
        assertEquals(Collections.emptyList(), picks.matches("Not here"));
        assertEquals(ADDED, picks.toggle(a));
        assertEquals(List.of(c, b, a), picks.snapshot());
        assertEquals(REMOVED, picks.toggle(b));
        assertEquals(0, picks.number(b));
        assertEquals(2, picks.number(a));
        assertEquals(ADDED, picks.toggle(b));
        assertEquals(List.of(c, a, b), picks.snapshot());
        assertEquals(3, picks.number(b));
    }

    @Test public void pickerUsesLocalAccentFallbackWhilePreservingPendingSelection() {
        Track accent = new Track(song(1).key, "Beyoncé", "", 0, Shelf.FILES, 0);
        MusicTrackSelection picks = new MusicTrackSelection(List.of(accent));
        assertEquals(List.of(accent), picks.matches("Beyonce"));
        assertEquals(ADDED, picks.toggle(accent));
        assertEquals(List.of(accent), picks.snapshot());
    }

    @Test public void rejectsUnknownRowsDuplicatesAndInvalidKeys() {
        Track local = song(1), copy = song(1), badRes = new Track(local.key, "Res", "", 0, Shelf.FILES, 2);
        Track invalid = new Track("not-local", "Invalid", "", 0, Shelf.FILES, 0);
        MusicTrackSelection picks = new MusicTrackSelection(Arrays.asList(null, badRes, local, copy, invalid));
        assertEquals(List.of(local), picks.matches(""));
        for (Track unknown : Arrays.asList(null, copy, badRes, invalid, song(2))) {
            assertEquals(UNAVAILABLE, picks.toggle(unknown));
        }
        assertEquals(ADDED, picks.toggle(local));
        assertEquals(UNAVAILABLE, picks.toggle(copy));
        assertEquals(List.of(local), picks.snapshot());
    }

    @Test public void returnedAndInputListsAreIndependent() {
        Track a = song(1), b = song(2);
        List<Track> catalog = new ArrayList<>(List.of(a, b));
        MusicTrackSelection picks = new MusicTrackSelection(catalog);
        catalog.clear();
        picks.matches("").clear();
        assertEquals(ADDED, picks.toggle(b));
        List<Track> first = picks.snapshot();
        assertEquals(ADDED, picks.toggle(a));
        assertEquals(List.of(b), first);
        first.clear();
        assertEquals(List.of(a, b), picks.matches(""));
        assertEquals(List.of(b, a), picks.snapshot());
    }

    @Test public void atCapacityRemovalAndReinsertionStillWork() {
        int max = MusicPlaylist.MAX_TRACKS;
        ArrayList<Track> all = new ArrayList<>();
        for (int i = 0; i <= max; i++) all.add(song(i));
        MusicTrackSelection picks = new MusicTrackSelection(all);
        for (int i = 0; i < max; i++) assertEquals(ADDED, picks.toggle(all.get(i)));
        assertEquals(LIMIT, picks.toggle(all.get(max)));
        assertEquals(all.subList(0, max), picks.snapshot());
        assertEquals(REMOVED, picks.toggle(all.get(0)));
        assertEquals(ADDED, picks.toggle(all.get(max)));
        assertEquals(all.subList(1, max + 1), picks.snapshot());
        for (int i = 1; i <= max; i++) assertEquals(i, picks.number(all.get(i)));
    }

    @Test public void selectionSurvivesLongMixedFilteringAndEdits() {
        Random random = new Random(2317);
        ArrayList<Track> all = new ArrayList<>();
        for (int i = 0; i < 80; i++) all.add(song(i));
        MusicTrackSelection picks = new MusicTrackSelection(all);
        ArrayList<Track> expected = new ArrayList<>();
        for (int i = 0; i < 1200; i++) {
            List<Track> shown = picks.matches(i % 3 == 0 ? "Город " + random.nextInt(8) : "");
            Track track = shown.get(random.nextInt(shown.size()));
            if (expected.remove(track)) assertEquals(REMOVED, picks.toggle(track));
            else {
                expected.add(track);
                assertEquals(ADDED, picks.toggle(track));
            }
            assertEquals(expected, picks.snapshot());
            assertEquals(expected.size(), picks.count());
            for (Track item : all) assertEquals(expected.indexOf(item) + 1, picks.number(item));
        }
    }

    @Test public void choosingForExistingListOnlyOffersMissingLocalKeys() {
        Track a = song(1), b = song(2), c = song(3);
        MusicPlaylist list = new MusicPlaylist(17, "Test", List.of(c.key, a.key));
        MusicTrackSelection picks = new MusicTrackSelection(List.of(a, b, c, song(2)), list);
        assertEquals(MusicPlaylist.MAX_TRACKS - 2, picks.limit());
        assertTrue(picks.hasCandidates());
        assertEquals(List.of(b), picks.matches(""));
        assertEquals(UNAVAILABLE, picks.toggle(a));
        assertEquals(ADDED, picks.toggle(b));
        assertEquals(List.of(b), picks.snapshot());
        assertEquals(List.of(c, a), list.resolve(List.of(a, b, c)));
        assertFalse(new MusicTrackSelection(List.of(a, c), list).hasCandidates());
    }

    @Test public void existingPlaylistReservesSlotsForKeysAbsentFromCatalog() {
        Track a = song(1), b = song(2);
        List<String> keys = new ArrayList<>();
        for (int i = 0; i < MusicPlaylist.MAX_TRACKS - 1; i++) keys.add(song(i + 10).key);
        MusicTrackSelection picks = new MusicTrackSelection(List.of(a, b), new MusicPlaylist(1, "Last", keys));
        assertEquals(1, picks.limit());
        assertEquals(ADDED, picks.toggle(a));
        assertEquals(LIMIT, picks.toggle(b));
        assertEquals(REMOVED, picks.toggle(a));
        assertEquals(ADDED, picks.toggle(b));
        assertEquals(List.of(b), picks.snapshot());
        keys.add(a.key);
        MusicTrackSelection full = new MusicTrackSelection(List.of(a, b), new MusicPlaylist(1, "Full", keys));
        assertEquals(0, full.limit());
        assertEquals(LIMIT, full.toggle(b));
        assertTrue(full.snapshot().isEmpty());
    }

    @Test public void nullCatalogAndNullKeyTracksAreHandledSafely() {
        MusicTrackSelection empty = new MusicTrackSelection(null);
        assertFalse(empty.hasCandidates());
        assertEquals(0, empty.count());
        assertEquals(MusicPlaylist.MAX_TRACKS, empty.limit());
        assertTrue(empty.matches(null).isEmpty());
        assertEquals(UNAVAILABLE, empty.toggle(song(1)));
        assertEquals(0, empty.number(null));

        Track nullKey = new Track(null, "No Key", "Artist", 100, Shelf.FILES, 0);
        MusicTrackSelection withNullKey = new MusicTrackSelection(Arrays.asList(null, nullKey));
        assertFalse(withNullKey.hasCandidates());
        assertEquals(UNAVAILABLE, withNullKey.toggle(nullKey));
    }
}
