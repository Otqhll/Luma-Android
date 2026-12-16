package org.telegram.ui;

import static org.junit.Assert.*;
import org.junit.Test;

public class GiftLinkTest {
    @Test public void acceptOnlyCollectibleIdOrCanonicalLink() {
        for (String text : new String[]{"Sample-123", " t.me/nft/Sample-123 ", "https://t.me/nft/Sample-123/"}) {
            assertEquals("Sample-123", GiftLink.slug(text));
        }
    }

    @Test public void neverSendAnArbitraryAddressOrFreeText() {
        for (String text : new String[]{"@myname", "My Name", "", null, "Sample-0", "https://site.test/nft/Sample-1",
                "https://t.me/nft/Sample-1?other=x", "https://t.me/other/Sample-123", "a".repeat(130) + "-2"}) {
            assertNull(GiftLink.slug(text));
        }
    }
}
