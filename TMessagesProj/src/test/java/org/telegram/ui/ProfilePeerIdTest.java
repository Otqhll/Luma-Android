package org.telegram.ui;

import org.junit.Test;

import static org.junit.Assert.assertEquals;

public class ProfilePeerIdTest {
    @Test public void usersAndGroupsHaveOppositeSigns() {
        assertEquals(42, ProfilePeerId.user(42));
        assertEquals(-42, ProfilePeerId.chat(42, false, false));
        assertEquals(0xffffffffffL, ProfilePeerId.user(0xffffffffffL));
        assertEquals(-999_999_999_999L, ProfilePeerId.chat(999_999_999_999L, false, false));
        assertEquals(0, ProfilePeerId.chat(1_000_000_000_000L, false, false));
        assertEquals(0, ProfilePeerId.user(0x10000000000L));
    }

    @Test public void channelsAndMonoforumsSkipTheSecretChatRange() {
        assertEquals(-1_000_000_000_042L, ProfilePeerId.chat(42, true, false));
        assertEquals(-1_997_852_516_352L, ProfilePeerId.chat(997_852_516_352L, true, false));
        assertEquals(0, ProfilePeerId.chat(997_852_516_353L, true, false));
        assertEquals(0, ProfilePeerId.chat(1_002_147_483_648L, true, true));
        assertEquals(-2_002_147_483_649L, ProfilePeerId.chat(1_002_147_483_649L, true, true));
        assertEquals(-4_000_000_000_000L, ProfilePeerId.chat(3_000_000_000_000L, true, true));
        assertEquals(0, ProfilePeerId.chat(3_000_000_000_001L, true, true));
    }

    @Test public void rejectsInvalidInputWithoutOverflow() {
        for (long id : new long[]{0, -1, Long.MIN_VALUE, Long.MAX_VALUE}) {
            assertEquals(0, ProfilePeerId.user(id));
            assertEquals(0, ProfilePeerId.chat(id, false, false));
            assertEquals(0, ProfilePeerId.chat(id, true, false));
            assertEquals(0, ProfilePeerId.chat(id, true, true));
        }
    }
}
