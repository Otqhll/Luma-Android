package org.telegram.messenger.forkgram;

/** Pure-Java model for reversible 1-tap Work / Night / Screen Recording modes. */
public final class LumaQuickMode {
    public enum Mode {
        NONE("none"), WORK("work"), NIGHT("night"), RECORDING("recording");

        public final String id;

        Mode(String id) {
            this.id = id;
        }

        public static Mode fromId(String raw) {
            if (raw == null) return NONE;
            for (Mode m : values()) {
                if (m.id.equals(raw)) return m;
            }
            return NONE;
        }
    }

    public record Snapshot(
            boolean privacyEnabled,
            boolean hideHomeStories,
            boolean giftAnimations,
            int rowDensity,
            int transparencyStep,
            int blurStep,
            int cardTransparency,
            boolean winterLights
    ) {
        public Snapshot {
            rowDensity = clamp(rowDensity, 0, 2);
            transparencyStep = clamp(transparencyStep, 0, 5);
            blurStep = clamp(blurStep, 0, 5);
            cardTransparency = clamp(cardTransparency, 0, 100);
        }

        public String serialize() {
            return (privacyEnabled ? "1" : "0") + ","
                    + (hideHomeStories ? "1" : "0") + ","
                    + (giftAnimations ? "1" : "0") + ","
                    + rowDensity + ","
                    + transparencyStep + ","
                    + blurStep + ","
                    + cardTransparency + ","
                    + (winterLights ? "1" : "0");
        }

        public static Snapshot parse(String raw) {
            if (raw == null || raw.isEmpty()) return null;
            String[] p = raw.split(",", -1);
            if (p.length != 8) return null;
            try {
                boolean privacy = parseBit(p[0]);
                boolean stories = parseBit(p[1]);
                boolean gifts = parseBit(p[2]);
                int density = parseIntStrict(p[3]);
                int trans = parseIntStrict(p[4]);
                int blur = parseIntStrict(p[5]);
                int cards = parseIntStrict(p[6]);
                boolean lights = parseBit(p[7]);
                return new Snapshot(privacy, stories, gifts, density, trans, blur, cards, lights);
            } catch (IllegalArgumentException ignored) {
                return null;
            }
        }
    }

    private LumaQuickMode() {}

    /** Computes the target state from the user's baseline snapshot for the selected mode. */
    public static Snapshot targetFor(Mode mode, Snapshot baseline) {
        if (baseline == null || mode == null || mode == Mode.NONE) return baseline;
        return switch (mode) {
            case WORK -> new Snapshot(
                    baseline.privacyEnabled,
                    true,
                    false,
                    0, // compact chat rows
                    baseline.transparencyStep,
                    baseline.blurStep,
                    baseline.cardTransparency,
                    false
            );
            case NIGHT -> new Snapshot(
                    baseline.privacyEnabled,
                    baseline.hideHomeStories,
                    baseline.giftAnimations,
                    baseline.rowDensity,
                    Math.min(baseline.transparencyStep, 2),
                    Math.max(baseline.blurStep, 3),
                    Math.min(baseline.cardTransparency, 55),
                    false
            );
            case RECORDING -> new Snapshot(
                    true,
                    true,
                    false,
                    baseline.rowDensity,
                    baseline.transparencyStep,
                    baseline.blurStep,
                    baseline.cardTransparency,
                    baseline.winterLights
            );
            case NONE -> baseline;
        };
    }

    private static boolean parseBit(String s) {
        if ("1".equals(s)) return true;
        if ("0".equals(s)) return false;
        throw new IllegalArgumentException("Expected 0 or 1");
    }

    private static int parseIntStrict(String s) {
        if (s.isEmpty()) throw new NumberFormatException("Invalid integer");
        int start = s.charAt(0) == '-' ? 1 : 0;
        if (start == s.length()) throw new NumberFormatException("Invalid integer");
        for (int i = start; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c < '0' || c > '9') throw new NumberFormatException("Invalid integer");
        }
        return Integer.parseInt(s);
    }

    private static int clamp(int value, int min, int max) {
        return Math.max(min, Math.min(max, value));
    }
}
