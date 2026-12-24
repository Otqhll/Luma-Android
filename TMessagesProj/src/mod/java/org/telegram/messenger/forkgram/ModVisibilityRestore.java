package org.telegram.messenger.forkgram;

import java.util.Collections;
import java.util.HashSet;
import java.util.Set;

/** Pure selection logic; the caller holds its storage lock from the read through the edit. */
final class ModVisibilityRestore {
    private ModVisibilityRestore() {}

    static boolean valid(String id) {
        if (id == null || id.length() > 128) return false;
        int offset = id.startsWith("item.") ? 5 : id.startsWith("section.") ? 8 : -1;
        if (offset < 0 || offset == id.length()) return false;
        for (int i = offset; i < id.length(); i++) {
            char c = id.charAt(i);
            if (!(c >= 'A' && c <= 'Z' || c >= 'a' && c <= 'z' || c >= '0' && c <= '9' || c == '_')) return false;
        }
        return true;
    }

    static Set<String> snapshot(Set<String> current, Set<String> known) {
        if (current == null || known == null || known.isEmpty() || current.isEmpty()) return Collections.emptySet();
        Set<String> saved = new HashSet<>();
        for (String id : known) if (valid(id) && current.contains(id)) saved.add(id);
        return Collections.unmodifiableSet(saved);
    }

    /** Null = no write. Unknown future IDs, including newer sections, always survive. */
    static Set<String> remaining(Set<String> current, Set<String> known, Set<String> shown, boolean singleSection) {
        if (current == null || known == null || known.isEmpty() || shown == null || shown.isEmpty()) return null;
        int sections = 0;
        for (String id : known) {
            if (!valid(id)) return null;
            if (id.startsWith("section.")) sections++;
        }
        if (sections == 0 || singleSection && sections != 1) return null;
        for (String id : shown) if (!valid(id) || !known.contains(id)) return null;
        for (String id : known) if (current.contains(id) != shown.contains(id)) return null;
        Set<String> remaining = new HashSet<>(current);
        remaining.removeAll(shown);
        return remaining;
    }
}
