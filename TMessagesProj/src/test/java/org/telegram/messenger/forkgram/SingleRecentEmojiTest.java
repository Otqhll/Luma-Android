package org.telegram.messenger.forkgram;

import static org.junit.Assert.*;
import java.util.*;
import org.junit.Test;

public class SingleRecentEmojiTest {
    @Test public void removesOnlyTheExactSkinToneAndPreservesOrderAndAnimatedEntries() {
        Map<String,Integer> counts = new HashMap<>(Map.of("👍",5,"👍🏿",3,"animated_9",8,"❤",1));
        List<String> items = new ArrayList<>(List.of("animated_9","👍","👍🏿","❤"));
        assertTrue(SingleRecentEmoji.remove(counts,items,"👍🏿",3));
        assertEquals(Map.of("👍",5,"animated_9",8,"❤",1),counts);
        assertEquals(List.of("animated_9","👍","❤"),items);
    }
    @Test public void lastListedEmojiDoesNotDeleteOffscreenHistoryOrReinsertADefault() {
        Map<String,Integer> counts = new HashMap<>(Map.of("🙂",1,"🇩🇪",2));
        List<String> items = new ArrayList<>(List.of("🙂"));
        assertTrue(SingleRecentEmoji.remove(counts,items,"🙂",1));assertEquals(Map.of("🇩🇪",2),counts);assertTrue(items.isEmpty());
        items.add("🇩🇪");assertTrue(SingleRecentEmoji.remove(counts,items,"🇩🇪",2));assertTrue(counts.isEmpty());assertTrue(items.isEmpty());
    }
    @Test public void changedCountMissingIdentityAndAnimatedEntriesAreNeverRemoved() {
        var counts = new HashMap<>(Map.of("👨‍👩‍👧‍👦",6,"animated_42",4,"❤️",2));
        var items = new ArrayList<>(List.of("👨‍👩‍👧‍👦","animated_42"));
        var old = new HashMap<>(counts);var ordered = new ArrayList<>(items);
        assertFalse(SingleRecentEmoji.remove(counts,items,"👨‍👩‍👧‍👦",5));
        assertFalse(SingleRecentEmoji.remove(counts,items,"animated_42",4));
        assertFalse(SingleRecentEmoji.remove(counts,items,"❤️",2));
        assertFalse(SingleRecentEmoji.remove(counts,items,null,0));
        assertEquals(old,counts);assertEquals(ordered,items);
    }

    @Test public void nullCollectionsAndNegativeCountsReturnFalseSafely() {
        Map<String,Integer> counts = new HashMap<>(Map.of("👍", 2));
        List<String> items = new ArrayList<>(List.of("👍"));
        assertFalse(SingleRecentEmoji.remove(null, items, "👍", 2));
        assertFalse(SingleRecentEmoji.remove(counts, null, "👍", 2));
        assertFalse(SingleRecentEmoji.remove(counts, items, "👍", -1));
        assertEquals(Map.of("👍", 2), counts);
        assertEquals(List.of("👍"), items);
    }
}
