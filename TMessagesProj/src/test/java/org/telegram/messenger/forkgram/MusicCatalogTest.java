package org.telegram.messenger.forkgram;

import org.junit.Test;
import org.telegram.messenger.forkgram.MusicCatalog.Shelf;
import org.telegram.messenger.forkgram.MusicCatalog.Track;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Set;

import static org.junit.Assert.*;

public class MusicCatalogTest {
    private final Track file = new Track("file", "Зима", "Город", 12000, Shelf.FILES, 0);
    private final Track bot = new Track("bot", "City", "Город", 54000, Shelf.BOTS, 0);
    private final Track mix = new Track("rain", "After Rain", "Focus", 83000, Shelf.FILES, 0);
    private final List<Track> tracks = List.of(file, bot, mix);

    @Test public void sortKeepsLibraryIntactAndUnknownLengthsLast() {
        Track unknown = new Track("unknown", "Ballad", "", 0, Shelf.FILES, 0);
        List<Track> library = List.of(file, unknown, mix, bot);
        List<Track> result = MusicCatalog.filter(library, Set.of(), Shelf.ALL, "");
        MusicCatalog.sort(result, MusicCatalog.Sort.LONGEST);
        assertEquals(List.of(mix, bot, file, unknown), result);
        MusicCatalog.sort(result, MusicCatalog.Sort.SHORTEST);
        assertEquals(List.of(file, bot, mix, unknown), result);
        MusicCatalog.sort(result, MusicCatalog.Sort.ARTIST);
        assertSame(unknown, result.get(3));
        assertTrue(result.indexOf(file) < result.indexOf(bot));
        assertEquals(List.of(file, unknown, mix, bot), library);
    }

    @Test public void titleSortWorksInsideFilteredShelf() {
        List<Track> result = MusicCatalog.filter(tracks, Set.of("rain", "bot"), Shelf.LIKED, "");
        MusicCatalog.sort(result, MusicCatalog.Sort.TITLE);
        assertEquals(List.of(mix, bot), result);
    }

    @Test public void filterPreservesSourceAndOrder() {
        assertEquals(tracks, MusicCatalog.filter(tracks, Set.of(), Shelf.ALL, ""));
        assertEquals(List.of(bot), MusicCatalog.filter(tracks, Set.of(), Shelf.BOTS, " гОрОд "));
        assertEquals(List.of(file), MusicCatalog.filter(tracks, Set.of(), Shelf.FILES, "ЗИМ"));
        assertTrue(MusicCatalog.filter(tracks, Set.of(), Shelf.BOTS, "RAIN").isEmpty());
    }

    @Test public void wordsMatchAcrossArtistAndTitleInEitherOrder() {
        assertEquals(List.of(file), MusicCatalog.filter(tracks, Set.of(), Shelf.ALL, "  Город —  зим "));
        assertEquals(List.of(mix), MusicCatalog.filter(tracks, Set.of(), Shelf.ALL, "RAIN after focus"));
        Track song = new Track("yo", "Всё", "Звёзды", 50000, Shelf.FILES, 0);
        assertEquals(List.of(song), MusicCatalog.filter(List.of(song), Set.of(), Shelf.ALL, "звезды все"));
    }

    @Test public void ordinaryMatchesAlwaysWinIncludingExistingYoRules() {
        Track accent = new Track("1", "Café", "Night", 54000, Shelf.FILES, 0);
        Track plain = new Track("2", "Cafe", "Night", 54000, Shelf.FILES, 0);
        Track direct = new Track("3", "Rbyj", "", 54000, Shelf.FILES, 0);
        Track other = new Track("4", "Кино", "", 54000, Shelf.FILES, 0);
        Track song = new Track("5", "Всё", "Звёзды", 50000, Shelf.FILES, 0);
        List<Track> all = List.of(accent, plain, direct, other, song);
        for (String query : List.of("cafe", "café", "RBYJ", "звезды все", "", "-")) {
            MusicCatalog.LocalResults hits = MusicCatalog.searchLocal(all, Set.of(), Shelf.ALL, query);
            assertEquals(MusicCatalog.Match.DIRECT, hits.match());
            assertEquals(MusicCatalog.filter(all, Set.of(), Shelf.ALL, query), hits.tracks());
            assertNull(hits.correctedQuery());
        }
    }

