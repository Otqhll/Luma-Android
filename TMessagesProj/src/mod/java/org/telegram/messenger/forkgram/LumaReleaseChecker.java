package org.telegram.messenger.forkgram;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;
import com.google.gson.JsonPrimitive;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URI;
import java.net.URISyntaxException;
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
    private static final String API_URL_PREFIX = "https://api.github.com/";
    private static final int MAX_RESPONSE_BYTES = 65536;
    private static final int MAX_NOTES_CHARS = 500;
    private static final int MAX_REDIRECTS = 3;
    private static final int HTTP_TOO_MANY_REQUESTS = 429;
    private static final int HTTP_PERMANENT_REDIRECT = 308;
    private static final Pattern BUILD_TAG = Pattern.compile("^luma-arm64-b(\\d{1,6})$");
    private static final Pattern HEADING_PREFIX = Pattern.compile("(?m)^#{1,6}\\s+");
    private static final Pattern MULTI_NEWLINES = Pattern.compile("\n{3,}");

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
        return isTrustedHttpsUrl(url, ALLOWED_URL_PREFIX, "github.com", "/" + REPO + "/releases/");
    }

    static boolean isAllowedApiUrl(String url) {
        return isTrustedHttpsUrl(url, API_URL_PREFIX, "api.github.com", "/");
    }

    private static boolean isTrustedHttpsUrl(String url, String prefix, String expectedHost, String expectedPathPrefix) {
        if (url == null || !url.startsWith(prefix) || url.contains("..")
                || hasDisallowedUrlChars(url) || hasEncodedControlOrReserved(url)) {
            return false;
        }
        final URI uri;
        try {
            uri = new URI(url);
        } catch (URISyntaxException ignored) {
            return false;
        }
        if (!"https".equals(uri.getScheme())) return false;
        if (!expectedHost.equals(uri.getHost()) || !expectedHost.equals(uri.getRawAuthority())) return false;
        if (uri.getPort() != -1 || uri.getRawUserInfo() != null || uri.getRawFragment() != null) return false;
        String rawPath = uri.getRawPath();
        String path = uri.getPath();
        if (rawPath == null || path == null) return false;
        if (!rawPath.startsWith(expectedPathPrefix) || !path.startsWith(expectedPathPrefix)) return false;
        if (rawPath.contains("//") || path.contains("//") || path.contains("..") || hasDisallowedUrlChars(path)) {
            return false;
        }
        String[] segments = path.split("/", -1);
        for (int i = 1; i < segments.length; i++) {
            if (".".equals(segments[i]) || "..".equals(segments[i])) {
                return false;
            }
        }
        return true;
    }

    private static boolean hasDisallowedUrlChars(String s) {
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c <= 0x20 || c == 0x7f || Character.isWhitespace(c) || Character.isISOControl(c)
                    || c == '\\' || c == '#' || c == '@') {
                return true;
            }
        }
        return false;
    }

    private static boolean hasEncodedControlOrReserved(String url) {
        for (int i = 0; i < url.length(); i++) {
            if (url.charAt(i) != '%') continue;
            if (i + 2 >= url.length()) return true;
            int hi = Character.digit(url.charAt(i + 1), 16);
            int lo = Character.digit(url.charAt(i + 2), 16);
            if (hi < 0 || lo < 0) return true;
            int val = (hi << 4) | lo;
            if (val <= 0x20 || val == 0x7f || val == '\\' || val == '#' || val == '@' || val == '/') {
                return true;
            }
        }
        return false;
    }

    public static String formatSizeMb(long bytes) {
        if (bytes <= 0) return "";
        return String.format(Locale.US, "%.1f MB", bytes / (1024.0 * 1024.0));
    }

    static String cleanNotes(String raw) {
        if (raw == null || raw.isEmpty()) return "";
        String normalized = raw.replace("\r\n", "\n").replace('\r', '\n');
        String unlinked = unwrapMarkdownLinks(normalized);
        String noHeadings = HEADING_PREFIX.matcher(unlinked).replaceAll("");
        String collapsed = MULTI_NEWLINES.matcher(noHeadings.replace("**", "").replace("`", "")).replaceAll("\n\n");
        String cleaned = collapsed.trim();
        if (cleaned.length() > MAX_NOTES_CHARS) {
            int end = MAX_NOTES_CHARS - 1;
            if (end > 0 && Character.isHighSurrogate(cleaned.charAt(end - 1))) {
                end--;
            }
            return cleaned.substring(0, end).trim() + "…";
        }
        return cleaned;
    }

    private static String unwrapMarkdownLinks(String text) {
        int len = text.length();
        StringBuilder out = new StringBuilder(len);
        int i = 0;
        while (i < len) {
            if (text.charAt(i) == '[') {
                int closeBracket = -1;
                for (int k = i + 1; k < len; k++) {
                    char c = text.charAt(k);
                    if (c == '\n' || c == '[') {
                        break;
                    }
                    if (c == ']') {
                        closeBracket = k;
                        break;
                    }
                }
                if (closeBracket != -1 && closeBracket + 1 < len && text.charAt(closeBracket + 1) == '(') {
                    int p = closeBracket + 2;
                    int depth = 1;
                    boolean valid = true;
                    while (p < len && depth > 0) {
                        char c = text.charAt(p);
                        if (c == '\n') {
                            valid = false;
                            break;
                        }
                        if (c == '\\' && p + 1 < len && text.charAt(p + 1) != '\n') {
                            p += 2;
                            continue;
                        }
                        if (c == '(') {
                            depth++;
                        } else if (c == ')') {
                            depth--;
                        }
                        p++;
                    }
                    if (valid && depth == 0 && hasNonWhitespace(text, closeBracket + 2, p - 1)) {
                        out.append(text, i + 1, closeBracket);
                        i = p;
                        continue;
                    }
                }
            }
            out.append(text.charAt(i));
            i++;
        }
        return out.toString();
    }

    private static boolean hasNonWhitespace(String s, int start, int end) {
        for (int i = start; i < end; i++) {
            if (s.charAt(i) > ' ') return true;
        }
        return false;
    }

    /** Parses a GitHub Releases latest JSON response, returning null if malformed or untrusted. */
    public static ReleaseInfo parseLatestRelease(String json) {
        if (json == null || json.isEmpty() || json.length() > MAX_RESPONSE_BYTES) return null;
        try {
            JsonElement parsed = JsonParser.parseString(json);
            if (!parsed.isJsonObject()) return null;
            JsonObject root = parsed.getAsJsonObject();
            if (optBoolean(root, "draft") || optBoolean(root, "prerelease")) {
                return null;
            }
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
                        apkSize = optNonNegativeLong(asset, "size");
                    }
                    break;
                }
            }
            return new ReleaseInfo(tag, parseBuildNumber(tag), title, notes, htmlUrl, downloadUrl, apkSize, published);
        } catch (JsonParseException ignored) {
            return null;
        }
    }

    /** Blocking HTTPS fetch intended for a background queue only. */
    public static ReleaseInfo fetchLatestSync() throws IOException {
        return fetchLatestFromUrl(new URL(LATEST_API_URL));
    }

    static ReleaseInfo fetchLatestFromUrl(URL initialUrl) throws IOException {
        URL currentUrl = initialUrl;
        for (int redirects = 0; redirects <= MAX_REDIRECTS; redirects++) {
            if (currentUrl == null || !isAllowedApiUrl(currentUrl.toExternalForm())) {
                throw new IOException("Untrusted API URL");
            }
            HttpURLConnection conn = (HttpURLConnection) currentUrl.openConnection();
            conn.setConnectTimeout(8000);
            conn.setReadTimeout(10000);
            conn.setRequestMethod("GET");
            conn.setRequestProperty("Accept", "application/vnd.github+json");
            conn.setRequestProperty("User-Agent", "Luma-Android");
            conn.setInstanceFollowRedirects(false);
            try {
                int code = conn.getResponseCode();
                if (isRedirectStatus(code)) {
                    if (redirects >= MAX_REDIRECTS) {
                        throw new IOException("Too many redirects");
                    }
                    currentUrl = resolveRedirectUrl(currentUrl, conn.getHeaderField("Location"));
                    continue;
                }
                if (code != HttpURLConnection.HTTP_OK) {
                    throw buildHttpError(conn, code);
                }
                if (conn.getContentLength() > MAX_RESPONSE_BYTES
                        || exceedsMaxResponseBytes(conn.getHeaderField("Content-Length"))) {
                    throw new IOException("Response too large");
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
        throw new IOException("Too many redirects");
    }

    private static boolean isRedirectStatus(int code) {
        return code == HttpURLConnection.HTTP_MOVED_PERM
                || code == HttpURLConnection.HTTP_MOVED_TEMP
                || code == HttpURLConnection.HTTP_SEE_OTHER
                || code == 307
                || code == HTTP_PERMANENT_REDIRECT;
    }

    private static URL resolveRedirectUrl(URL currentUrl, String location) throws IOException {
        if (location == null) {
            throw new IOException("Redirect missing Location");
        }
        String trimmed = location.trim();
        if (trimmed.isEmpty()) {
            throw new IOException("Redirect missing Location");
        }
        if (trimmed.contains("..") || hasDisallowedUrlChars(trimmed) || hasEncodedControlOrReserved(trimmed)) {
            throw new IOException("Untrusted redirect URL");
        }
        URL nextUrl = new URL(currentUrl, trimmed);
        if (!isAllowedApiUrl(nextUrl.toExternalForm())) {
            throw new IOException("Untrusted redirect URL");
        }
        return nextUrl;
    }

    private static IOException buildHttpError(HttpURLConnection conn, int code) {
        if (code == HTTP_TOO_MANY_REQUESTS
                || (code == HttpURLConnection.HTTP_FORBIDDEN && isRateLimited(conn))) {
            String retryAfter = conn.getHeaderField("Retry-After");
            String reset = conn.getHeaderField("X-RateLimit-Reset");
            String detail = "";
            if (retryAfter != null && !retryAfter.trim().isEmpty()) {
                String value = retryAfter.trim();
                detail = isAsciiDigits(value) ? "retry after " + value + "s" : "retry after " + value;
            } else if (reset != null && !reset.trim().isEmpty()) {
                detail = "reset at " + reset.trim();
            }
            return new IOException(detail.isEmpty()
                    ? "GitHub API rate limit exceeded (HTTP " + code + ")"
                    : "GitHub API rate limit exceeded (HTTP " + code + ", " + detail + ")");
        }
        return new IOException("HTTP " + code);
    }

    private static boolean isAsciiDigits(String s) {
        if (s.isEmpty()) return false;
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c < '0' || c > '9') return false;
        }
        return true;
    }

    private static boolean exceedsMaxResponseBytes(String header) {
        if (header == null) return false;
        String trimmed = header.trim();
        if (!isAsciiDigits(trimmed)) return false;
        try {
            return Long.parseLong(trimmed) > MAX_RESPONSE_BYTES;
        } catch (NumberFormatException overflow) {
            return true;
        }
    }

    private static boolean isRateLimited(HttpURLConnection conn) {
        String remaining = conn.getHeaderField("X-RateLimit-Remaining");
        if (remaining != null && "0".equals(remaining.trim())) {
            return true;
        }
        String retryAfter = conn.getHeaderField("Retry-After");
        return retryAfter != null && !retryAfter.trim().isEmpty();
    }

    private static String optString(JsonObject obj, String key) {
        JsonElement el = obj.get(key);
        if (el == null || !el.isJsonPrimitive()) return "";
        JsonPrimitive prim = el.getAsJsonPrimitive();
        return prim.isString() ? prim.getAsString().trim() : "";
    }

    private static boolean optBoolean(JsonObject obj, String key) {
        JsonElement el = obj.get(key);
        if (el == null || !el.isJsonPrimitive()) return false;
        JsonPrimitive prim = el.getAsJsonPrimitive();
        if (prim.isBoolean()) return prim.getAsBoolean();
        if (prim.isString()) return "true".equalsIgnoreCase(prim.getAsString().trim());
        return false;
    }

    private static long optNonNegativeLong(JsonObject obj, String key) {
        JsonElement el = obj.get(key);
        if (el == null || !el.isJsonPrimitive()) return 0L;
        JsonPrimitive prim = el.getAsJsonPrimitive();
        if (!prim.isNumber()) return 0L;
        try {
            double d = prim.getAsDouble();
            if (Double.isNaN(d) || Double.isInfinite(d) || d <= 0d) return 0L;
            if (d >= Long.MAX_VALUE) return Long.MAX_VALUE;
            long val = prim.getAsLong();
            return Math.max(0L, val);
        } catch (NumberFormatException ignored) {
            return 0L;
        }
    }
}
