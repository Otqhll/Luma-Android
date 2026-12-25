package org.telegram.messenger.forkgram;

import org.junit.Test;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLConnection;
import java.net.URLStreamHandler;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.Assert.*;

public class LumaReleaseCheckerTest {
    private static final String SAMPLE_JSON = "{\n"
            + "  \"tag_name\": \"luma-arm64-b38\",\n"
            + "  \"name\": \"Luma ARM64 #38\",\n"
            + "  \"published_at\": \"2026-12-20T07:46:07Z\",\n"
            + "  \"html_url\": \"https://github.com/Otqhll/Luma-Android/releases/tag/luma-arm64-b38\",\n"
            + "  \"body\": \"## Luma ARM64 (#38)\\n\\n**Signed** `Luma-arm64-v8a.apk`\",\n"
            + "  \"assets\": [\n"
            + "    {\n"
            + "      \"name\": \"Luma-arm64-v8a.apk\",\n"
            + "      \"size\": 48946157,\n"
            + "      \"browser_download_url\": \"https://github.com/Otqhll/Luma-Android/releases/download/luma-arm64-b38/Luma-arm64-v8a.apk\"\n"
            + "    }\n"
            + "  ]\n"
            + "}";

    @Test
    public void parsesTrustedReleaseAndComparesBuildNumbers() {
        LumaReleaseChecker.ReleaseInfo info = LumaReleaseChecker.parseLatestRelease(SAMPLE_JSON);
        assertNotNull(info);
        assertEquals("luma-arm64-b38", info.tagName);
        assertEquals(38, info.buildNumber);
        assertEquals("Luma ARM64 #38", info.title);
        assertEquals("2026-12-20", info.publishedAt);
        assertEquals("46.7 MB", LumaReleaseChecker.formatSizeMb(info.apkSizeBytes));
        assertTrue(info.notes.startsWith("Luma ARM64 (#38)"));
        assertFalse(info.notes.contains("**"));
        assertFalse(info.notes.contains("`"));
        assertTrue(LumaReleaseChecker.isAllowedUrl(info.downloadUrl));

        assertTrue(LumaReleaseChecker.isNewerBuild(37, info));
        assertFalse(LumaReleaseChecker.isNewerBuild(38, info));
        assertFalse(LumaReleaseChecker.isNewerBuild(39, info));
        assertFalse(LumaReleaseChecker.isNewerBuild(0, info));
        assertFalse(LumaReleaseChecker.isNewerBuild(37, null));
    }

    @Test
    public void rejectsUntrustedUrlsAndMalformedPayloads() {
        assertNull(LumaReleaseChecker.parseLatestRelease(""));
        assertNull(LumaReleaseChecker.parseLatestRelease("[]"));
        assertNull(LumaReleaseChecker.parseLatestRelease("{bad json"));

        String evilPage = SAMPLE_JSON.replace("https://github.com/Otqhll/Luma-Android/releases/tag/", "https://evil.example/releases/tag/");
        assertNull(LumaReleaseChecker.parseLatestRelease(evilPage));

        String evilAsset = SAMPLE_JSON.replace(
                "https://github.com/Otqhll/Luma-Android/releases/download/",
                "https://evil.example/download/");
        LumaReleaseChecker.ReleaseInfo info = LumaReleaseChecker.parseLatestRelease(evilAsset);
        assertNotNull(info);
        assertEquals("", info.downloadUrl);
        assertEquals(0L, info.apkSizeBytes);

        assertFalse(LumaReleaseChecker.isAllowedUrl("https://github.com/Otqhll/Luma-Android/releases/../evil"));
        assertFalse(LumaReleaseChecker.isAllowedUrl("https://github.com/Otqhll/Luma-Android/releases/@evil"));
        assertEquals(-1, LumaReleaseChecker.parseBuildNumber("v1.2.3"));
        assertEquals(-1, LumaReleaseChecker.parseBuildNumber("luma-arm64-b0"));
        assertEquals("", LumaReleaseChecker.formatSizeMb(0));
    }

    @Test
    public void truncatesVeryLongReleaseNotes() {
        String longNotes = "a".repeat(900);
        String cleaned = LumaReleaseChecker.cleanNotes(longNotes);
        assertEquals(500, cleaned.length());
        assertTrue(cleaned.endsWith("…"));
    }

