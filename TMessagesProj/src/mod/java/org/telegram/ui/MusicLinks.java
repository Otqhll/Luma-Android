package org.telegram.ui;

import java.io.UnsupportedEncodingException;
import java.net.URI;
import java.net.URLEncoder;

final class MusicLinks {
    enum Purpose { TRACK, PREVIEW, COVER }

    static String search(String input) {
        if (input == null || input.trim().isEmpty() || input.length() > 120) return null;
        try {
            return "https://itunes.apple.com/search?media=music&entity=song&country=us&limit=20&term="
                    + URLEncoder.encode(input.trim(), "UTF-8");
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