    @Test public void localSearchToleratesLatinAccentsAndDecomposedLabelsWithoutChangingMetadata() {
        Track album = new Track("1", "Café", "Beyoncé", 54000, Shelf.FILES, 0);
        Track other = new Track("2", "Café", "Beyoncé", 54000, Shelf.FILES, 0);
        MusicCatalog.LocalResults hits = MusicCatalog.searchLocal(
                List.of(other, album, mix), Set.of(), Shelf.ALL, "beyonce CAFE");
        assertEquals(MusicCatalog.Match.ACCENTS, hits.match());
        assertEquals(List.of(other, album), hits.tracks());
        assertSame(album, hits.tracks().get(1));
        assertEquals("Café", album.title);
        assertEquals("Beyoncé", album.artist);
        assertEquals(List.of(mix), MusicCatalog.searchLocal(tracks, Set.of(), Shelf.ALL, "RÁIN").tracks());
    }

    @Test public void localFoldingDoesNotDiscardCyrillicShortIOrUnrelatedMarks() {
        Track sea = new Track("1", "Май", "Море", 100, Shelf.FILES, 0);
        Track japanese = new Track("2", "か", "", 100, Shelf.FILES, 0);
        List<Track> all = List.of(sea, japanese);
        assertTrue(MusicCatalog.searchLocal(all, Set.of(), Shelf.ALL, "маи").tracks().isEmpty());
        assertTrue(MusicCatalog.searchLocal(all, Set.of(), Shelf.ALL, "が").tracks().isEmpty());
    }

    @Test public void wrongWholeKeyboardIsSuggestedBothWaysInSavedOrder() {
        MusicCatalog.LocalResults ru = MusicCatalog.searchLocal(tracks, Set.of(), Shelf.ALL, " UJHJL ");
        assertEquals(MusicCatalog.Match.KEYBOARD, ru.match());
        assertEquals("город", ru.correctedQuery());
        assertEquals(List.of(file, bot), ru.tracks());
        assertEquals(List.of(file), MusicCatalog.searchLocal(tracks, Set.of(), Shelf.ALL, "pbvf—ujhjl").tracks());
        MusicCatalog.LocalResults en = MusicCatalog.searchLocal(tracks, Set.of(), Shelf.ALL, "СШЕН");
        assertEquals(MusicCatalog.Match.KEYBOARD, en.match());
        assertEquals("city", en.correctedQuery());
        assertEquals(List.of(bot), en.tracks());
        assertTrue(MusicCatalog.queuePositions(tracks, "ujhjl").isEmpty());
        assertTrue(MusicCatalog.filter(tracks, Set.of(), Shelf.ALL, "ujhjl").isEmpty());
    }

    @Test public void keyboardAlternativesStayOnTheSelectedShelf() {
        assertEquals(List.of(bot), MusicCatalog.searchLocal(tracks, Set.of("bot"), Shelf.LIKED, "ujhjl").tracks());
        assertEquals(List.of(file), MusicCatalog.searchLocal(tracks, Set.of(), Shelf.FILES, "ujhjl").tracks());
        assertEquals(List.of(bot), MusicCatalog.searchLocal(tracks, Set.of(), Shelf.BOTS, "ujhjl").tracks());
        assertTrue(MusicCatalog.searchLocal(List.of(file), Set.of(), Shelf.BOTS, "ujhjl").tracks().isEmpty());
        assertTrue(MusicCatalog.searchLocal(tracks, Set.of(), Shelf.LIKED, "ujhjl").tracks().isEmpty());
    }

