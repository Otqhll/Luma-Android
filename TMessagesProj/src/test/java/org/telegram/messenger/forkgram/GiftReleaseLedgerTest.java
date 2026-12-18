package org.telegram.messenger.forkgram;

import org.junit.Test;
import java.util.HashSet;
import java.util.Set;

import static org.junit.Assert.*;

public class GiftReleaseLedgerTest {
    @Test public void initialCatalogIsSilentAndAnEmptyReplyNeverSetsTheBaseline() {
        GiftReleaseLedger s = new GiftReleaseLedger(null);
        s.offer(0, true, true);
        assertFalse(s.shouldSave());
        s.offer(72, true, true);
        assertTrue(s.shouldSave());
        assertEquals(0, s.newCount);
    }

    @Test public void requiresNewBadgeAndAvailablePreviouslyUnseenTypeOnlyOnce() {
        GiftReleaseLedger s = new GiftReleaseLedger(set("1"));
        s.offer(1, true, true);         // old
        s.offer(2, false, true);        // unmarked old type reappeared
        s.offer(3, true, false);        // sold out
        s.offer(3, true, true);         // restock
        s.offer(4, true, true);         // genuinely new type
        s.offer(4, true, true);
        assertEquals(1, s.newCount);
        assertEquals(set("1","2","3","4"), s.history);
        GiftReleaseLedger next = new GiftReleaseLedger(s.history);
        next.offer(2, true, true);      // metadata changed
        next.offer(4, true, true);      // duplicate after restart
        assertFalse(next.shouldSave());
        assertEquals(0, next.newCount);
    }

    @Test public void disappearingTypesRemainSeenAndConcurrentAccountsAreIndependent() {
        GiftReleaseLedger a = new GiftReleaseLedger(set("31"));
        GiftReleaseLedger b = new GiftReleaseLedger(set("72"));
        a.offer(4, false, true);
        a = new GiftReleaseLedger(a.history);
        a.offer(31, true, true);
        b.offer(31, true, true);
        assertEquals(0, a.newCount);
        assertEquals(1, b.newCount);
    }

    @Test public void directSalesOnly() {
        for (int mask = 0; mask < 128; mask++) {
            boolean auction = (mask & 1) != 0, sold = (mask & 2) != 0, empty = (mask & 4) != 0;
            boolean capped = (mask & 8) != 0, noPremium = (mask & 16) != 0, locked = (mask & 32) != 0;
            boolean notPriced = (mask & 64) != 0;
            assertEquals("constraints " + mask,mask == 0, GiftReleaseLedger.available(auction, sold, true,
                    empty ? 0 : 1, true, capped ? 0 : 1, true, !noPremium, locked ? 301 : 300, 300, notPriced ? 0 : 1));
        }
        assertTrue(GiftReleaseLedger.available(false,false,false,0,false,0,false,false,0,20,1));
    }

    @Test public void aFullHistoryNeverEvictsAnOldGiftAndReannouncesIt() {
        Set<String> history = new HashSet<>();
        for (int i=1;i<=GiftReleaseLedger.LIMIT;i++) history.add(String.valueOf(i));
        GiftReleaseLedger s = new GiftReleaseLedger(history);
        s.offer(1, true, true);
        s.offer(GiftReleaseLedger.LIMIT + 1, true, true);
        assertEquals(0, s.newCount);
        assertFalse(s.shouldSave());
        assertEquals(GiftReleaseLedger.LIMIT, s.history.size());
    }

    @Test public void doesNotMutateSharedPreferencesOwnedSetAndSupports64BitIdentifiers() {
        Set<String> prior = set("1");
        GiftReleaseLedger s = new GiftReleaseLedger(prior);
        s.offer(Long.MIN_VALUE, true, true); s.offer(Long.MAX_VALUE, true, true);
        assertEquals(set("1"), prior); assertEquals(2, s.newCount);
    }

    @Test public void floodWaitParsingIsStrictAndCannotOverflow() {
        assertEquals(86400000L,GiftReleaseLedger.waitMillis("FLOOD_WAIT_86400"));
        assertEquals(300000L,GiftReleaseLedger.waitMillis("FLOOD_PREMIUM_WAIT_300"));
        assertEquals(Integer.MAX_VALUE * 1000L,GiftReleaseLedger.waitMillis("FLOOD_WAIT_999999999999999999999"));
        for (String e : new String[]{null,"","SOME_40","FLOOD_WAIT_","FLOOD_WAIT_-3","FLOOD_WAIT_1h","FLOOD_WAIT_0"})
            assertEquals(0L,GiftReleaseLedger.waitMillis(e));
    }

    @Test public void delayedCallbackRequiresSameSlotSameOwnerAndSameOptIn() {
        for (int slot = 0; slot < 4; slot++) for (int owner = 0; owner <= 2; owner++) for (int epoch = 0; epoch < 3; epoch++) {
            boolean expected = slot == 1 && owner == 2 && epoch == 1;
            assertEquals(expected, GiftReleaseLedger.sameConsent(1,2L,1,slot,(long) owner,epoch));
        }
        assertFalse(GiftReleaseLedger.sameConsent(0,0,1,0,0,1));
    }

    @Test public void aGiftFirstSeenLockedIsNotMistakenForANewReleaseWhenUnlocked() {
        GiftReleaseLedger s = new GiftReleaseLedger(set("1"));
        s.offer(5,true,GiftReleaseLedger.available(false,false,false,0,false,0,false,false,120,100,10));
        assertEquals(0,s.newCount);
        s = new GiftReleaseLedger(s.history);
        s.offer(5,true,GiftReleaseLedger.available(false,false,false,0,false,0,false,false,120,121,10));
        s.offer(6,true,true);
        assertEquals(1,s.newCount);
        assertTrue(s.history.contains("6"));
    }

    private static Set<String> set(String... ids) {
        return new HashSet<>(java.util.Arrays.asList(ids));
    }
}
