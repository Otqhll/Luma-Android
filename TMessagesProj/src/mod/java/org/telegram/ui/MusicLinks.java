package org.telegram.ui;

import java.io.UnsupportedEncodingException;
import java.net.URI;
import java.net.URLEncoder;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

final class MusicLinks {
    enum Purpose { TRACK, PREVIEW, COVER }

    static final int MAX_LINK_LENGTH = 2048;
    private static final Pattern SOUNDCLOUD_TRACK = Pattern.compile(
            "(?i)https://(?:(?:www|m)\\.)?soundcloud\\.com/((?!search/|discover/|you/)[a-z0-9_-]{1,100}/"
                    + "(?!(?:sets|likes|reposts|tracks|albums|popular-tracks|followers|following)/?$)[a-z0-9_-]{1,255})/?");
    private static final Pattern SHORT_LINK = Pattern.compile("https://on\\.soundcloud\\.com/[a-zA-Z0-9_-]{4,80}/?");
    private static final Pattern LINK_LIKE = Pattern.compile(
            "(?i)(?:[a-z][a-z0-9+.-]*:/{1,2}|//|(?:^|\\s)[^\\s/]+\\.[a-z]{2,}/|soundcloud\\.com|secret_token=)");

    record SoundCloud(String page, String oEmbed) {}

    static SoundCloud soundCloud(String input) {
        if (input == null || input.length() > MAX_LINK_LENGTH) return null;
        String text = input.trim();
        // Keep tracking parameters and private share tokens out of oEmbed and search.
        String link = text.split("[?#]", 2)[0];
        Matcher track = SOUNDCLOUD_TRACK.matcher(link);
        if (track.matches()) {
            String page = "https://soundcloud.com/" + track.group(1);
            return new SoundCloud(page, "https://soundcloud.com/oembed?format=json&url=" + encode(page));
        }
        if (SHORT_LINK.matcher(link).matches()) return new SoundCloud(link, null);
        if (LINK_LIKE.matcher(text).find() || text.indexOf('\\') >= 0) return null;
        String page = query("https://soundcloud.com/search/sounds?q=", text);
        return page == null ? null : new SoundCloud(page, null);
    }

    static String audius(String input) {
        return query("https://api.audius.co/v1/tracks/search?app_name=Luma&limit=25&query=", input);
    }

    static String stream(String id) {
        return id != null && id.matches("[a-zA-Z0-9_-]{1,48}")
                ? "https://api.audius.co/v1/tracks/" + id + "/stream?app_name=Luma" : null;
    }

    static String audiusPage(String path) {
        return path != null && path.matches("/[a-zA-Z0-9_.-]{1,64}/[a-zA-Z0-9_-]{1,200}")
                && !path.startsWith("/./") && !path.startsWith("/../") ? "https://audius.co" + path : null;
    }

    static String search(String input) {
        return query("https://itunes.apple.com/search?media=music&entity=song&country=us&limit=20&term=", input);
    }

    private static String query(String prefix, String input) {
        if (input == null || input.trim().isEmpty() || input.length() > 120) return null;
        return prefix + encode(input.trim());
    }

    private static String encode(String input) {
        try {
            return URLEncoder.encode(input, "UTF-8");
        } catch (UnsupportedEncodingException impossible) {
            throw new AssertionError(impossible);
        }
    }

    static String validate(String input, Purpose purpose) {
        if (input == null || input.length() > 2048 || input.indexOf('\\') >= 0) return null;
        try {
            URI url = URI.create(input);
            String host = url.getHost();
            if (!"https".equals(url.getScheme()) || host == null || !host.equals(url.getRawAuthority())
                    || url.getRawFragment() != null || url.getPath() == null || url.getPath().isEmpty()) return null;
            boolean allowed = switch (purpose) {
                case TRACK -> host.equals("music.apple.com") || host.equals("itunes.apple.com");
                case PREVIEW -> host.equals("audio-ssl.itunes.apple.com") && url.getPath().endsWith(".m4a");
                case COVER -> host.matches("is[0-9]+-ssl\\.mzstatic\\.com") && url.getPath().endsWith(".jpg");
            };
            return allowed ? input : null;
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    private MusicLinks() {}
}