    @Test public void alternateSpellingWinsBeforeAnUnrelatedKeyboardHit() {
        Track accent = new Track("1", "Rbyj́", "Live", 100, Shelf.FILES, 0);
        Track keyboard = new Track("2", "Кино", "", 100, Shelf.FILES, 0);
        Track different = new Track("3", "Rbyĵ", "", 100, Shelf.FILES, 0);
        MusicCatalog.LocalResults hits = MusicCatalog.searchLocal(
                List.of(keyboard, different), Set.of(), Shelf.ALL, "rbyj");
        assertEquals(List.of(different), hits.tracks());
        assertEquals(MusicCatalog.Match.ACCENTS, hits.match());
        assertEquals(MusicCatalog.Match.DIRECT, MusicCatalog.searchLocal(
                List.of(accent, keyboard, different), Set.of(), Shelf.ALL, "rbyj").match());
    }

    @Test public void noKeyboardGuessForBriefMixedOrExcessiveRequests() {
        Track city = new Track("1", "город", "", 100, Shelf.FILES, 0);
        List<Track> one = List.of(city);
        for (String query : List.of("uj", "ujhод", "ujhjl...", "ujhjl!", "ujhjl" + " ".repeat(100))) {
            MusicCatalog.LocalResults hits = MusicCatalog.searchLocal(one, Set.of(), Shelf.ALL, query);
            assertTrue(query, hits.tracks().isEmpty());
            assertEquals(MusicCatalog.Match.DIRECT, hits.match());
            assertNull(hits.correctedQuery());
        }
    }

    @Test public void localAccentSearchKeepsExactMatchesDistinct() {
        Track accent = new Track("1", "Café", "Город", 100, Shelf.FILES, 0);
        Track direct = new Track("2", "Cafe", "Город", 100, Shelf.BOTS, 0);
        assertEquals(List.of(accent), MusicCatalog.searchLocal(List.of(accent), Set.of(), Shelf.ALL, "cafe").tracks());
        assertEquals(List.of(direct), MusicCatalog.searchLocal(List.of(accent, direct), Set.of(), Shelf.ALL, "cafe").tracks());
    }

    @Test public void queueSearchKeepsPlaybackPositionsAndDistinctTracksWithIdenticalLabels() {
        Track other = new Track("other", "City", "Город", 12000, Shelf.FILES, 0);
        List<Track> shuffled = List.of(mix, bot, file, other);
        List<Integer> hits = MusicCatalog.queuePositions(shuffled, "  ГоРод — city  ");
        assertEquals(List.of(1, 3), hits);
        assertSame(bot, shuffled.get(hits.get(0)));
        assertSame(other, shuffled.get(hits.get(1)));
        assertEquals(List.of(0, 1, 2, 3), MusicCatalog.queuePositions(shuffled, ""));
        assertEquals(List.of(mix, bot, file, other), shuffled);
    }

    @Test public void queueSearchUsesLibraryRulesAndCanBeClearedAfterNoMatches() {
        Track song = new Track("yo", "Всё", "Звёзды", 50000, Shelf.FILES, 0);
        List<Track> queue = List.of(bot, song, mix);
        assertTrue(MusicCatalog.queuePositions(queue, "город rain").isEmpty());
        assertEquals(List.of(0, 1, 2), MusicCatalog.queuePositions(queue, "  "));
        assertEquals(List.of(1), MusicCatalog.queuePositions(queue, "звезды-все"));
        assertEquals(List.of(2), MusicCatalog.queuePositions(queue, "FOCUS after rain"));
        assertTrue(MusicCatalog.queuePositions(List.of(), "").isEmpty());
    }

