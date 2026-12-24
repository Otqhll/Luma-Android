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

    @Test
    public void stripsSocialTrackingAndCleansLinksInText() {
        assertEquals("https://youtu.be/abc123",
                TrackingLinkTools.withoutTracking("https://youtu.be/abc123?si=xyz987"));
        assertEquals("https://instagram.com/reel/123/",
                TrackingLinkTools.withoutTracking("https://instagram.com/reel/123/?igsh=token123"));
        assertEquals("https://shop.test/item?id=5",
                TrackingLinkTools.withoutTracking("https://shop.test/item?id=5&ysclid=abc&ref=home"));
        assertEquals("Look https://youtu.be/abc, and https://example.test/?utm_source=x&id=1&sig=ok!",
                TrackingLinkTools.cleanLinksInText(
                        "Look https://youtu.be/abc?si=123, and https://example.test/?utm_source=x&id=1&sig=ok!"));
        assertNull(TrackingLinkTools.cleanLinksInText("No tracking links here https://example.test/?id=1"));
    }

    @Test
    public void ignoresGluedSchemePrefixesInText() {
        assertNull(TrackingLinkTools.cleanLinksInText("foohttps://example.test/?utm_source=1"));
        assertNull(TrackingLinkTools.cleanLinksInText("123http://example.test/?utm_source=1"));
        assertNull(TrackingLinkTools.cleanLinksInText("тестhttps://example.test/?utm_source=1"));
        assertNull(TrackingLinkTools.cleanLinksInText("e\u0301https://example.test/?utm_source=1"));
        assertNull(TrackingLinkTools.cleanLinksInText("foohttps://a.test/?next=https://b.test/?utm_source=1"));
        assertEquals("foohttps://a.test/?utm_source=1 and https://b.test/",
                TrackingLinkTools.cleanLinksInText("foohttps://a.test/?utm_source=1 and https://b.test/?utm_source=2"));
        assertEquals("https://a.test/ foohttps://b.test/?utm_source=2",
                TrackingLinkTools.cleanLinksInText("https://a.test/?utm_source=1 foohttps://b.test/?utm_source=2"));
    }

    @Test
    public void preservesBalancedParenthesesWhileStrippingOuterWrapperPunctuation() {
        assertEquals("https://en.wikipedia.org/wiki/Telegram_(software)",
                TrackingLinkTools.cleanLinksInText("https://en.wikipedia.org/wiki/Telegram_(software)?utm_source=x"));
        assertEquals("https://example.test/a_(1)",
                TrackingLinkTools.cleanLinksInText("https://example.test/a_(1)?utm_source=1"));
        assertEquals("(https://example.test/)",
                TrackingLinkTools.cleanLinksInText("(https://example.test/?utm_source=1)"));
        assertEquals("(https://en.wikipedia.org/wiki/Telegram_(software))",
                TrackingLinkTools.cleanLinksInText("(https://en.wikipedia.org/wiki/Telegram_(software)?utm_source=x)"));
        assertEquals("(https://example.test/?q=foo_(1)).",
                TrackingLinkTools.cleanLinksInText("(https://example.test/?utm_source=1&q=foo_(1))."));
        assertEquals("See https://example.test/?q=((nested))!",
                TrackingLinkTools.cleanLinksInText("See https://example.test/?utm_source=1&q=((nested))!"));
        assertEquals("[wiki](https://en.wikipedia.org/wiki/Telegram_(software))",
                TrackingLinkTools.cleanLinksInText("[wiki](https://en.wikipedia.org/wiki/Telegram_(software)?utm_source=x)"));
        assertEquals("[https://a.test/](https://b.test/)",
                TrackingLinkTools.cleanLinksInText("[https://a.test/?utm_source=1](https://b.test/?fbclid=2)"));
        assertEquals("<https://a.test/><https://b.test/>",
                TrackingLinkTools.cleanLinksInText("<https://a.test/?utm_source=1><https://b.test/?gclid=2>"));
        assertEquals("“https://example.test/”\u00a0https://youtu.be/abc?t=42…",
                TrackingLinkTools.cleanLinksInText("“https://example.test/?utm_source=1”\u00a0https://youtu.be/abc?si=xyz&t=42…"));
    }

    @Test
    public void handlesUnicodeQueryFragmentIpv6AndSignedOrClickIdParams() {
        assertEquals("https://пример.рф/путь?q=привет#якорь",
                TrackingLinkTools.withoutTracking("https://пример.рф/путь?utm_source=x&q=привет#якорь"));
        assertEquals("https://[2001:db8::1]:8443/path?id=9#top",
                TrackingLinkTools.withoutTracking("https://[2001:db8::1]:8443/path?utm_source=x&id=9#top"));
        assertNull(TrackingLinkTools.withoutTracking("https://пример\u200b.рф/?utm_source=x"));
        assertNull(TrackingLinkTools.withoutTracking("https://example.test/?utm_source=x&id_token=abc"));
        assertNull(TrackingLinkTools.withoutTracking("https://example.test/?utm_source=x&refresh_token=abc"));
        assertNull(TrackingLinkTools.withoutTracking("https://example.test/?utm_source=x&oauth_token=abc"));
        assertNull(TrackingLinkTools.withoutTracking("https://example.test/?utm_source=x&x-oss-signature=abc"));
        assertEquals("https://example.test/p?k=1",
                TrackingLinkTools.withoutTracking("https://example.test/p?ttclid=a&twclid=b&li_fat_id=c&epik=d&k=1"));
        assertNull(TrackingLinkTools.cleanLinksInText(null));
        assertNull(TrackingLinkTools.cleanLinksInText(""));
    }
}
