package org.telegram.ui;

import java.util.regex.Pattern;

/** An optional human-readable bio suffix. Never interpreted as identity, ownership or a URL. */
final class TryOnLook {
    private static final String PREFIX = "✦ Luma Try-on [";
    private static final Pattern TAG = Pattern.compile("@?[\\p{L}\\p{N}_]{1,32}");
    private static final Pattern NAME = Pattern.compile("[^\\p{C}\\p{Zl}\\p{Zp}\\[\\]|]{0,64}");
    private static final Pattern REGULAR = Pattern.compile("#-?[1-9][0-9]{0,18}");

    final String gift, tag, name;

    private TryOnLook(String gift, String tag, String name) {
        this.gift = gift;
        this.tag = tag;
        this.name = name;
    }

    static TryOnLook create(String gift, String tag, String name) {
        if (gift == null || tag == null || name == null) return null;
        if (gift.isEmpty() && tag.isEmpty() && name.isEmpty()) return null;
        if (REGULAR.matcher(gift).matches()) {
            try {
                Long.parseLong(gift.substring(1));
            } catch (NumberFormatException e) {
                return null;
            }
        } else if (!gift.isEmpty() && !gift.equals(GiftLink.slug(gift))) return null;
        if (!tag.isEmpty() && !TAG.matcher(tag).matches()) return null;
        // Joining characters are meaningful in compound emoji and several writing systems.
        // Match every other character normally: bidi controls and separators stay disallowed.
        if (!name.equals(name.trim()) || name.codePointCount(0, name.length()) > 64
                || !NAME.matcher(name.replace("\u200D", "")).matches()
                || name.startsWith("\u200D") || name.endsWith("\u200D") || name.contains("\u200D\u200D")) return null;
        return new TryOnLook(gift, tag, name);
    }

    static TryOnLook parse(String bio) {
        if (bio == null || bio.length() > 1024 || !bio.endsWith("]")) return null;
        int offset = bio.lastIndexOf(PREFIX);
        if (offset < 0 || (offset > 0 && bio.charAt(offset - 1) != ' ')) return null;
        String[] parts = bio.substring(offset + PREFIX.length(), bio.length() - 1).split("\\|", -1);
        return parts.length == 3 ? create(parts[0], parts[1], parts[2]) : null;
    }

    static String without(String bio) {
        if (bio == null) return "";
        if (parse(bio) == null) return bio;
        int start = bio.lastIndexOf(PREFIX);
        return start == 0 ? "" : bio.substring(0, start - 1);
    }

    String applyTo(String bio, int limit) {
        String before = without(bio);
        String result = before + (before.isEmpty() ? "" : " ") + PREFIX + gift + "|" + tag + "|" + name + "]";
        return result.codePointCount(0, result.length()) <= limit ? result : null;
    }
}
