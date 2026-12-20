package org.telegram.messenger.forkgram;

import org.junit.Test;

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
}