    @Test
    public void rejectsDraftAndPrereleasePayloads() {
        assertNull(LumaReleaseChecker.parseLatestRelease(withRootField("\"draft\": true")));
        assertNull(LumaReleaseChecker.parseLatestRelease(withRootField("\"prerelease\": true")));
        assertNull(LumaReleaseChecker.parseLatestRelease(withRootField("\"draft\": \"true\"")));
        assertNull(LumaReleaseChecker.parseLatestRelease(withRootField("\"prerelease\": \"true\"")));

        LumaReleaseChecker.ReleaseInfo stable = LumaReleaseChecker.parseLatestRelease(
                withRootField("\"draft\": false,\n  \"prerelease\": false"));
        assertNotNull(stable);
        assertEquals("luma-arm64-b38", stable.tagName);

        String nonStringTag = SAMPLE_JSON.replace("\"tag_name\": \"luma-arm64-b38\"", "\"tag_name\": true");
        assertNull(LumaReleaseChecker.parseLatestRelease(nonStringTag));
    }

    @Test
    public void hardensIsAllowedUrlAgainstAuthorityAndControlTricks() {
        assertTrue(LumaReleaseChecker.isAllowedUrl(LumaReleaseChecker.RELEASES_PAGE_URL));
        assertTrue(LumaReleaseChecker.isAllowedUrl(
                "https://github.com/Otqhll/Luma-Android/releases/download/luma-arm64-b38/Luma-arm64-v8a.apk"));

        assertFalse(LumaReleaseChecker.isAllowedUrl(null));
        assertFalse(LumaReleaseChecker.isAllowedUrl(""));
        assertFalse(LumaReleaseChecker.isAllowedUrl("http://github.com/Otqhll/Luma-Android/releases/latest"));
        assertFalse(LumaReleaseChecker.isAllowedUrl("https://github.com/Otqhll/Luma-Android/releases/latest "));
        assertFalse(LumaReleaseChecker.isAllowedUrl("https://github.com/Otqhll/Luma-Android/releases/la\ttest"));
        assertFalse(LumaReleaseChecker.isAllowedUrl("https://github.com/Otqhll/Luma-Android/releases/la\ntest"));
        assertFalse(LumaReleaseChecker.isAllowedUrl("https://github.com/Otqhll/Luma-Android/releases/la\u00A0test"));
        assertFalse(LumaReleaseChecker.isAllowedUrl("https://github.com/Otqhll/Luma-Android/releases/la\u0000test"));
        assertFalse(LumaReleaseChecker.isAllowedUrl("https://github.com/Otqhll/Luma-Android/releases/la\u007ftest"));
        assertFalse(LumaReleaseChecker.isAllowedUrl("https://github.com/Otqhll/Luma-Android/releases/\\evil"));
        assertFalse(LumaReleaseChecker.isAllowedUrl("https://github.com/Otqhll/Luma-Android/releases/%5cevil"));
        assertFalse(LumaReleaseChecker.isAllowedUrl("https://github.com/Otqhll/Luma-Android/releases/latest#evil"));
        assertFalse(LumaReleaseChecker.isAllowedUrl("https://github.com/Otqhll/Luma-Android/releases/latest%23evil"));
        assertFalse(LumaReleaseChecker.isAllowedUrl("https://github.com/Otqhll/Luma-Android/releases/latest%40evil"));
        assertFalse(LumaReleaseChecker.isAllowedUrl("https://github.com/Otqhll/Luma-Android/releases/%2e%2e/evil"));
        assertFalse(LumaReleaseChecker.isAllowedUrl("https://github.com/Otqhll/Luma-Android/releases/./evil"));
        assertFalse(LumaReleaseChecker.isAllowedUrl("https://github.com/Otqhll/Luma-Android/releases//evil"));
        assertFalse(LumaReleaseChecker.isAllowedUrl("https://github.com/Otqhll/Luma-Android/releases/%2fevil"));
        assertFalse(LumaReleaseChecker.isAllowedUrl("https://github.com/Otqhll/Luma-Android/releases/latest%0aevil"));
        assertFalse(LumaReleaseChecker.isAllowedUrl("https://github.com/Otqhll/Luma-Android/releases/latest%00"));
        assertFalse(LumaReleaseChecker.isAllowedUrl("https://github.com/Otqhll/Luma-Android/releases/latest%20evil"));
        assertFalse(LumaReleaseChecker.isAllowedUrl("https://github.com/Otqhll/Luma-Android/releases/latest%"));
        assertFalse(LumaReleaseChecker.isAllowedUrl("https://github.com:443/Otqhll/Luma-Android/releases/latest"));
        assertFalse(LumaReleaseChecker.isAllowedUrl("https://github.com@evil.example/Otqhll/Luma-Android/releases/latest"));
        assertFalse(LumaReleaseChecker.isAllowedUrl("https://github.com.evil.example/Otqhll/Luma-Android/releases/latest"));
    }

