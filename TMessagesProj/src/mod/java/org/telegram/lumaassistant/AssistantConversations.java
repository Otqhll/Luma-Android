package org.telegram.lumaassistant;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;

/** In-memory conversation state for one online assistant screen/account, owned by the UI thread. */
public final class AssistantConversations {
    public static final int MAX_CONVERSATIONS = 12;
    static final int MAX_TURNS = 24;
    private static final int WIRE_HISTORY = 4;
    private static final int TITLE_CODE_POINTS = 44;

    public record Summary(long id, String title) {}

    private static final class Conversation {
        final ArrayDeque<WorkerAssistantClient.Message> messages = new ArrayDeque<>();
        String title = "";
        String draft = "";
    }

    private final LinkedHashMap<Long, Conversation> conversations = new LinkedHashMap<>();
    private long nextId = 1;
    private long activeId;

    public AssistantConversations() {
        create();
    }

    public long activeId() {
        return activeId;
    }

    /** Creates and selects a conversation, or returns zero without changing state at the cap. */
    public long create() {
        if (conversations.size() >= MAX_CONVERSATIONS) return 0;
        activeId = nextId++;
        conversations.put(activeId, new Conversation());
        return activeId;
    }

    public boolean select(long id) {
        if (!conversations.containsKey(id)) return false;
        activeId = id;
        return true;
    }

    public boolean delete(long id) {
        if (conversations.remove(id) == null) return false;
        if (id == activeId) {
            if (conversations.isEmpty()) create();
            else for (Long remaining : conversations.keySet()) activeId = remaining;
        }
        return true;
    }

    public List<Summary> summaries() {
        ArrayList<Summary> result = new ArrayList<>(conversations.size());
        for (var entry : conversations.entrySet()) {
            result.add(new Summary(entry.getKey(), entry.getValue().title));
        }
        Collections.reverse(result);
        return Collections.unmodifiableList(result);
    }

    public String draft() {
        return active().draft;
    }

    public void setDraft(String draft) {
        active().draft = draft == null ? "" : draft;
    }

    public void clearDrafts() {
        for (Conversation conversation : conversations.values()) conversation.draft = "";
    }

    /** Java trim misses non-breaking and other Unicode spaces commonly entered on phones. */
    static boolean hasPromptContent(CharSequence value) {
        if (value == null) return false;
        for (int i = 0; i < value.length();) {
            int cp = Character.codePointAt(value, i);
            if (!Character.isWhitespace(cp) && !Character.isSpaceChar(cp) && !isInvisibleOrControl(cp)
                    && (cp < 0x200b || cp > 0x200d) && cp != 0xfeff) {
                return true;
            }
            i += Character.charCount(cp);
        }
        return false;
    }

    public List<WorkerAssistantClient.Message> transcript() {
        return Collections.unmodifiableList(new ArrayList<>(active().messages));
    }

    /**
     * Immutable request for the active conversation only. Keep the last two complete
     * turns so the slice always starts at a user message, plus the new prompt.
     */
    public List<WorkerAssistantClient.Message> request(String newPrompt) {
        if (!hasPromptContent(newPrompt)) return Collections.emptyList();
        ArrayDeque<WorkerAssistantClient.Message> messages = active().messages;
        ArrayList<WorkerAssistantClient.Message> request = new ArrayList<>(WIRE_HISTORY + 1);
        int skip = Math.max(0, messages.size() - WIRE_HISTORY);
        for (WorkerAssistantClient.Message message : messages) {
            if (skip > 0) skip--;
            else request.add(message);
        }
        request.add(new WorkerAssistantClient.Message("user", newPrompt));
        return Collections.unmodifiableList(request);
    }

    /** Commits a successful pair to the original chat, never the currently selected chat by accident. */
    public boolean addTurn(long id, String prompt, String reply) {
        Conversation conversation = conversations.get(id);
        if (conversation == null || !hasPromptContent(prompt) || !hasPromptContent(reply)) return false;
        if (conversation.title.isEmpty()) conversation.title = makeTitle(prompt);
        if (conversation.messages.size() == MAX_TURNS * 2) {
            conversation.messages.removeFirst();
            conversation.messages.removeFirst();
        }
        conversation.messages.addLast(new WorkerAssistantClient.Message("user", prompt));
        conversation.messages.addLast(new WorkerAssistantClient.Message("assistant", reply));
        return true;
    }

    public void clearActive() {
        conversations.put(activeId, new Conversation());
    }

    /** Never reuses IDs, so a response from a previous screen session cannot write into this one. */
    public void reset() {
        conversations.clear();
        create();
    }

    private Conversation active() {
        return conversations.get(activeId);
    }

    private static boolean isInvisibleOrControl(int cp) {
        return Character.isISOControl(cp) || (cp >= 0xd800 && cp <= 0xdfff)
                || cp == 0x061c || cp == 0x200e || cp == 0x200f
                || (cp >= 0x202a && cp <= 0x202e) || (cp >= 0x2066 && cp <= 0x2069);
    }

    private static String makeTitle(String prompt) {
        StringBuilder title = new StringBuilder();
        int length = 0;
        boolean space = false;
        for (int i = 0; i < prompt.length();) {
            int cp = prompt.codePointAt(i);
            i += Character.charCount(cp);
            if (Character.isWhitespace(cp) || Character.isSpaceChar(cp)) {
                space = length > 0;
                continue;
            }
            if (isInvisibleOrControl(cp) || cp == 0x200b || cp == 0xfeff) continue;

            if (length + (space ? 2 : 1) > TITLE_CODE_POINTS) {
                title.append('…');
                break;
            }
            if (space) {
                title.append(' ');
                length++;
                space = false;
            }
            title.appendCodePoint(cp);
            length++;
        }
        return title.toString();
    }
}