    @Test public void queuePositionSnapshotsHandleRangesAndGapsWithoutChangingOrder() {
        List<Track> queue = new java.util.ArrayList<>(List.of(file, bot, mix, file));
        List<Integer> range = MusicCatalog.queuePositions(queue, " — - – ");
        assertEquals(List.of(0, 1, 2, 3), range);
        assertTrue(range instanceof java.util.RandomAccess);
        assertThrows(UnsupportedOperationException.class, () -> range.set(0, 9));
        assertThrows(IndexOutOfBoundsException.class, () -> range.get(4));

        List<Integer> prefix = MusicCatalog.queuePositions(queue.subList(0, 3), "город");
        List<Integer> gaps = MusicCatalog.queuePositions(queue, "город");
        assertEquals(List.of(0, 1), prefix);
        assertEquals(List.of(0, 1, 3), gaps);
        assertTrue(gaps instanceof java.util.RandomAccess);
        assertThrows(UnsupportedOperationException.class, () -> gaps.add(23));
        assertThrows(IndexOutOfBoundsException.class, () -> gaps.get(-1));
        assertEquals(List.of(2), MusicCatalog.queuePositions(queue, "focus"));
        assertEquals(List.of(), MusicCatalog.queuePositions(queue, "none"));

        queue.clear();
        assertEquals(List.of(0, 1, 3), gaps);
        assertEquals(List.of(0, 1, 2, 3), range);
    }

    @Test public void broaderQueuePositionSnapshotsKeepEveryOriginalPlaybackIndex() {
        List<Track> queue = new java.util.ArrayList<>();
        for (int i = 0; i < 2048; i++) {
            queue.add(new Track("item-" + i, "Море", i % 3 == 0 ? "Звёзды" : "Туман", 1000, Shelf.FILES, 0));
        }
        List<Track> unmodified = List.copyOf(queue);
        List<Integer> hits = MusicCatalog.queuePositions(queue, "море — звезды");
        assertEquals(683, hits.size());
        for (int i = 0; i < hits.size(); i++) assertEquals(3 * i, (int) hits.get(i));
        assertEquals(681, MusicCatalog.restoreQueuePosition(queue, hits, "item-2043", 0));
        assertEquals(682, MusicCatalog.restoreQueuePosition(queue, hits, "missing", 4000));
        assertEquals(unmodified, queue);
    }

    @Test public void queueAnchorFollowsTheTrackAfterMovesEvenWithIdenticalLabels() {
        Track sameLabel = new Track("other", bot.title, bot.artist, bot.duration, bot.source, 0);
        List<Track> moved = List.of(sameLabel, mix, file, bot);
        List<Integer> matches = MusicCatalog.queuePositions(moved, "city");
        assertEquals(List.of(0, 3), matches);
        assertEquals(1, MusicCatalog.restoreQueuePosition(moved, matches, bot.key, 0));
        assertEquals(0, MusicCatalog.restoreQueuePosition(moved, matches, sameLabel.key, 1));
    }

    @Test public void queueAnchorClampsAfterRemovalAndHandlesNoResults() {
        assertEquals(1, MusicCatalog.restoreQueuePosition(tracks, List.of(0, 2), bot.key, 1));
        assertEquals(1, MusicCatalog.restoreQueuePosition(tracks, List.of(0, 2), "missing", 8));
        assertEquals(0, MusicCatalog.restoreQueuePosition(tracks, List.of(0, 2), null, -1));
        assertEquals(-1, MusicCatalog.restoreQueuePosition(tracks, List.of(), bot.key, 2));
    }

    @Test public void favoritesAreScopedToTheSuppliedLibrary() {
        assertEquals(List.of(file, mix), MusicCatalog.filter(tracks, Set.of("rain", "file"), Shelf.LIKED, ""));
        assertTrue(MusicCatalog.filter(tracks, Set.of("bot"), Shelf.LIKED, "rain").isEmpty());
        assertTrue(MusicCatalog.filter(tracks, Set.of(), Shelf.LIKED, "").isEmpty());
    }

