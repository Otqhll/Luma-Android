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
