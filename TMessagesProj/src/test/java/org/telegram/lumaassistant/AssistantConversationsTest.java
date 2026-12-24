package org.telegram.lumaassistant;

import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import static org.junit.Assert.*;

public class AssistantConversationsTest {
    @Test
    public void separateChatsRetainTheirOwnReplies() {
        AssistantConversations chats = new AssistantConversations();
        long first = chats.activeId();
        assertTrue(chats.addTurn(first, "one", "first reply"));
        long second = chats.create();
        assertTrue(chats.transcript().isEmpty());
        assertTrue(chats.addTurn(second, "two", "second reply"));
        assertTrue(chats.select(first));
        assertEquals(Arrays.asList("one", "first reply", "next"),
                contents(chats.request("next")));
        assertTrue(chats.select(second));
        assertEquals(Arrays.asList("two", "second reply"), contents(chats.transcript()));
        assertEquals(second, chats.summaries().get(0).id());
    }

    @Test
    public void remoteHistoryOnlyContainsTwoNewestFullTurns() {
        AssistantConversations chats = new AssistantConversations();
        for (int i = 0; i < 5; i++) assertTrue(chats.addTurn(chats.activeId(), "u" + i, "a" + i));
        assertEquals(10, chats.transcript().size());
        List<WorkerAssistantClient.Message> request = chats.request("new");
        assertEquals(Arrays.asList("u3", "a3", "u4", "a4", "new"), contents(request));
        assertEquals("user", request.get(0).role());
        assertEquals("assistant", request.get(1).role());
        assertEquals("user", request.get(4).role());
    }

    @Test
    public void responseCanOnlyWriteToItsOriginalChat() {
        AssistantConversations chats = new AssistantConversations();
        long old = chats.activeId();
        long current = chats.create();
        assertTrue(chats.addTurn(old, "old user", "old reply"));
        assertTrue(chats.transcript().isEmpty());
        assertEquals(current, chats.activeId());
        assertTrue(chats.delete(old));
        assertFalse(chats.addTurn(old, "old user", "late reply"));
        assertFalse(chats.select(old));
    }

    @Test
    public void resetInvalidatesAllPreviousChatIds() {
        AssistantConversations chats = new AssistantConversations();
        long first = chats.activeId();
        long second = chats.create();
        assertTrue(chats.addTurn(second, "question", "answer"));
        chats.reset();
        assertEquals(1, chats.summaries().size());
        assertTrue(chats.transcript().isEmpty());
        assertFalse(chats.select(first));
        assertFalse(chats.addTurn(second, "question", "late reply"));
        assertTrue(chats.activeId() > second);
    }

    @Test
    public void clearingOneChatDoesNotClearAnother() {
        AssistantConversations chats = new AssistantConversations();
        long first = chats.activeId();
        assertTrue(chats.addTurn(first, "one", "answer"));
        long second = chats.create();
        assertTrue(chats.addTurn(second, "two", "reply"));
        chats.clearActive();
        assertEquals(second, chats.activeId());
        assertTrue(chats.transcript().isEmpty());
        assertEquals("", chats.summaries().get(0).title());
        assertTrue(chats.select(first));
        assertEquals(Arrays.asList("one", "answer"), contents(chats.transcript()));
    }

    @Test
    public void enforcesCapacityWithoutEvictionAndAlwaysKeepsAnActiveChat() {
        AssistantConversations chats = new AssistantConversations();
        long first = chats.activeId();
        for (int i = 1; i < AssistantConversations.MAX_CONVERSATIONS; i++) assertTrue(chats.create() > 0);
        long current = chats.activeId();
        assertEquals(0, chats.create());
        assertEquals(current, chats.activeId());
        assertTrue(chats.select(first));
        for (var summary : chats.summaries()) assertTrue(chats.delete(summary.id()));
        assertEquals(1, chats.summaries().size());
        assertTrue(chats.activeId() > current);
    }

    @Test
    public void transcriptBoundKeepsFullPairsAndOriginalTitle() {
        AssistantConversations chats = new AssistantConversations();
        for (int i = 0; i < AssistantConversations.MAX_TURNS + 3; i++) {
            assertTrue(chats.addTurn(chats.activeId(), "u" + i, "a" + i));
        }
        assertEquals(AssistantConversations.MAX_TURNS * 2, chats.transcript().size());
        assertEquals("u3", chats.transcript().get(0).content());
        assertEquals("a3", chats.transcript().get(1).content());
        assertEquals("u0", chats.summaries().get(0).title());
    }

