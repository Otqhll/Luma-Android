package org.telegram.messenger.forkgram;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Pure-Java GitHub Releases checker with strict HTTPS URL validation. */
public final class LumaReleaseChecker {
    public static final String REPO = "Otqhll/Luma-Android";
    public static final String LATEST_API_URL = "https://api.github.com/repos/" + REPO + "/releases/latest";
    public static final String RELEASES_PAGE_URL = "https://github.com/" + REPO + "/releases/latest";
    public static final String ALLOWED_URL_PREFIX = "https://github.com/" + REPO + "/releases/";
    public static final String ASSET_NAME = "Luma-arm64-v8a.apk";
    private static final int MAX_RESPONSE_BYTES = 65536;
    private static final int MAX_NOTES_CHARS = 500;
    private static final Pattern BUILD_TAG = Pattern.compile("^luma-arm64-b(\\d{1,6})$");

    private LumaReleaseChecker() {}

    public static final class ReleaseInfo {
        public final String tagName;
        public final int buildNumber;
        public final String title;
        public final String notes;
        public final String htmlUrl;
        public final String downloadUrl;
        public final long apkSizeBytes;
        public final String publishedAt;

        public ReleaseInfo(String tagName, int buildNumber, String title, String notes,
                           String htmlUrl, String downloadUrl, long apkSizeBytes, String publishedAt) {
            this.tagName = tagName;
            this.buildNumber = buildNumber;
            this.title = title;
            this.notes = notes;
            this.htmlUrl = htmlUrl;
            this.downloadUrl = downloadUrl;
            this.apkSizeBytes = apkSizeBytes;
            this.publishedAt = publishedAt;
        }
    }

    public static int parseBuildNumber(String tagName) {
        if (tagName == null) return -1;
        Matcher m = BUILD_TAG.matcher(tagName.trim());
        if (!m.matches()) return -1;
        try {
            int n = Integer.parseInt(m.group(1));
            return n > 0 ? n : -1;
        } catch (NumberFormatException ignored) {
            return -1;
        }
    }

    public static boolean isNewerBuild(int currentBuild, ReleaseInfo latest) {
        return latest != null && currentBuild > 0 && latest.buildNumber > currentBuild;
    }

    public static boolean isAllowedUrl(String url) {
        return url != null && url.startsWith(ALLOWED_URL_PREFIX) && !url.contains("..") && !url.contains("@");
    }

    public static String formatSizeMb(long bytes) {
        if (bytes <= 0) return "";
        return String.format(Locale.US, "%.1f MB", bytes / (1024.0 * 1024.0));
    }

    static String cleanNotes(String raw) {
        if (raw == null || raw.isEmpty()) return "";
        String cleaned = raw.replace("\r\n", "\n")
                .replaceAll("(?m)^#{1,6}\\s+", "")
                .replace("**", "")
                .replace("`", "")
                .replaceAll("\n{3,}", "\n\n")
                .trim();
        if (cleaned.length() > MAX_NOTES_CHARS) {
            return cleaned.substring(0, MAX_NOTES_CHARS - 1).trim() + "…";
        }
        return cleaned;
    }

    /** Parses a GitHub Releases latest JSON response, returning null if malformed or untrusted. */
    public static ReleaseInfo parseLatestRelease(String json) {
        if (json == null || json.isEmpty() || json.length() > MAX_RESPONSE_BYTES) return null;
        try {
            JsonElement parsed = JsonParser.parseString(json);
            if (!parsed.isJsonObject()) return null;
            JsonObject root = parsed.getAsJsonObject();
            String tag = optString(root, "tag_name");
            String htmlUrl = optString(root, "html_url");
            if (tag.isEmpty() || !isAllowedUrl(htmlUrl)) return null;

            String title = optString(root, "name");
            if (title.isEmpty()) title = tag;
            String notes = cleanNotes(optString(root, "body"));
            String published = optString(root, "published_at");
            if (published.length() >= 10) published = published.substring(0, 10);

            String downloadUrl = "";
            long apkSize = 0L;
            JsonElement assetsEl = root.get("assets");
            if (assetsEl != null && assetsEl.isJsonArray()) {
                JsonArray assets = assetsEl.getAsJsonArray();
                for (JsonElement el : assets) {
                    if (!el.isJsonObject()) continue;
                    JsonObject asset = el.getAsJsonObject();
                    if (!ASSET_NAME.equals(optString(asset, "name"))) continue;
                    String candidate = optString(asset, "browser_download_url");
                    if (isAllowedUrl(candidate)) {
                        downloadUrl = candidate;
                        JsonElement sizeEl = asset.get("size");
                        if (sizeEl != null && sizeEl.isJsonPrimitive()) {
                            apkSize = Math.max(0L, sizeEl.getAsLong());
                        }
                    }
                    break;
                }
            }
            return new ReleaseInfo(tag, parseBuildNumber(tag), title, notes, htmlUrl, downloadUrl, apkSize, published);
        } catch (RuntimeException ignored) {
            return null;
        }
    }

    /** Blocking HTTPS fetch intended for a background queue only. */
    public static ReleaseInfo fetchLatestSync() throws IOException {
        HttpURLConnection conn = (HttpURLConnection) new URL(LATEST_API_URL).openConnection();
        conn.setConnectTimeout(8000);
        conn.setReadTimeout(10000);
        conn.setRequestMethod("GET");
        conn.setRequestProperty("Accept", "application/vnd.github+json");
        conn.setRequestProperty("User-Agent", "Luma-Android");
        conn.setInstanceFollowRedirects(true);
        try {
            int code = conn.getResponseCode();
            if (code != HttpURLConnection.HTTP_OK) {
                throw new IOException("HTTP " + code);
            }
            try (InputStream in = conn.getInputStream();
                 ByteArrayOutputStream out = new ByteArrayOutputStream(2048)) {
                byte[] buf = new byte[1024];
                int total = 0;
                int n;
                while ((n = in.read(buf)) != -1) {
                    total += n;
                    if (total > MAX_RESPONSE_BYTES) {
                        throw new IOException("Response too large");
                    }
                    out.write(buf, 0, n);
                }
                ReleaseInfo info = parseLatestRelease(new String(out.toByteArray(), StandardCharsets.UTF_8));
                if (info == null) throw new IOException("Invalid release response");
                return info;
            }
        } finally {
            conn.disconnect();
        }
    }

    private static String optString(JsonObject obj, String key) {
        JsonElement el = obj.get(key);
        if (el == null || !el.isJsonPrimitive()) return "";
        return el.getAsString().trim();
    }
}
