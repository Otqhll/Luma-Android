package org.telegram.messenger.forkgram;

import org.junit.Test;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class GiftCatalogTouchPolicyTest {
    @Test public void coalescesOnlyWritesForSameHashAndAccount() {
        GiftCatalogTouchPolicy first = new GiftCatalogTouchPolicy();
        GiftCatalogTouchPolicy other = new GiftCatalogTouchPolicy();
        assertTrue(first.shouldPersist(10, 0));
        assertFalse(first.shouldPersist(10, 60_000));
        assertFalse(first.shouldPersist(10, 599_999));
        assertTrue(first.shouldPersist(10, 600_000));
        assertTrue(other.shouldPersist(10, 600_001));
        assertTrue(first.shouldPersist(20, 600_001));
        assertFalse(first.shouldPersist(20, 600_002));
    }
}
