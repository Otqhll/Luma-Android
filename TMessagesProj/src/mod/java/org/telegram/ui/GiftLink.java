package org.telegram.ui;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Accept only Telegram collectible slugs. No URL supplied by the user is opened. */
final class GiftLink {
    private static final Pattern LINK = Pattern.compile("(?i)(?:(?:https?://)?t\\.me/nft/)?([a-z0-9_]{1,64}-[1-9][0-9]{0,9})/?");
    static String slug(String text) {
        if (text == null || text.length() > 128) return null;
        Matcher match = LINK.matcher(text.trim());
        return match.matches() ? match.group(1) : null;
    }
}
