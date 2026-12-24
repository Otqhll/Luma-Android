package org.telegram.messenger.forkgram;

import static org.junit.Assert.*;

import org.junit.Test;
import org.telegram.messenger.forkgram.MusicCatalog.Shelf;
import org.telegram.messenger.forkgram.MusicCatalog.Track;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

public class MusicPlaylistTest {
    private static Track track(String key, Shelf shelf, int resource) {
        return new Track(key, key, "Artist", 12000, shelf, resource);
    }

    private final Track tram = track("c".repeat(64), Shelf.FILES, 0);
    private final Track neon = track("d".repeat(64), Shelf.BOTS, 0);
    private final Track local = track("a".repeat(64), Shelf.FILES, 0);
    private final Track bot = track("b".repeat(64), Shelf.BOTS, 0);

    @Test public void orderedSnapshotIsIndependentOfLibraryAndInputLists() {
        ArrayList<String> original = new ArrayList<>(List.of(bot.key, local.key, neon.key, bot.key));
        MusicPlaylist playlist = new MusicPlaylist(7, "Drive", original);
        original.clear();
        List<Track> library = List.of(neon, local, tram, bot);
        assertEquals(List.of(bot, local, neon), playlist.resolve(library));
        assertTrue(playlist.contains(local));
        assertFalse(playlist.contains(tram));
        assertEquals(List.of(neon, local, tram, bot), library);
    }

    @Test public void remainingCapacityCountsUnresolvedKeysButNotDuplicates() {
        MusicPlaylist playlist = new MusicPlaylist(7, "Drive", List.of(bot.key, local.key, neon.key, bot.key));
        assertEquals(List.of(bot), playlist.resolve(List.of(bot)));
        assertEquals(MusicPlaylist.MAX_TRACKS - 3, playlist.remainingCapacity());
        assertEquals(MusicPlaylist.MAX_TRACKS, new MusicPlaylist(8, "Empty", List.of()).remainingCapacity());
    }

    @Test public void movingRequiresTheEntireSavedOrderAndAcceptsFreshObjects() {
        MusicPlaylist list = new MusicPlaylist(7, "Drive", List.of(bot.key, local.key, neon.key));
        assertTrue(list.inSavedOrder(List.of(bot, track(local.key, Shelf.FILES, 0), neon)));
        assertFalse(list.inSavedOrder(List.of(bot, neon)));
        assertFalse(list.inSavedOrder(List.of(local, bot, neon)));
        assertFalse(list.inSavedOrder(List.of(bot, local, tram)));
        assertFalse(list.inSavedOrder(List.of(bot, local, neon, tram)));
    }

    @Test public void confirmationsMatchTheExactPlaylistNameIdAndSavedOrder() {
        List<String> keys = List.of(bot.key, local.key, neon.key);
        MusicPlaylist original = new MusicPlaylist(7, "Drive", keys);
        assertTrue(original.sameSnapshot(new MusicPlaylist(7, "Drive", keys)));
        assertFalse(original.sameSnapshot(new MusicPlaylist(8, "Drive", keys)));
        assertFalse(original.sameSnapshot(new MusicPlaylist(7, "drive", keys)));
        assertFalse(original.sameSnapshot(new MusicPlaylist(7, "Drive", List.of(local.key, bot.key, neon.key))));
        assertFalse(original.sameSnapshot(new MusicPlaylist(7, "Drive", List.of(bot.key, local.key))));
        assertFalse(original.sameSnapshot(null));
    }

    @Test public void missingTracksAreSkippedAndFreshMetadataIsUsed() {
        MusicPlaylist playlist = new MusicPlaylist(3, "Mix", List.of(tram.key, bot.key, local.key));
        Track updated = new Track(local.key, "New title", "Artist", 12000, Shelf.FILES, 0);
        List<Track> first = playlist.resolve(List.of(updated, tram));
        assertEquals(List.of(tram, updated), first);
        first.clear();
        assertEquals(List.of(tram, bot, updated), playlist.resolve(List.of(bot, updated, tram)));
    }

    @Test public void nonLocalAndPackagedResourceTracksAreRejected() {
        Track withRes = track(local.key, Shelf.FILES, 10);
        Track badKey = track("tram", Shelf.FILES, 0);
        assertFalse(MusicPlaylist.canSaveQueue(List.of(neon, withRes)));
        assertFalse(MusicPlaylist.canSaveQueue(List.of(local, badKey)));
        MusicPlaylist playlist = new MusicPlaylist(1, "Mix", List.of("tram", local.key));
        assertTrue(playlist.resolve(List.of(withRes, badKey)).isEmpty());
    }

