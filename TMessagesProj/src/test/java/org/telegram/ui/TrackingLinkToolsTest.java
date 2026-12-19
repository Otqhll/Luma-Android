package org.telegram.ui;

import org.junit.Test;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

public class TrackingLinkToolsTest {
    @Test
    public void preservesOrderEncodingDuplicatesAndFragment() {
        assertEquals("https://example.test/a%2Fb?tag=A%20B&id=7&id=8#info?f=2",
                TrackingLinkTools.withoutTracking("https://example.test/a%2Fb?utm_source=x&tag=A%20B&id=7&FbClId=a&id=8#info?f=2"));
        assertEquals("https://example.test/#map",
                TrackingLinkTools.withoutTracking("https://example.test/?utm_campaign=x&gclid=y#map"));
        assertEquals("HTTP://Example.test/path?unknown_utm=1&empty=&v=b%26c",
                TrackingLinkTools.withoutTracking("HTTP://Example.test/path?unknown_utm=1&utm_term=hi&empty=&v=b%26c"));
    }

    @Test
    public void preservesVisibleUnicodeHostAndPortWhenRemovingTracking() {
        assertEquals("https://пример.рф:8443/path?id=7#map",
                TrackingLinkTools.withoutTracking("https://пример.рф:8443/path?utm_source=x&id=7#map"));
        assertNull(TrackingLinkTools.withoutTracking("https://user@пример.рф/?utm_source=x"));
        assertNull(TrackingLinkTools.withoutTracking("https://пример.рф:not-a-port/?utm_source=x"));
        assertNull(TrackingLinkTools.withoutTracking("https://пример.рф/?utm_source=x&sig=123"));
    }

    @Test
    public void doesNotAlterUnsupportedSignedOrAmbiguousLinks() {
        assertNull(TrackingLinkTools.withoutTracking(null));
        assertNull(TrackingLinkTools.withoutTracking("tg://example.test/?utm_source=x"));
        assertNull(TrackingLinkTools.withoutTracking("https://user@example.test/?utm_source=x"));
        assertNull(TrackingLinkTools.withoutTracking("https://example.test/?utm_source=x;id=7"));
        assertNull(TrackingLinkTools.withoutTracking("https://example.test/?utm_source=x&sig=123"));
        assertNull(TrackingLinkTools.withoutTracking("https://example.test/?utm_medium=x&hmac=123"));
        assertNull(TrackingLinkTools.withoutTracking("https://example.test/?utm_source=x&X-Amz-Date=20260101"));
        assertNull(TrackingLinkTools.withoutTracking("https://example.test/?utm_source=x&%73ig=123"));
        assertNull(TrackingLinkTools.withoutTracking("https://example.test/?id=7#utm_source=x"));
        assertNull(TrackingLinkTools.withoutTracking("https://example.test/?utm_source=bad%value"));
    }
}
