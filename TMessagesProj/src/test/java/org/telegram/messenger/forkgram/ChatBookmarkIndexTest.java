package org.telegram.messenger.forkgram;

import static org.junit.Assert.*;

import java.util.HashSet;
import java.util.Set;

import org.junit.Test;

public class ChatBookmarkIndexTest {
    @Test public void singleBookmarkPerDialogReplacesOnlyThatDialog() {
        ChatBookmarkIndex index = new ChatBookmarkIndex(null);
        assertTrue(index.put(-100, 34));
        assertTrue(index.put(200, 17));
        assertTrue(index.put(-100, 35));
        assertEquals(Set.of("-100:35", "200:17"), index.entries());
        ChatBookmarkIndex reloaded = new ChatBookmarkIndex(index.entries());
        assertFalse(reloaded.remove(-100, 34));
        assertTrue(reloaded.remove(-100, 35));
        assertEquals(Set.of("200:17"), reloaded.entries());
        assertEquals(0, new ChatBookmarkIndex(null).get(200));
    }

    @Test public void malformedOrDuplicateEntriesCannotCreateMarkers() {
        ChatBookmarkIndex index = new ChatBookmarkIndex(Set.of("0:5", "1:0", "2:-1", "3:bad", "4:4", "4:5", "-9:20"));
        assertEquals(Set.of("-9:20"), index.entries());
        assertFalse(index.put(0, 5));
        assertFalse(index.put(200, -1));
    }

    @Test public void boundedIndexCanReplaceWhenFull() {
        ChatBookmarkIndex index = new ChatBookmarkIndex(null);
        for (int id = 1; id <= ChatBookmarkIndex.LIMIT; id++) assertTrue(index.put(id, id));
        assertFalse(index.put(ChatBookmarkIndex.LIMIT + 1, 1));
        assertTrue(index.put(1, 99));
        assertEquals(ChatBookmarkIndex.LIMIT, index.entries().size());
        assertEquals(99, index.get(1));

        assertTrue(index.remove(1, 99));
        assertEquals(0, index.get(1));
        assertTrue(index.put(ChatBookmarkIndex.LIMIT + 1, 1));
        assertEquals(1, index.get(ChatBookmarkIndex.LIMIT + 1));
    }

    @Test public void rejectsOversizedLongCorruptAndMultiDuplicateEntries() {
        Set<String> corrupt = new HashSet<>();
        corrupt.add(null);
        corrupt.add(":5");
        corrupt.add("5:");
        corrupt.add("1:2:3");
        corrupt.add("10:1");
        corrupt.add("10:2");
        corrupt.add("10:3");
        corrupt.add("123456789012345678901:12345678901");
        corrupt.add(Long.MIN_VALUE + ":" + Integer.MAX_VALUE);

        ChatBookmarkIndex index = new ChatBookmarkIndex(corrupt);
        assertEquals(0, index.get(10));
        assertEquals(Integer.MAX_VALUE, index.get(Long.MIN_VALUE));
        assertEquals(Set.of(Long.MIN_VALUE + ":" + Integer.MAX_VALUE), index.entries());

        Set<String> returned = index.entries();
        returned.clear();
        assertEquals(Integer.MAX_VALUE, index.get(Long.MIN_VALUE));

        Set<String> oversized = new HashSet<>();
        for (int id = 1; id <= ChatBookmarkIndex.LIMIT + 1; id++) oversized.add(id + ":10");
        assertTrue(new ChatBookmarkIndex(oversized).entries().isEmpty());

        assertFalse(index.remove(0, 1));
        assertFalse(index.remove(Long.MIN_VALUE, 0));
        assertFalse(index.remove(999, 1));
    }
}