    @Test public void acceptsOnlyCurrentLocalIdentifiers() {
        assertTrue(MusicPlaylist.canSaveQueue(List.of(tram, neon, local, bot)));
        assertFalse(MusicPlaylist.canSaveQueue(Collections.emptyList()));
        assertFalse(MusicPlaylist.canSaveQueue(Collections.nCopies(MusicPlaylist.MAX_TRACKS + 1, local)));
        assertFalse(MusicPlaylist.isLocal(track("note.mp3", Shelf.FILES, 0)));
        assertFalse(MusicPlaylist.isLocal(track("unknown", Shelf.FILES, 1)));
        assertFalse(MusicPlaylist.isLocal(track("rain", Shelf.FILES, 0)));
        assertFalse(MusicPlaylist.isLocal(track(local.key, Shelf.BOTS, 4)));
        assertFalse(MusicPlaylist.isLocal(null));
    }

    @Test public void namesHandleWhitespaceDirectionControlsAndBrokenUnicode() {
        assertEquals("Мой плейлист 🎧", MusicPlaylist.cleanName("  Мой\n\u00a0  плейлист \u202e🎧 "));
        assertEquals("Décembre", MusicPlaylist.cleanName("De\u0301cembre"));
        assertEquals("", MusicPlaylist.cleanName("\u00a0\n\t\u200b\u0000\u202c"));
        assertEquals("", MusicPlaylist.cleanName("\ud800\ud800"));
        assertEquals("", MusicPlaylist.cleanName(null));
        assertEquals("", MusicPlaylist.cleanName("x".repeat(MusicPlaylist.MAX_NAME + 1)));
        String limit = "🎧".repeat(MusicPlaylist.MAX_NAME / 2);
        assertEquals(limit, MusicPlaylist.cleanName(limit));
    }

    @Test public void invisibleMarkersAndEmptyFillersCannotBecomePlaylistNames() {
        for (String marker : List.of("\u034f", "\u180b", "\u180f", "\ufe00", "\ufe0f", "\udb40\udd00",
                "\udb40\uddef", "\u115f", "\u1160", "\u2800", "\u3164", "\uffa0", "\u200c", "\u200d")) {
            assertEquals("", MusicPlaylist.cleanName(" \u200f" + marker + "\u00a0" + marker + "\u202c"));
        }
        assertEquals("Mix", MusicPlaylist.cleanName("\ufe0f\u200dMix\u200c\u2069"));
    }

    @Test public void joinersKeepEmojiAndShapingIntactOnlyInsideNames() {
        for (String name : List.of("👩‍🚀", "🧑🏽‍🚀", "👩‍👩‍👦‍👧", "❤️‍🔥", "می‌خواهم", "☕️", "Road 🎧 Mix")) {
            assertEquals(name, MusicPlaylist.cleanName(name));
            assertEquals(name, MusicPlaylist.cleanName(" \u202e" + name + "\u2069  "));
        }
        assertEquals("A B", MusicPlaylist.cleanName("A\u200d \u200cB"));
        assertEquals("A B", MusicPlaylist.cleanName("A \u200d \ufe0f\u200cB"));
        assertEquals("AB", MusicPlaylist.cleanName("A\u202e\u2069B"));
    }

    @Test public void duplicateCheckIsCaseIndependentAndRenameMayKeepOwnName() {
        List<MusicPlaylist> playlists = List.of(new MusicPlaylist(7, "I Love Café", List.of()),
                new MusicPlaylist(12, "Дорога", List.of()));
        Locale previous = Locale.getDefault();
        try {
            Locale.setDefault(new Locale("tr", "TR"));
            assertTrue(MusicPlaylist.nameInUse(playlists, "i love cafe\u0301", 0));
            assertTrue(MusicPlaylist.nameInUse(playlists, " ДОРОГА ", 7));
            assertFalse(MusicPlaylist.nameInUse(playlists, "дорога", 12));
            assertSame(playlists.get(0), MusicPlaylist.find(playlists, 7));
            assertNull(MusicPlaylist.find(playlists, 11));
        } finally {
            Locale.setDefault(previous);
        }
    }

    @Test public void searchAndSortOnlyAffectTheCurrentView() {
        MusicPlaylist playlist = new MusicPlaylist(1, "Mix", List.of(tram.key, neon.key, local.key));
        Track named = new Track("e".repeat(64), "Neon", "Artist", 12000, Shelf.FILES, 0);
        List<Track> library = List.of(named, bot, tram, local);
        List<Track> filtered = MusicCatalog.filter(playlist.resolve(library), Collections.emptySet(), Shelf.ALL, "a".repeat(64));
        assertEquals(List.of(local), filtered);
        List<Track> all = playlist.resolve(List.of(neon, bot, tram, local));
        MusicCatalog.sort(all, MusicCatalog.Sort.TITLE);
        assertEquals(List.of(tram, neon, local), playlist.resolve(List.of(neon, bot, tram, local)));
        assertEquals(List.of(named, bot, tram, local), library);
    }

