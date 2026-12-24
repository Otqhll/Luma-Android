package org.telegram.ui;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class ReaderMatchesTest {
    @Test
    public void searchIsLiteralAndOffsetsAreInTheOriginalText() {
        ReaderMatches hits = new ReaderMatches();
        String body = "İ 🚀 ПривЕТ .* привет";
        hits.find(body, "привет");
        assertEquals(2, hits.count());
        assertEquals("ПривЕТ", body.substring(hits.start(), hits.end()));
        hits.move(true);
        assertEquals("привет", body.substring(hits.start(), hits.end()));
        hits.find(body, ".*");
        assertEquals(1, hits.count());
        assertEquals(body.indexOf(".*"), hits.start());
        hits.find(body, "🚀");
        assertEquals(2, hits.end() - hits.start());
        hits.find(body, "\ud83d");
        assertEquals(0, hits.count());
        hits.find(body, "\ude80");
        assertEquals(0, hits.count());
    }

    @Test
    public void hitsWrapInBothDirectionsAndDoNotOverlap() {
        ReaderMatches hits = new ReaderMatches();
        hits.find("aaaaa", "aa");
        assertEquals(2, hits.count());
        assertEquals(1, hits.number());
        hits.move(false);
        assertEquals(2, hits.number());
        assertEquals(2, hits.start());
        hits.move(true);
        assertEquals(0, hits.start());
        hits.find("a".repeat(4096), "A");
        assertEquals(4096, hits.count());
        hits.move(false);
        assertEquals(4095, hits.start());
        hits.find("a", "missing");
        hits.move(true);
        assertEquals(-1, hits.start());
        assertEquals(-1, hits.end());
        assertEquals(0, hits.number());
    }

    @Test
    public void clearingAndOversizedPastesDiscardOffsetsWithoutCopyingInput() {
        ReaderMatches hits = new ReaderMatches();
        hits.find("hit", "hit");
        hits.find("hit", "");
        assertEquals(0, hits.count());
        String limit = "x".repeat(ReaderMatches.MAX_QUERY);
        hits.find(limit, new StringBuilder(limit));
        assertEquals(1, hits.count());
        String rockets = "🚀".repeat(ReaderMatches.MAX_QUERY);
        hits.find(rockets, rockets);
        assertEquals(1, hits.count());
        assertEquals(rockets.length(), hits.end());
        hits.find(limit+"x", limit+"x");
        assertEquals(true, hits.tooLong());
        assertEquals(0, hits.count());
        hits.find(rockets + "x", new CharSequence() {
            @Override public int length() { return 2 * ReaderMatches.MAX_QUERY + 1; }
            @Override public char charAt(int index) { throw new AssertionError(); }
            @Override public CharSequence subSequence(int start, int end) { throw new AssertionError(); }
            @Override public String toString() { throw new AssertionError(); }
        });
        assertEquals(0, hits.count());
        assertEquals(-1, hits.start());
    }

    @Test
    public void supplementaryCasePairsAndLiteralPrefixBacktracking() {
        ReaderMatches hits = new ReaderMatches();
        String text = "𐐀𐐀𐐀𐐨X𐐨𐐀𐐀x";
        hits.find(text, "𐐨𐐨𐐨x");
        assertEquals(2, hits.count());
        assertEquals("𐐀𐐀𐐨X", text.substring(hits.start(), hits.end()));
        hits.move(true);
        assertEquals("𐐨𐐀𐐀x", text.substring(hits.start(), hits.end()));
        hits.find(text, "x");
        assertEquals(2, hits.count());
        assertEquals(8, hits.start());
    }

    @Test
    public void canonicalEquivalentsStillPointIntoOriginalText() {
        ReaderMatches hits = new ReaderMatches();
        String body = "🚀 café / CAFÉ / ä";
        hits.find(body, "café");
        assertEquals(2, hits.count());
        assertEquals("café", body.substring(hits.start(), hits.end()));
        hits.move(true);
        assertEquals("CAFÉ", body.substring(hits.start(), hits.end()));
        hits.find(body, "café");
        assertEquals(2, hits.count());
        hits.find(body, "ä");
        assertEquals("ä", body.substring(hits.start(), hits.end()));
    }

    @Test
    public void edgeNavigationAndWrapRespectOriginalOffsets() {
        ReaderMatches hits = new ReaderMatches();
        hits.edge(true);
        assertEquals(0, hits.number());
        String body = "🚀a🚀А🚀";
        hits.find(body, "🚀");
        hits.edge(true);
        assertEquals(3, hits.number());
        assertEquals(body.lastIndexOf("🚀"), hits.start());
        hits.move(true);
        assertEquals(0, hits.start());
        hits.move(true);
        hits.edge(false);
        assertEquals(1, hits.number());
        hits.move(false);
        assertEquals(body.lastIndexOf("🚀"), hits.start());
        hits.find(body, "a");
        hits.edge(true);
        assertEquals(1, hits.number());
        hits.find(body, "");
        hits.edge(false);
        assertEquals(-1, hits.start());
    }

    @Test
    public void nullAndEmptyInputsResetPriorMatchesAndTooLongState() {
        ReaderMatches hits = new ReaderMatches();
        hits.find("hello", "hello");
        assertEquals(1, hits.count());

        hits.find(null, "hello");
        assertEquals(0, hits.count());
        assertEquals(0, hits.number());
        assertEquals(-1, hits.start());
        assertEquals(-1, hits.end());
        assertFalse(hits.tooLong());

        hits.find("hello", "x".repeat(ReaderMatches.MAX_QUERY + 1));
        assertTrue(hits.tooLong());

        hits.find("hello", null);
        assertEquals(0, hits.count());
        assertFalse(hits.tooLong());

        hits.find(null, "x".repeat(ReaderMatches.MAX_QUERY + 1));
        assertTrue(hits.tooLong());
        assertEquals(0, hits.count());

        hits.find("", "x");
        assertFalse(hits.tooLong());
        assertEquals(0, hits.count());
    }

    @Test
    public void handlesUnpairedSurrogatesAndCanonicalClusterEdgeCases() {
        ReaderMatches hits = new ReaderMatches();
        String brokenMessage = "a\uD83De\u0301b\uD83D\uD83D\uDE80";
        hits.find(brokenMessage, "é");
        assertEquals(1, hits.count());
        assertEquals("e\u0301", brokenMessage.substring(hits.start(), hits.end()));

        hits.find(brokenMessage, "🚀");
        assertEquals(1, hits.count());
        assertEquals("🚀", brokenMessage.substring(hits.start(), hits.end()));

        hits.find(brokenMessage, "a\uD83D");
        assertEquals(0, hits.count());

        String reordered = "x a\u0323\u0301 y";
        hits.find(reordered, "a\u0301\u0323");
        assertEquals(1, hits.count());
        assertEquals("a\u0323\u0301", reordered.substring(hits.start(), hits.end()));

        String expanding = "\u0344 \u0958";
        hits.find(expanding, "\u0308\u0301");
        assertEquals(1, hits.count());
        assertEquals("\u0344", expanding.substring(hits.start(), hits.end()));

        hits.find(expanding, "\u0915");
        assertEquals(1, hits.count());
        assertEquals("\u0958", expanding.substring(hits.start(), hits.end()));
    }
}
