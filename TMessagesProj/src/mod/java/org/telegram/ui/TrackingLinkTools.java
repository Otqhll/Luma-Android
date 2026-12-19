package org.telegram.ui;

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
                    "utm_source_platform", "utm_creative_format", "utm_marketing_tactic", "gclid", "dclid",
                    "gbraid", "wbraid", "fbclid", "msclkid", "mc_cid", "mc_eid" -> true;
            default -> false;
        };
    }

    private TrackingLinkTools() {}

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
                || uri.getHost() == null || uri.getRawUserInfo() != null) return null;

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
}