    @Test public void appendingPreservesSavedOrderAndNeverRepeatsKeys() {
        MusicPlaylist list = new MusicPlaylist(5, "Music", List.of(tram.key, bot.key, neon.key, local.key));
        List<Track> queue = List.of(neon, local);
        List<Track> saved = List.of(tram, bot, neon, local);
        assertEquals(List.of(tram, bot), list.queueTail(queue, saved));
        assertEquals(List.of(neon, local), queue);
        assertEquals(List.of(tram, bot, neon, local), saved);
        assertTrue(list.queueTail(saved, saved).isEmpty());
        assertEquals(List.of(bot, local), list.queueTail(List.of(neon, tram, neon), saved));
    }

    @Test public void appendingFailsClosedOnFilteredReorderedMissingOrRemoteInput() {
        MusicPlaylist list = new MusicPlaylist(4, "Music", List.of(tram.key, bot.key));
        List<Track> queue = List.of(local, neon);
        List<Track> saved = List.of(tram, bot);
        assertTrue(list.queueTail(Collections.emptyList(), saved).isEmpty());
        assertTrue(list.queueTail(queue, List.of(bot, tram)).isEmpty());
        assertTrue(list.queueTail(queue, List.of(tram)).isEmpty());
        assertTrue(list.queueTail(queue, List.of(tram, track(bot.key, Shelf.BOTS, 2))).isEmpty());
        assertTrue(list.queueTail(List.of(track(bot.key, Shelf.FILES, 1)), saved).isEmpty());
        assertTrue(list.queueTail(List.of(neon, track("no", Shelf.BOTS, 0)), saved).isEmpty());
    }

    @Test public void appendedCandidatesMatchAnIndependentReferenceForAllSmallCombinations() {
        List<Track> songs = new ArrayList<>(List.of(tram, neon, local, bot));
        java.util.Random random = new java.util.Random(685);
        for (int i = 0; i < 500; i++) {
            Collections.shuffle(songs, random);
            List<Track> saved = new ArrayList<>(songs.subList(0, 1 + random.nextInt(songs.size())));
            Collections.shuffle(songs, random);
            List<Track> queue = new ArrayList<>(songs.subList(0, 1 + random.nextInt(songs.size())));
            List<Track> expected = new ArrayList<>(saved);
            expected.removeAll(queue);
            List<String> keys = new ArrayList<>();
            for (Track item : saved) keys.add(item.key);
            assertEquals(expected, new MusicPlaylist(8, "List", keys).queueTail(queue, saved));
        }
    }

    @Test public void nullInputsAndSparseCollectionsAreHandledWithoutNpe() {
        MusicPlaylist empty = new MusicPlaylist(1, null, null);
        assertEquals("", empty.name);
        assertEquals(MusicPlaylist.MAX_TRACKS, empty.remainingCapacity());
        assertTrue(empty.sameSnapshot(new MusicPlaylist(1, "", Collections.emptyList())));

        List<String> sparseKeys = java.util.Arrays.asList(null, local.key, null);
        MusicPlaylist playlist = new MusicPlaylist(2, "Mix", sparseKeys);
        assertFalse(playlist.contains(null));
        assertFalse(playlist.contains(new Track(null, "Title", "Artist", 10, Shelf.FILES, 0)));
        assertTrue(playlist.contains(local));

        assertTrue(playlist.resolve(null).isEmpty());
        assertEquals(List.of(local), playlist.resolve(java.util.Arrays.asList(null, local, bot)));

        assertFalse(playlist.inSavedOrder(null));
        assertFalse(playlist.inSavedOrder(Collections.singletonList(null)));
        assertFalse(MusicPlaylist.canSaveQueue(null));
        assertFalse(MusicPlaylist.canSaveQueue(java.util.Arrays.asList(local, null)));

        List<MusicPlaylist> sparsePlaylists = java.util.Arrays.asList(null, playlist);
        assertFalse(MusicPlaylist.nameInUse(null, "Mix", 0));
        assertFalse(MusicPlaylist.nameInUse(sparsePlaylists, "", 0));
        assertTrue(MusicPlaylist.nameInUse(sparsePlaylists, "mix", 0));
        assertNull(MusicPlaylist.find(null, 2));
        assertSame(playlist, MusicPlaylist.find(sparsePlaylists, 2));
    }

    @Test public void orphanCombiningMarksCannotBecomePlaylistNamesAndCapacityNeverGoesNegative() {
        assertEquals("", MusicPlaylist.cleanName("\u0301"));
        assertEquals("", MusicPlaylist.cleanName(" \u0301 "));
        assertEquals("A B", MusicPlaylist.cleanName("A \u0301B"));
        assertEquals("AB", MusicPlaylist.cleanName("\u0301AB"));

        List<String> overLimit = new ArrayList<>();
        for (int i = 0; i < MusicPlaylist.MAX_TRACKS + 5; i++) {
            overLimit.add(String.format(Locale.ROOT, "%064x", i));
        }
        assertEquals(0, new MusicPlaylist(9, "Over", overLimit).remainingCapacity());
    }
}