    @Test public void queueUsesLocalAccentFallbackWithoutReorderingOrBroadeningDirectMatches() {
        Track accent = new Track("1", "Café", "", 0, Shelf.FILES, 0);
        Track direct = new Track("2", "Cafe", "", 0, Shelf.FILES, 0);
        assertEquals(List.of(0), MusicCatalog.queuePositions(List.of(accent), "cafe"));
        assertEquals(List.of(1), MusicCatalog.queuePositions(List.of(accent, direct), "cafe"));
        assertEquals(List.of(0), MusicCatalog.queuePositions(List.of(accent, direct), "café"));
        assertEquals(List.of(0), MusicCatalog.queuePositions(List.of(direct), "CAFÉ"));
    }

    @Test public void playlistReuseRequiresMatchingIdsInOrder() {
        List<String> ids = List.of("file", "bot", "rain");
        assertTrue(MusicCatalog.matchesQueue(tracks, ids.size(), ids::get));
        assertFalse(MusicCatalog.matchesQueue(List.of(file), ids.size(), ids::get));
        assertFalse(MusicCatalog.matchesQueue(List.of(bot, file, mix), ids.size(), ids::get));
        assertFalse(MusicCatalog.matchesQueue(tracks, 0, ids::get));
        assertFalse(MusicCatalog.matchesQueue(tracks, ids.size(), i -> i == 2 ? "another" : ids.get(i)));
    }

    @Test public void sanitizeLabels() {
        assertEquals("Track", MusicCatalog.clean(" \nTr\u202eac\u0000k  "));
        assertEquals("", MusicCatalog.clean(null));
        assertEquals("🎵".repeat(60), MusicCatalog.clean("🎵".repeat(1000)));
    }

    @Test public void deduplicateByContentAndRejectPaths() throws IOException {
        byte[] bytes = "abc".getBytes(StandardCharsets.US_ASCII);
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        String id = MusicCatalog.copy(new ByteArrayInputStream(bytes), out, 3);
        assertArrayEquals(bytes, out.toByteArray());
        assertEquals("ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad", id);
        assertTrue(MusicCatalog.isDigest(id));
        assertFalse(MusicCatalog.isDigest("../" + id));
        assertFalse(MusicCatalog.isDigest(id.substring(1)));
        assertFalse(MusicCatalog.isDigest("rain"));
    }

    @Test public void duplicateFingerprintCanFinishAtQuotaWithoutCopyingPastIt() throws IOException {
        byte[] bytes = "abc".getBytes(StandardCharsets.US_ASCII);
        String existing = MusicCatalog.copy(new ByteArrayInputStream(bytes), new ByteArrayOutputStream(), 3);
        ByteArrayOutputStream bounded = new ByteArrayOutputStream();
        MusicCatalog.Fingerprint candidate = MusicCatalog.fingerprint(new ByteArrayInputStream(bytes), bounded, 1, true);
        assertEquals(existing, candidate.key());
        assertFalse(candidate.writtenFully());
        assertArrayEquals(new byte[]{'a'}, bounded.toByteArray());
        assertTrue(MusicCatalog.fingerprint(new ByteArrayInputStream(bytes), new ByteArrayOutputStream(), 3, true).writtenFully());
    }

    @Test public void emptyOrOversizeInputIsNotCommitted() {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        assertThrows(IOException.class, () -> MusicCatalog.copy(new ByteArrayInputStream(new byte[0]), out, 1000));
        assertThrows(IOException.class, () -> MusicCatalog.copy(new ByteArrayInputStream(new byte[8]), out, 7));
        assertEquals(0, out.size());
    }

    @Test public void aProviderThatNeverEndsCannotExceedPerTrackQuota() {
        InputStream endless = new InputStream() {
            @Override public int read() { return 0; }
            @Override public int read(byte[] buffer) { return buffer.length; }
        };
        assertThrows(IOException.class, () -> MusicCatalog.copy(endless, java.io.OutputStream.nullOutputStream(),
                MusicCatalog.MAX_LIBRARY));
    }