    @Test
    public void unwrapsMarkdownLinksAndTruncatesOnValidUtf16Boundaries() {
        String raw = "## Heading\n\nSee [Release Notes](https://github.com/Otqhll/Luma-Android/releases/tag/b38) "
                + "and [Wiki](https://en.wikipedia.org/wiki/Android_(operating_system)) "
                + "plus [**APK**](https://github.com/Otqhll/Luma-Android/releases/download/b38/a.apk).";
        assertEquals("Heading\n\nSee Release Notes and Wiki plus APK.", LumaReleaseChecker.cleanNotes(raw));

        String unclosed = "[WIP] Keep [broken](https://example.com\nnext (line)";
        assertEquals(unclosed, LumaReleaseChecker.cleanNotes(unclosed));

        String boundaryEmoji = "a".repeat(498) + "🚀" + "b".repeat(10);
        String truncated = LumaReleaseChecker.cleanNotes(boundaryEmoji);
        assertEquals("a".repeat(498) + "…", truncated);
        assertEquals(499, truncated.length());
        assertFalse(Character.isHighSurrogate(truncated.charAt(truncated.length() - 2)));

        String allEmojis = "🚀".repeat(300);
        String emojiTruncated = LumaReleaseChecker.cleanNotes(allEmojis);
        assertTrue(emojiTruncated.endsWith("…"));
        assertTrue(emojiTruncated.length() <= 500);
        for (int i = 0; i < emojiTruncated.length(); i++) {
            char c = emojiTruncated.charAt(i);
            if (Character.isHighSurrogate(c)) {
                assertTrue("Unpaired high surrogate at " + i,
                        i + 1 < emojiTruncated.length() && Character.isLowSurrogate(emojiTruncated.charAt(i + 1)));
            }
            if (Character.isLowSurrogate(c)) {
                assertTrue("Unpaired low surrogate at " + i,
                        i > 0 && Character.isHighSurrogate(emojiTruncated.charAt(i - 1)));
            }
        }
    }

    @Test
    public void guardsMalformedAssetSizesWithoutFailingReleaseParse() {
        String[] weirdSizes = {
                "\"size\": \"unknown\"",
                "\"size\": \"48946157\"",
                "\"size\": true",
                "\"size\": {}",
                "\"size\": []",
                "\"size\": null",
                "\"size\": -1024"
        };
        for (String replacement : weirdSizes) {
            String json = SAMPLE_JSON.replace("\"size\": 48946157", replacement);
            LumaReleaseChecker.ReleaseInfo info = LumaReleaseChecker.parseLatestRelease(json);
            assertNotNull("Failed for " + replacement, info);
            assertFalse("Expected downloadUrl preserved for " + replacement, info.downloadUrl.isEmpty());
            assertEquals("Expected 0 size for " + replacement, 0L, info.apkSizeBytes);
        }

        String hugeJson = SAMPLE_JSON.replace("\"size\": 48946157", "\"size\": 1e300");
        LumaReleaseChecker.ReleaseInfo hugeInfo = LumaReleaseChecker.parseLatestRelease(hugeJson);
        assertNotNull(hugeInfo);
        assertEquals(Long.MAX_VALUE, hugeInfo.apkSizeBytes);
    }

