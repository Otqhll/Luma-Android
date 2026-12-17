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
    private final Track mix = new Track("rain", "After Rain", "Focus", 83000, Shelf.FOCUS, 1);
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
        assertEquals(List.of(mix), MusicCatalog.filter(tracks, Set.of(), Shelf.FOCUS, "RAIN"));
        assertTrue(MusicCatalog.filter(tracks, Set.of(), Shelf.ENERGY, "").isEmpty());
    }

    @Test public void wordsMatchAcrossArtistAndTitleInEitherOrder() {
        assertEquals(List.of(file), MusicCatalog.filter(tracks, Set.of(), Shelf.ALL, "  Город —  зим "));
        assertEquals(List.of(mix), MusicCatalog.filter(tracks, Set.of(), Shelf.ALL, "RAIN after focus"));
        Track song = new Track("yo", "Всё", "Звёзды", 50000, Shelf.FILES, 0);
        assertEquals(List.of(song), MusicCatalog.filter(List.of(song), Set.of(), Shelf.ALL, "звезды все"));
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

    @Test public void favoritesAreScopedToTheSuppliedLibrary() {
        assertEquals(List.of(file, mix), MusicCatalog.filter(tracks, Set.of("rain", "file"), Shelf.LIKED, ""));
        assertTrue(MusicCatalog.filter(tracks, Set.of("bot"), Shelf.LIKED, "rain").isEmpty());
        assertTrue(MusicCatalog.filter(tracks, Set.of(), Shelf.LIKED, "").isEmpty());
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
}
