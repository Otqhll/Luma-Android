package org.telegram.lumaassistant;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Objects;

/** Screen-local reading positions; never serialized and discarded on an identity change. */
final class AssistantViewport {
    record Change(boolean rebuild, Integer restoreY) {}

    private static final Change NO_CHANGE = new Change(false, null);

    private final LinkedHashMap<Long, Integer> offsets = new LinkedHashMap<>(16, .75f, true);
    private long identity = Long.MIN_VALUE, active = Long.MIN_VALUE;
    private List<WorkerAssistantClient.Message> messages = Collections.emptyList();
    private String pending;

    /** Transcript snapshots reuse these immutable records. Equal wording may belong to another turn. */
    int droppedPrefix(WorkerAssistantClient.Message firstSurvivor) {
        if (firstSurvivor == null) return 0;
        for (int i = 0; i < messages.size(); i++) {
            if (messages.get(i) == firstSurvivor) return i;
        }
        return 0;
    }

    Change change(long user, boolean setup, long id, List<WorkerAssistantClient.Message> next, String nextPending,
                  int previousY) {
        if (identity != user) {
            offsets.clear();
            active = Long.MIN_VALUE;
            messages = Collections.emptyList();
            pending = null;
            identity = user;
        }
        List<WorkerAssistantClient.Message> incoming = next == null ? Collections.emptyList() : next;
        // IDs are positive and monotonically allocated independently by the chat and setup stores.
        long key = setup ? -id : id;
        boolean switched = key != active;
        if (!switched && incoming.equals(messages) && Objects.equals(nextPending, pending)) {
            return NO_CHANGE;
        }
        // Read before inserting so switching back to the oldest cached chat promotes it before eviction.
        Integer restore = switched ? offsets.get(key) : null;
        if (switched && active != Long.MIN_VALUE) {
            offsets.put(active, Math.max(0, previousY));
            if (offsets.size() > AssistantConversations.MAX_CONVERSATIONS + 1) {
                offsets.remove(offsets.keySet().iterator().next());
            }
        }
        active = key;
        messages = incoming.isEmpty() ? Collections.emptyList() : new ArrayList<>(incoming);
        pending = nextPending;
        return new Change(true, restore);
    }
}