    @Test public void nullTrackFieldsDoNotLeakLiteralNullOrBreakSorting() {
        Track noTitle = new Track("k1", null, "Artist", 1000, Shelf.FILES, 0);
        Track noArtist = new Track("k2", "Title", null, 2000, Shelf.FILES, 0);
        Track empty = new Track("k3", null, null, 0, Shelf.FILES, 0);
        assertEquals("", noTitle.title);
        assertEquals("", noArtist.artist);
        List<Track> list = new java.util.ArrayList<>(List.of(noTitle, noArtist, empty));
        assertTrue(MusicCatalog.filter(list, Set.of(), Shelf.ALL, "null").isEmpty());
        assertEquals(List.of(noTitle), MusicCatalog.filter(list, Set.of(), Shelf.ALL, "artist"));
        assertEquals(List.of(noArtist), MusicCatalog.filter(list, Set.of(), Shelf.ALL, "title"));

        MusicCatalog.sort(list, MusicCatalog.Sort.TITLE);
        assertSame(noArtist, list.get(0));
        MusicCatalog.sort(list, MusicCatalog.Sort.ARTIST);
        assertSame(noTitle, list.get(0));
    }

    @Test public void nullInputsAndOutOfBoundsRestoreAreHandledCleanly() {
        assertEquals(tracks, MusicCatalog.filter(tracks, Set.of(), Shelf.ALL, null));
        assertTrue(MusicCatalog.filter(null, null, Shelf.ALL, "rain").isEmpty());
        assertTrue(MusicCatalog.filter(tracks, null, Shelf.LIKED, "").isEmpty());
        assertEquals(List.of(0, 1, 2), MusicCatalog.queuePositions(tracks, null));
        assertTrue(MusicCatalog.queuePositions(null, "rain").isEmpty());

        MusicCatalog.LocalResults nullQuery = MusicCatalog.searchLocal(tracks, Set.of(), Shelf.ALL, null);
        assertEquals(MusicCatalog.Match.DIRECT, nullQuery.match());
        assertEquals(tracks, nullQuery.tracks());
        assertTrue(MusicCatalog.searchLocal(null, Set.of(), Shelf.ALL, "rain").tracks().isEmpty());

        assertEquals(1, MusicCatalog.restoreQueuePosition(List.of(file), List.of(0, 5), "missing", 1));
        assertFalse(MusicCatalog.matchesQueue(List.of(new Track(null, "A", "B", 10, Shelf.FILES, 0)), 1, i -> null));
    }

    @Test public void leadingAndTrailingSeparatorsDoNotBreakMatching() {
        assertEquals(List.of(file), MusicCatalog.filter(tracks, Set.of(), Shelf.ALL, " — зима — "));
        assertEquals(List.of(0, 1), MusicCatalog.queuePositions(tracks, " - город - "));
        Track cafe = new Track("1", "Café", "", 100, Shelf.FILES, 0);
        MusicCatalog.LocalResults hits = MusicCatalog.searchLocal(List.of(cafe), Set.of(), Shelf.ALL, " - cafe - ");
        assertEquals(MusicCatalog.Match.ACCENTS, hits.match());
        assertEquals(List.of(cafe), hits.tracks());
    }

    @Test public void cleanRespectsUtf16LimitAtSurrogateBoundariesAndDropsInvalidSurrogates() {
        String mixed = MusicCatalog.clean("a" + "🎵".repeat(60));
        assertEquals(119, mixed.length());
        assertEquals("a" + "🎵".repeat(59), mixed);
        assertEquals("x".repeat(120), MusicCatalog.clean("   " + "x".repeat(120)));
        assertEquals("abcdef", MusicCatalog.clean("ab\ud800cd\udfffef"));
    }
}
