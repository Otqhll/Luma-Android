package org.telegram.ui;

import org.junit.Test;

import static org.junit.Assert.*;
import static org.telegram.ui.MusicLinks.Purpose.*;

public class MusicLinksTest {
    @Test public void queryIsBoundedAndEncodedAsOneValue() {
        assertNull(MusicLinks.search("  "));
        assertNull(MusicLinks.search("q".repeat(121)));
        assertEquals("https://itunes.apple.com/search?media=music&entity=song&country=us&limit=20&term=AC%2FDC+%26+%D0%AF",
                MusicLinks.search(" AC/DC & Я "));
    }

    @Test public void audiusSearchKeepsTheQueryInOneParameter() {
        assertNull(MusicLinks.audius("   "));
        assertNull(MusicLinks.audius("x".repeat(121)));
        assertEquals("https://api.audius.co/v1/tracks/search?app_name=Luma&limit=25&query=AC%2FDC+%26+%D0%AF",
                MusicLinks.audius(" AC/DC & Я "));
    }

    @Test public void soundCloudUsesCanonicalPublicPermalinksOnly() {
        for (String host : new String[]{"soundcloud.com", "m.soundcloud.com", "www.soundcloud.com"}) {
            MusicLinks.SoundCloud link = MusicLinks.soundCloud(" https://" + host + "/forss/flickermood/?utm_source=share#t=10 ");
            assertEquals("https://soundcloud.com/forss/flickermood", link.page());
            assertEquals("https://soundcloud.com/oembed?format=json&url=https%3A%2F%2Fsoundcloud.com%2Fforss%2Fflickermood",
                    link.oEmbed());
        }
        String longLink = "https://soundcloud.com/band-1/" + "a".repeat(150);
        assertEquals(longLink, MusicLinks.soundCloud(longLink + "?secret_token=s-example").page());
    }

    @Test public void soundCloudOpensSearchAndShortLinksWithoutFetchingMetadata() {
        MusicLinks.SoundCloud search = MusicLinks.soundCloud(" AC/DC & Я ");
        assertEquals("https://soundcloud.com/search/sounds?q=AC%2FDC+%26+%D0%AF", search.page());
        assertNull(search.oEmbed());
        MusicLinks.SoundCloud shortLink = MusicLinks.soundCloud("https://on.soundcloud.com/abcD123?utm_source=example");
        assertEquals("https://on.soundcloud.com/abcD123", shortLink.page());
        assertNull(shortLink.oEmbed());
    }

    @Test public void soundCloudDoesNotSearchForMistypedOrPrivateLinks() {
        for (String bad : new String[]{null, " ", "a".repeat(121), "https://soundcloud.com/a/b?" + "x".repeat(2048),
                "https://soundcloud.com/forss", "https://soundcloud.com/a/sets/album", "https://soundcloud.com/a/likes",
                "https://soundcloud.com/search/sounds?q=artist", "https://soundcloud.com/a/b/s-secret",
                "https://soundcloud.com/a/b%2Fs-secret", "https://soundcloud.com/../c", "http://soundcloud.com/a/b",
                "https://soundcloud.com.evil.example/a/b", "https://soundcloud.com@evil.example/a/b",
                "https://soundcloud.com:443/a/b", "https://soundcloud.com/a/b\\secret", "https://on.soundcloud.com/a/b",
                "https://other.example/a/b", "soundcloud.com/a/b/s-secret", "file:///local", "Listen https://example.com/song"}) {
            assertNull(bad, MusicLinks.soundCloud(bad));
        }
    }

    @Test public void streamsAreBuiltFromTrackIdsAndPagesUseAudius() {
        assertEquals("https://api.audius.co/v1/tracks/6RN8l/stream?app_name=Luma", MusicLinks.stream("6RN8l"));
        assertEquals("https://audius.co/artist/my-song", MusicLinks.audiusPage("/artist/my-song"));
        for (String bad : new String[]{null, "", "../x", "/../x", "//other.example/x",
                "https://other.example/x", "a?b", "id#1", "bad name"}) {
            assertNull(MusicLinks.stream(bad));
            assertNull(MusicLinks.audiusPage(bad));
        }
    }

    @Test public void linksMustMatchTheirRole() {
        String page = "https://music.apple.com/us/album/example/123?i=456";
        String audio = "https://audio-ssl.itunes.apple.com/itunes-assets/Music/example.m4a";
        String art = "https://is1-ssl.mzstatic.com/image/thumb/example/100x100bb.jpg";
        assertEquals(page, MusicLinks.validate(page, TRACK));
        assertEquals(audio, MusicLinks.validate(audio, PREVIEW));
        assertEquals(art, MusicLinks.validate(art, COVER));
        assertNull(MusicLinks.validate(page, PREVIEW));
        assertNull(MusicLinks.validate(audio, COVER));
    }

    @Test public void onlyExpectedHttpsOrigins() {
        for (String input : new String[]{"", "file:///example", "http://music.apple.com/x",
                "https://music.apple.com.example.org/x", "https://user@music.apple.com/x",
                "https://music.apple.com:404/x", "https://music.apple.com/x#not-used", "https://example.com/x"}) {
            for (MusicLinks.Purpose use : MusicLinks.Purpose.values()) assertNull(MusicLinks.validate(input, use));
        }
    }
}
