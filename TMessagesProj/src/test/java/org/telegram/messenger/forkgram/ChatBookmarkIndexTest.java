package org.telegram.messenger.forkgram;

import static org.junit.Assert.*;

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
    }
}
