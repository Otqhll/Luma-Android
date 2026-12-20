package org.telegram.ui;

import java.net.IDN;
import java.net.URI;
import java.net.URISyntaxException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Builds a separate clipboard string; never rewrites links in messages or changes what a tap opens. */
final class TrackingLinkTools {
    private static boolean isTrackingKey(String key) {
        return switch (key) {
            case "utm_source", "utm_medium", "utm_campaign", "utm_term", "utm_content", "utm_id",
                    "utm_source_platform", "utm_creative_format", "utm_marketing_tactic",
                    "gclid", "dclid", "gbraid", "wbraid", "fbclid", "msclkid", "mc_cid", "mc_eid",
                    "si", "igsh", "igshid", "ref", "ref_src", "yclid", "ysclid", "spm",
                    "_openstat", "mkt_tok", "vero_id", "rb_clickid", "s_kwcid" -> true;
            default -> false;
        };
    }

    private TrackingLinkTools() {}

    private static boolean hasHost(URI uri) {
        if (uri.getHost() != null) return uri.getRawUserInfo() == null;
        String authority = uri.getRawAuthority();
        if (authority == null || authority.chars().allMatch(c -> c < 128)
                || authority.indexOf('@') >= 0 || authority.indexOf('%') >= 0) return false;
        int colon = authority.indexOf(':');
        String host = colon < 0 ? authority : authority.substring(0, colon);
        String port = colon < 0 ? "" : authority.substring(colon + 1);
        if (colon >= 0 && (port.isEmpty() || port.length() > 5
                || !port.chars().allMatch(c -> c >= '0' && c <= '9')
                || Integer.parseInt(port) > 65535)) return false;
        try {
            // Validate Unicode DNS labels using the platform IDN library, never rewrite the copied authority.
            String ascii = IDN.toASCII(host, IDN.USE_STD3_ASCII_RULES);
            return !ascii.isEmpty() && ascii.length() <= 254
                    && new URI("https://" + ascii).getHost() != null;
        } catch (IllegalArgumentException | URISyntaxException ignored) {
            return false;
        }
    }

    /** Returns null unless removing recognized marketing fields is possible without rewriting any other bytes. */
    static String withoutTracking(String value) {
        if (value == null || value.length() > 8192) return null;
        final URI uri;
        try {
            uri = new URI(value);
        } catch (URISyntaxException ignored) {
            return null;
        }
        if (!("http".equalsIgnoreCase(uri.getScheme()) || "https".equalsIgnoreCase(uri.getScheme()))
                || !hasHost(uri)) return null;

        String query = uri.getRawQuery();
        if (query == null || query.isEmpty() || query.indexOf(';') >= 0) return null;
        List<String> retained = new ArrayList<>();
        boolean removed = false;
        for (String part : query.split("&", -1)) {
            int equals = part.indexOf('=');
            String key = (equals < 0 ? part : part.substring(0, equals)).toLowerCase(Locale.ROOT);
            if (key.indexOf('%') >= 0 || key.equals("signature") || key.equals("sig")
                    || key.equals("token") || key.equals("auth") || key.equals("policy")
                    || key.equals("access_token") || key.equals("oauth_signature")
                    || key.equals("auth_token") || key.equals("hmac") || key.equals("hash")
                    || key.equals("expires") || key.equals("key-pair-id") || key.equals("session")
                    || key.startsWith("x-amz-") || key.startsWith("x-goog-")) {
                return null; // Preserve signed and ambiguous parameter sets verbatim.
            }
            if (isTrackingKey(key)) removed = true;
            else retained.add(part);
        }
        if (!removed) return null;

        int question = value.indexOf('?');
        String fragment = value.substring(question + 1 + query.length());
        return value.substring(0, question) + (retained.isEmpty() ? "" : "?" + String.join("&", retained)) + fragment;
    }

    /** Cleans http/https links embedded in text without modifying surrounding text or signed URLs. */
    static String cleanLinksInText(String text) {
        if (text == null || text.isEmpty() || text.length() > 16384) return null;
        StringBuilder out = null;
        int cursor = 0;
        int len = text.length();
        while (cursor < len) {
            int http = indexOfIgnoreCase(text, "http://", cursor);
            int https = indexOfIgnoreCase(text, "https://", cursor);
            int start;
            if (http < 0) start = https;
            else if (https < 0) start = http;
            else start = Math.min(http, https);
            if (start < 0) break;

            int end = start;
            while (end < len && !Character.isWhitespace(text.charAt(end))) end++;
            // Keep trailing prose punctuation outside the URL candidate.
            while (end > start && isTrailingPunctuation(text.charAt(end - 1))) end--;

            String candidate = text.substring(start, end);
            String cleaned = withoutTracking(candidate);
            if (cleaned != null) {
                if (out == null) out = new StringBuilder(text.length());
                out.append(text, out.length() == 0 ? 0 : cursor, start);
                out.append(cleaned);
                cursor = end;
            } else {
                if (out != null) out.append(text, cursor, end);
                cursor = end;
            }
        }
        if (out == null) return null;
        out.append(text, cursor, len);
        return out.toString();
    }

    private static boolean isTrailingPunctuation(char c) {
        return c == '.' || c == ',' || c == ';' || c == ':' || c == '!' || c == '?'
                || c == ')' || c == ']' || c == '}' || c == '>' || c == '"' || c == '\'' || c == '»';
    }

    private static int indexOfIgnoreCase(String haystack, String needle, int fromIndex) {
        int max = haystack.length() - needle.length();
        for (int i = fromIndex; i <= max; i++) {
            if (haystack.regionMatches(true, i, needle, 0, needle.length())) return i;
        }
        return -1;
    }
}
