package org.telegram.lumaassistant;

import org.junit.Test;
import java.util.List;
import static org.junit.Assert.*;

public class AssistantViewportTest {
    private static final List<WorkerAssistantClient.Message> THREAD = List.of(
            new WorkerAssistantClient.Message("user", "sample"), new WorkerAssistantClient.Message("assistant", "reply"));

    @Test public void modeAndIdentityHaveIndependentReadingPositions() {
        AssistantViewport view = new AssistantViewport();
        assertNull(view.change(17, false, 1, THREAD, null, 0).restoreY());
        assertNull(view.change(17, true, 1, THREAD, null, 80).restoreY());
        assertEquals(Integer.valueOf(80), view.change(17, false, 1, THREAD, null, 31).restoreY());
        assertEquals(Integer.valueOf(31), view.change(17, true, 1, THREAD, null, 105).restoreY());
        // Deliberately reuse both local IDs and identical transcript on a different account.
        AssistantViewport.Change other = view.change(32, true, 1, THREAD, null, 115);
        assertTrue(other.rebuild());
        assertNull(other.restoreY());
        assertNull(view.change(32, false, 1, THREAD, null, 29).restoreY());
        assertNull(view.change(17, false, 1, THREAD, null, 50).restoreY());
    }

    @Test public void redrawOnlyWhenConversationOrItsContentsChange() {
        AssistantViewport view = new AssistantViewport();
        assertTrue(view.change(10, false, 1, THREAD, null, 0).rebuild());
        assertFalse(view.change(10, false, 1, List.copyOf(THREAD), null, 40).rebuild());
        assertTrue(view.change(10, false, 1, THREAD, "draft", 40).rebuild());
        assertFalse(view.change(10, false, 1, THREAD, "draft", 40).rebuild());
        assertTrue(view.change(10, false, 1, THREAD, null, 40).rebuild());
        assertTrue(view.change(10, false, 1, List.of(), null, 40).rebuild());
        assertNull(view.change(10, false, 2, List.of(), null, 50).restoreY());
    }

    @Test public void droppedPrefixUsesIdentityNotIdenticalWording() {
        AssistantViewport view = new AssistantViewport();
        var copy = new WorkerAssistantClient.Message("user", "sample");
        view.change(17, true, 1, List.of(THREAD.get(0), THREAD.get(1), copy), null, 0);
        assertEquals(2, view.droppedPrefix(copy));
        assertEquals(0, view.droppedPrefix(THREAD.get(0)));
        assertEquals(0, view.droppedPrefix(new WorkerAssistantClient.Message("user", "sample")));
    }

    @Test public void forgetOldDeletedChatsRatherThanAccumulatingOffsets() {
        AssistantViewport view = new AssistantViewport();
        for (long id = 1; id <= AssistantConversations.MAX_CONVERSATIONS + 4; id++) {
            view.change(1, false, id, THREAD, null, (int) id);
        }
        assertNull(view.change(1, false, 1, THREAD, null, 29).restoreY());
    }

    @Test public void switchingBackToOldestCachedChatAtCapacityRestoresItsOffset() {
        AssistantViewport view = new AssistantViewport();
        int cap = AssistantConversations.MAX_CONVERSATIONS + 1;
        for (long id = 1; id <= cap + 1; id++) {
            view.change(1, false, id, THREAD, null, (int) id * 10);
        }
        AssistantViewport.Change backToOldest = view.change(1, false, 1, THREAD, null, 999);
        assertTrue(backToOldest.rebuild());
        assertEquals(Integer.valueOf(20), backToOldest.restoreY());
        assertNull(view.change(1, false, 2, THREAD, null, 50).restoreY());
    }

    @Test public void defensiveSnapshotAndNegativeOffsetClampingAndNullSafety() {
        AssistantViewport view = new AssistantViewport();
        java.util.ArrayList<WorkerAssistantClient.Message> mutable = new java.util.ArrayList<>(THREAD);
        assertTrue(view.change(5, false, 1, mutable, null, -25).rebuild());
        mutable.clear();
        assertTrue(view.change(5, false, 1, mutable, null, 0).rebuild());
        assertTrue(view.change(5, false, 2, null, null, -25).rebuild());
        assertEquals(Integer.valueOf(0), view.change(5, false, 1, THREAD, null, 15).restoreY());
        assertEquals(0, view.droppedPrefix(null));
    }
}