    @Test
    public void fetchLatestHandlesHttpRateLimitsAndContentLengthAndRedirects() throws Exception {
        URL okUrl = stubUrl(LumaReleaseChecker.LATEST_API_URL,
                (url) -> StubResponse.ok(SAMPLE_JSON));
        LumaReleaseChecker.ReleaseInfo ok = LumaReleaseChecker.fetchLatestFromUrl(okUrl);
        assertNotNull(ok);
        assertEquals(38, ok.buildNumber);

        URL rl403Url = stubUrl(LumaReleaseChecker.LATEST_API_URL, (url) -> {
            StubResponse r = new StubResponse(403, "");
            r.headers.put("X-RateLimit-Remaining", "0");
            r.headers.put("X-RateLimit-Reset", "1798000000");
            return r;
        });
        try {
            LumaReleaseChecker.fetchLatestFromUrl(rl403Url);
            fail("Expected IOException for 403 rate limit");
        } catch (IOException expected) {
            assertTrue(expected.getMessage().contains("rate limit"));
            assertTrue(expected.getMessage().contains("403"));
            assertTrue(expected.getMessage().contains("1798000000"));
        }

        URL plain403Url = stubUrl(LumaReleaseChecker.LATEST_API_URL, (url) -> new StubResponse(403, ""));
        try {
            LumaReleaseChecker.fetchLatestFromUrl(plain403Url);
            fail("Expected IOException for plain 403");
        } catch (IOException expected) {
            assertEquals("HTTP 403", expected.getMessage());
        }

        URL rl429Url = stubUrl(LumaReleaseChecker.LATEST_API_URL, (url) -> {
            StubResponse r = new StubResponse(429, "");
            r.headers.put("Retry-After", "60");
            return r;
        });
        try {
            LumaReleaseChecker.fetchLatestFromUrl(rl429Url);
            fail("Expected IOException for 429");
        } catch (IOException expected) {
            assertTrue(expected.getMessage().contains("rate limit"));
            assertTrue(expected.getMessage().contains("429"));
            assertTrue(expected.getMessage().contains("retry after 60s"));
        }

        URL rlDateUrl = stubUrl(LumaReleaseChecker.LATEST_API_URL, (url) -> {
            StubResponse r = new StubResponse(429, "");
            r.headers.put("Retry-After", "Wed, 21 Oct 2015 07:28:00 GMT");
            return r;
        });
        try {
            LumaReleaseChecker.fetchLatestFromUrl(rlDateUrl);
            fail("Expected IOException for 429 HTTP-date Retry-After");
        } catch (IOException expected) {
            assertTrue(expected.getMessage().contains("retry after Wed, 21 Oct 2015 07:28:00 GMT"));
            assertFalse(expected.getMessage().contains("GMTs"));
        }

        AtomicBoolean streamOpened = new AtomicBoolean(false);
        URL oversizedDeclared = stubUrl(LumaReleaseChecker.LATEST_API_URL, (url) -> {
            StubResponse r = new StubResponse(200, SAMPLE_JSON);
            r.contentLength = 70000;
            r.onOpenStream = () -> streamOpened.set(true);
            return r;
        });
        try {
            LumaReleaseChecker.fetchLatestFromUrl(oversizedDeclared);
            fail("Expected IOException for oversized getContentLength()");
        } catch (IOException expected) {
            assertEquals("Response too large", expected.getMessage());
            assertFalse("Stream should not be read when getContentLength() exceeds limit", streamOpened.get());
        }

        for (String hugeHeader : new String[]{"70000", "99999999999999999999"}) {
            AtomicBoolean headerStreamOpened = new AtomicBoolean(false);
            URL oversizedHeader = stubUrl(LumaReleaseChecker.LATEST_API_URL, (url) -> {
                StubResponse r = new StubResponse(200, SAMPLE_JSON);
                r.headers.put("Content-Length", hugeHeader);
                r.onOpenStream = () -> headerStreamOpened.set(true);
                return r;
            });
            try {
                LumaReleaseChecker.fetchLatestFromUrl(oversizedHeader);
                fail("Expected IOException for Content-Length header: " + hugeHeader);
            } catch (IOException expected) {
                assertEquals("Response too large", expected.getMessage());
                assertFalse("Stream should not be read for oversized Content-Length header", headerStreamOpened.get());
            }
        }

        for (String ignoredHeader : new String[]{"-1", "unknown"}) {
            URL nonPositiveHeader = stubUrl(LumaReleaseChecker.LATEST_API_URL, (url) -> {
                StubResponse r = StubResponse.ok(SAMPLE_JSON);
                r.headers.put("Content-Length", ignoredHeader);
                return r;
            });
            LumaReleaseChecker.ReleaseInfo parsed = LumaReleaseChecker.fetchLatestFromUrl(nonPositiveHeader);
            assertEquals(38, parsed.buildNumber);
        }

        URL oversizedStream = stubUrl(LumaReleaseChecker.LATEST_API_URL,
                (url) -> new StubResponse(200, "x".repeat(70000)));
        try {
            LumaReleaseChecker.fetchLatestFromUrl(oversizedStream);
            fail("Expected IOException for oversized stream");
        } catch (IOException expected) {
            assertEquals("Response too large", expected.getMessage());
        }

        URL trustedRedirect = stubUrl(LumaReleaseChecker.LATEST_API_URL, (url) -> {
            if (url.toExternalForm().endsWith("/releases/latest")) {
                StubResponse r = new StubResponse(302, "");
                r.headers.put("Location", "https://api.github.com/repositories/12345/releases/999");
                return r;
            }
            return StubResponse.ok(SAMPLE_JSON);
        });
        LumaReleaseChecker.ReleaseInfo redirected = LumaReleaseChecker.fetchLatestFromUrl(trustedRedirect);
        assertEquals("luma-arm64-b38", redirected.tagName);

        String[] badLocations = {
                "https://evil.example/steal",
                "//evil.example/steal",
                "/repos/../evil",
                "http://api.github.com/repos/Otqhll/Luma-Android/releases/latest",
                "https://api.github.com/repos/Otqhll/Luma-Android/releases/latest#frag",
                "https://api.github.com/repos/Otqhll/Luma-Android/releases/latest\\evil",
                "https://api.github.com/repos/Otqhll/Luma-Android/releases/latest%0a",
                "   "
        };
        for (String badLoc : badLocations) {
            AtomicInteger hits = new AtomicInteger(0);
            URL badRedirect = stubUrl(LumaReleaseChecker.LATEST_API_URL, (url) -> {
                hits.incrementAndGet();
                StubResponse r = new StubResponse(302, "");
                r.headers.put("Location", badLoc);
                return r;
            });
            try {
                LumaReleaseChecker.fetchLatestFromUrl(badRedirect);
                fail("Expected IOException for bad redirect: " + badLoc);
            } catch (IOException expected) {
                assertEquals(1, hits.get());
            }
        }

        URL loopRedirect = stubUrl(LumaReleaseChecker.LATEST_API_URL, (url) -> {
            StubResponse r = new StubResponse(302, "");
            r.headers.put("Location", "https://api.github.com/repositories/1/releases/latest");
            return r;
        });
        try {
            LumaReleaseChecker.fetchLatestFromUrl(loopRedirect);
            fail("Expected IOException for redirect loop");
        } catch (IOException expected) {
            assertEquals("Too many redirects", expected.getMessage());
        }
    }

