package org.telegram.messenger.forkgram;

import org.junit.Test;
import java.util.Arrays;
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
}
