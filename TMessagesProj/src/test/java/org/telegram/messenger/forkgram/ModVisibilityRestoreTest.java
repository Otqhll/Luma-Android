package org.telegram.messenger.forkgram;

import org.junit.Test;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.Set;
import static org.junit.Assert.*;

public class ModVisibilityRestoreTest {
    private static Set<String> set(String... values) { return new HashSet<>(Arrays.asList(values)); }
    @Test public void catalogueRestoreKeepsUnknownRowsAndSectionsExactlyAsTheyAre() {
        Set<String> current=set("section.Chats","item.Normal","section.Version_10","item.Future");
        Set<String> known=set("section.Chats","section.Notifications","item.Normal");
        Set<String> shown=ModVisibilityRestore.snapshot(current,known);
        assertEquals(set("section.Chats","item.Normal"),shown);
        assertEquals(set("section.Version_10","item.Future"),ModVisibilityRestore.remaining(current,known,shown,false));
        assertEquals(4,current.size());
    }
    @Test public void snapshotIsReadOnlyAndDisconnectedFromSubsequentChanges() {
        Set<String> current=set("item.Normal"),known=set("section.Section","item.Normal");
        Set<String> snapshot=ModVisibilityRestore.snapshot(current,known);current.clear();
        assertEquals(set("item.Normal"),snapshot);
        try {snapshot.clear(); fail();} catch (UnsupportedOperationException expected) {}
    }
    @Test public void sectionAndCatalogueHaveDifferentScopes() {
        Set<String> known=set("section.Chats","section.Notifications","item.Normal"), current=set("item.Normal");
        assertNull(ModVisibilityRestore.remaining(current,known,current,true));
        assertTrue(ModVisibilityRestore.remaining(current,known,current,false).isEmpty());
    }
    @Test public void staleRestoreOrUnknownCallerInputNeverWrites() {
        Set<String> known=set("section.Chats","item.New","item.Existing"), shown=set("item.Existing");
        assertNull(ModVisibilityRestore.remaining(set("item.New","item.Existing"),known,shown,false));
        assertNull(ModVisibilityRestore.remaining(shown,set("item.Existing"),shown,false));
        assertNull(ModVisibilityRestore.remaining(shown,known,set("item.Unknown"),false));
        assertNull(ModVisibilityRestore.remaining(shown,set("section.Chats","other.App","item.Existing"),shown,false));
    }

    @Test
    public void validIdEnforcesPrefixCharacterSetAndLengthBounds() {
        assertTrue(ModVisibilityRestore.valid("section.ModChatTools"));
        assertTrue(ModVisibilityRestore.valid("item.Mod_123"));
        assertTrue(ModVisibilityRestore.valid("item." + "a".repeat(123)));

        assertFalse(ModVisibilityRestore.valid(null));
        assertFalse(ModVisibilityRestore.valid(""));
        assertFalse(ModVisibilityRestore.valid("item."));
        assertFalse(ModVisibilityRestore.valid("section."));
        assertFalse(ModVisibilityRestore.valid("other.ModChatTools"));
        assertFalse(ModVisibilityRestore.valid("item.Bad-Key"));
        assertFalse(ModVisibilityRestore.valid("item." + "a".repeat(124)));
    }

    @Test
    public void nullInputsAndNullElementsNeverThrowOrWrite() {
        Set<String> known = Set.of("section.Chats", "item.Normal");
        Set<String> shownWithNull = Collections.singleton(null);

        assertTrue(ModVisibilityRestore.snapshot(null, known).isEmpty());
        assertTrue(ModVisibilityRestore.snapshot(known, null).isEmpty());
        assertNull(ModVisibilityRestore.remaining(null, known, Set.of("item.Normal"), true));
        assertNull(ModVisibilityRestore.remaining(Set.of("item.Normal"), null, Set.of("item.Normal"), true));
        assertNull(ModVisibilityRestore.remaining(Set.of("item.Normal"), known, null, true));
        assertNull(ModVisibilityRestore.remaining(Set.of("item.Normal"), known, shownWithNull, true));
    }

    @Test
    public void singleSectionRestorePreservesOtherSectionsAndFutureRows() {
        Set<String> current = set("section.Chats", "item.FirstMessage", "item.OtherSection", "item.FutureRow");
        Set<String> sectionScope = set("section.Chats", "item.FirstMessage", "item.PeerId");
        Set<String> shown = ModVisibilityRestore.snapshot(current, sectionScope);
        assertEquals(set("section.Chats", "item.FirstMessage"), shown);
        assertEquals(
                set("item.OtherSection", "item.FutureRow"),
                ModVisibilityRestore.remaining(current, sectionScope, shown, true));
    }
}