    @Test
    public void disablesIncompleteTurnsAndTrimsTheTitleAtCodePointEdges() {
        AssistantConversations chats = new AssistantConversations();
        long id = chats.activeId();
        assertFalse(chats.addTurn(id, "question", " "));
        assertFalse(chats.addTurn(id, null, "answer"));
        assertTrue(chats.request(" ").isEmpty());
        StringBuilder chars = new StringBuilder(" \u202eПривет\n\t");
        for (int i = 0; i < 50; i++) chars.append("🌟");
        assertTrue(chats.addTurn(id, chars.toString(), "answer"));
        String title = chats.summaries().get(0).title();
        assertTrue(title.startsWith("Привет 🌟"));
        assertTrue(title.endsWith("🌟…"));
        assertEquals(45, title.codePointCount(0, title.length()));
        assertEquals(chars.toString(), chats.transcript().get(0).content());
    }

    @Test
    public void snapshotsAreImmutableAndUnchangedByLaterReplies() {
        AssistantConversations chats = new AssistantConversations();
        List<WorkerAssistantClient.Message> request = chats.request("hello");
        try {
            request.clear();
            fail("request is mutable");
        } catch (UnsupportedOperationException expected) {
            // Expected.
        }
        chats.addTurn(chats.activeId(), "hello", "world");
        chats.reset();
        assertEquals(Arrays.asList("hello"), contents(request));
    }

    @Test
    public void draftsAreIsolatedByChatAndNeverEnterRemoteHistory() {
        AssistantConversations chats = new AssistantConversations();
        long first = chats.activeId();
        chats.setDraft("private draft one");
        long second = chats.create();
        assertEquals("", chats.draft());
        chats.setDraft("other draft");
        assertTrue(chats.select(first));
        assertEquals("private draft one", chats.draft());
        assertEquals(Arrays.asList("sent prompt"), contents(chats.request("sent prompt")));
        assertTrue(chats.select(second));
        assertEquals("other draft", chats.draft());
        chats.clearDrafts();
        assertEquals("", chats.draft());
        assertTrue(chats.select(first));
        assertEquals("", chats.draft());
    }

    @Test
    public void rejectsUnicodeSpaceOnlyPromptsAndAnswers() {
        AssistantConversations chats = new AssistantConversations();
        String unicodeSpaces = "\u00a0\u2003\u202f";
        assertFalse(AssistantConversations.hasPromptContent(unicodeSpaces));
        assertTrue(chats.request(unicodeSpaces).isEmpty());
        assertFalse(chats.addTurn(chats.activeId(), "question", unicodeSpaces));
        assertTrue(AssistantConversations.hasPromptContent(unicodeSpaces + "ответ"));
    }

    @Test
    public void rejectsControlBidiBomAndUnpairedSurrogateOnlyInputsAndCleansTitles() {
        for (String invisible : new String[]{
                "\u202e\u200e\u200f\u061c", "\u0000\u0007\u001f", "\u200b\u200c\u200d\ufeff",
                "\ud800", "\udc00\ud800"
        }) {
            assertFalse(AssistantConversations.hasPromptContent(invisible));
            AssistantConversations chats = new AssistantConversations();
            assertFalse(chats.addTurn(chats.activeId(), invisible, "answer"));
            assertTrue(chats.request(invisible).isEmpty());
        }

        AssistantConversations chats = new AssistantConversations();
        long id = chats.activeId();
        assertTrue(chats.addTurn(id, "\ufeff\u200b👨‍💻  настройки\ud800  Luma", "готово"));
        assertEquals("👨‍💻 настройки Luma", chats.summaries().get(0).title());

        AssistantConversations edgeTitle = new AssistantConversations();
        String exact43PlusSpace = "a".repeat(43) + " bc";
        assertTrue(edgeTitle.addTurn(edgeTitle.activeId(), exact43PlusSpace, "ok"));
        assertEquals("a".repeat(43) + "…", edgeTitle.summaries().get(0).title());
    }

    @Test
    public void deletingActiveOrNonActiveChatUpdatesSelectionPredictably() {
        AssistantConversations chats = new AssistantConversations();
        long first = chats.activeId();
        long second = chats.create();
        long third = chats.create();
        assertTrue(chats.delete(first));
        assertEquals(third, chats.activeId());
        assertTrue(chats.delete(third));
        assertEquals(second, chats.activeId());
        assertFalse(chats.delete(second + 99));
        assertTrue(chats.delete(second));
        assertEquals(1, chats.summaries().size());
        assertTrue(chats.activeId() > third);
    }

    private static List<String> contents(List<WorkerAssistantClient.Message> messages) {
        ArrayList<String> contents = new ArrayList<>();
        for (WorkerAssistantClient.Message message : messages) contents.add(message.content());
        return contents;
    }
}