    private static String withRootField(String fieldLine) {
        return SAMPLE_JSON.replace("\"tag_name\":", fieldLine + ",\n  \"tag_name\":");
    }

    private interface Responder {
        StubResponse respond(URL url);
    }

    private static final class StubResponse {
        final int code;
        final String body;
        final Map<String, String> headers = new HashMap<>();
        int contentLength = -1;
        Runnable onOpenStream;

        StubResponse(int code, String body) {
            this.code = code;
            this.body = body;
        }

        static StubResponse ok(String body) {
            return new StubResponse(200, body);
        }
    }

    private static URL stubUrl(String url, Responder responder) throws IOException {
        URLStreamHandler handler = new URLStreamHandler() {
            @Override
            protected URLConnection openConnection(URL u) {
                StubResponse resp = responder.respond(u);
                return new HttpURLConnection(u) {
                    @Override
                    public void disconnect() {}

                    @Override
                    public boolean usingProxy() {
                        return false;
                    }

                    @Override
                    public void connect() {}

                    @Override
                    public int getResponseCode() {
                        return resp.code;
                    }

                    @Override
                    public String getHeaderField(String name) {
                        for (Map.Entry<String, String> entry : resp.headers.entrySet()) {
                            if (entry.getKey().equalsIgnoreCase(name)) {
                                return entry.getValue();
                            }
                        }
                        return null;
                    }

                    @Override
                    public int getContentLength() {
                        return resp.contentLength;
                    }

                    @Override
                    public InputStream getInputStream() {
                        if (resp.onOpenStream != null) {
                            resp.onOpenStream.run();
                        }
                        return new ByteArrayInputStream(resp.body.getBytes(StandardCharsets.UTF_8));
                    }
                };
            }
        };
        return new URL(null, url, handler);
    }
}
