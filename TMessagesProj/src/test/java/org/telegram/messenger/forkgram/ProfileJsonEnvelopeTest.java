package org.telegram.messenger.forkgram;

import org.junit.Test;

import java.util.Locale;
import java.util.Random;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

public final class ProfileJsonEnvelopeTest {
    private static ProfileJsonEnvelope schema() {
        ProfileJsonEnvelope schema = new ProfileJsonEnvelope();
        schema.put("v", 1);
        schema.put("mode", 1);
        schema.put("preset", 8);
        schema.put("accent", -15732249);
        schema.put("cornerScale", 96);
        schema.put("fabHideStories", true);
        schema.put("wpRipples", false);
        return schema;
    }

    private static ProfileJsonEnvelope parse(String text) {
        return ProfileJsonEnvelope.read(text, schema());
    }

    @Test
    public void currentAndLegacyExportsReadAsTypedValues() {
        ProfileJsonEnvelope current = parse(schema().serialize());
        assertNotNull(current);
        assertEquals(1, current.optInt("v", 0));
        assertEquals(-15732249, current.optInt("accent", 0));
        assertEquals(96, current.optInt("cornerScale", 0));
        assertTrue(current.optBoolean("fabHideStories", false));
        assertFalse(current.optBoolean("wpRipples", true));

        ProfileJsonEnvelope legacy = parse(" {\n  \"mode\": 1,\n  \"preset\": 0,\n  \"wpRipples\": true\n } ");
        assertNotNull(legacy);
        assertEquals(ProfileJsonEnvelope.VERSION, legacy.optInt("v", ProfileJsonEnvelope.VERSION));
        assertEquals(0, legacy.optInt("preset", -1));
        assertEquals(110, legacy.optInt("cornerScale", 110));
        assertTrue(legacy.optBoolean("wpRipples", false));
    }

    @Test
    public void copyPasteRemainsCompatibleAcrossLocalesAndWithLegacyWhitespace() {
        Locale original = Locale.getDefault();
        Locale display = Locale.getDefault(Locale.Category.DISPLAY);
        Locale format = Locale.getDefault(Locale.Category.FORMAT);
        try {
            String current = schema().serialize();
            for (String tag : new String[]{"de-DE", "tr-TR", "ru-RU", "ar-EG", "hi-IN", "fa-IR"}) {
                Locale.setDefault(Locale.forLanguageTag(tag));
                assertEquals(tag, current, schema().serialize());
                ProfileJsonEnvelope imported = parse("\uFEFF\r\n" + current + "\r\n");
                assertNotNull(tag, imported);
                assertEquals(tag, -15732249, imported.optInt("accent", 0));
                assertEquals(tag, current, imported.serialize());

                ProfileJsonEnvelope legacy = parse("\r\n{\"preset\" : 0,\r\n \"mode\" : 1, \"wpRipples\" : false}");
                assertNotNull(tag, legacy);
                assertEquals(tag, 1, legacy.optInt("mode", 0));
                assertFalse(tag, legacy.optBoolean("wpRipples", true));
            }
        } finally {
            Locale.setDefault(original);
            Locale.setDefault(Locale.Category.DISPLAY, display);
            Locale.setDefault(Locale.Category.FORMAT, format);
        }
    }

    @Test
    public void wrongTypesDoNotProduceAnyUsableProfile() {
        for (String invalid : new String[]{"\"96\"", "true", "96.5", "96.0", "1e2", "2147483648", "null"}) {
            assertNull(invalid, parse("{\"mode\": 1, \"preset\": 0, \"cornerScale\": " + invalid + "}"));
        }
        assertNull(parse("{\"mode\": 1, \"preset\": 0, \"wpRipples\": \"true\"}"));
        assertNull(parse("{\"mode\": 1, \"preset\": 0, \"fabHideStories\": 1}"));
        assertNull(parse("{\"mode\": 1, \"preset\": 0, \"v\": \"1\"}"));
    }

    @Test
    public void rejectsDuplicateKeysAndIncompleteOrTrailingProfiles() {
        for (String invalid : new String[]{
                null,
                "",
                "   ",
                "[]",
                "{\"mode\": 1, \"preset\": 0",
                "{\"mode\": 1, \"preset\": 0, \"mode\": 0}",
                "{\"mode\": 1, \"preset\": 0} {\"mode\": 0}",
                "{\"mode\": 1, \"preset\": 0} trailing text",
                "{\"mode\": 1, \"preset\": 0,}",
                "{mode: 1, preset: 0}",
        }) {
            assertNull(invalid, parse(invalid));
        }
    }

    @Test
    public void unknownScalarsAreIgnoredButProfilesRemainFlat() {
        ProfileJsonEnvelope parsed = parse("{\"mode\": 1, \"preset\": 0, \"future\": 123, \"description\": \"color\"}");
        assertNotNull(parsed);
        assertEquals(0, parsed.optInt("future", 0));
        assertNull(parse("{\"mode\": 1, \"preset\": 0, \"future\": [1, 2]}"));
        assertNull(parse("{\"mode\": 1, \"preset\": 0, \"future\": {\"a\": 1}}"));
    }

    @Test
    public void skipCountComesFromTheActualReadAndIsNotExported() {
        ProfileJsonEnvelope parsed = parse("{\"mode\":1,\"preset\":4,\"future\":999,"
                + "\"note\":\"not a setting\",\"alternate\":false,\"optional\":null}");
        assertNotNull(parsed);
        assertEquals(4, parsed.skippedFields());
        assertEquals(4, parsed.optInt("preset", -1));
        assertEquals("{\"mode\":1,\"preset\":4}", parsed.serialize());
        assertEquals(0, parse(parsed.serialize()).skippedFields());
        assertEquals(0, parse(schema().serialize()).skippedFields());
    }

    @Test
    public void unknownFieldsDoNotRelaxStrictParsing() {
        assertNull(parse("{\"mode\":1,\"preset\":4,\"other\":true,\"other\":false}"));
        assertNull(parse("{\"mode\":1,\"preset\":4,\"other\":null,\"accent\":\"bad\"}"));
        assertNull(parse("{\"mode\":1,\"preset\":4,\"other\":0,\"future\":[]}"));
    }

    @Test
    public void enforcesBoundedInputBeforeParsing() {
        String minimal = "{\"mode\":1,\"preset\":0}";
        String limit = minimal + " ".repeat(ProfileJsonEnvelope.MAX_CHARS - minimal.length());
        assertNotNull(parse(limit));
        assertNull(parse(limit + " "));
    }

    @Test
    public void blankHintDoesNotAlterProfileRecognitionOrIgnoreInvalidText() {
        assertTrue(ProfileJsonEnvelope.isBlank(null));
        assertTrue(ProfileJsonEnvelope.isBlank(""));
        assertTrue(ProfileJsonEnvelope.isBlank(new StringBuilder("\uFEFF \t\n\u00A0")));
        assertFalse(ProfileJsonEnvelope.isBlank("{ }"));
        assertFalse(ProfileJsonEnvelope.isBlank(" \uFEFFtext"));
        assertFalse(ProfileJsonEnvelope.isBlank(" ".repeat(ProfileJsonEnvelope.MAX_CHARS + 1)));
    }

    @Test
    public void oversizedEditableIsRejectedWithoutMaterializingOrTruncatingIt() {
        CharSequence oversized = new CharSequence() {
            @Override
            public int length() {
                return ProfileJsonEnvelope.MAX_CHARS + 1;
            }

            @Override
            public char charAt(int index) {
                throw new AssertionError("Oversized input must not be read");
            }

            @Override
            public CharSequence subSequence(int start, int end) {
                throw new AssertionError("Oversized input must not be sliced");
            }

            @Override
            public String toString() {
                throw new AssertionError("Oversized input must not be copied");
            }
        };
        assertTrue(ProfileJsonEnvelope.isTooLong(oversized));
        assertFalse(ProfileJsonEnvelope.isBlank(oversized));
        assertNull(ProfileJsonEnvelope.read(oversized, schema()));
        assertNotNull(ProfileJsonEnvelope.read(new StringBuilder(schema().serialize()), schema()));
    }

    @Test
    public void generatedProfilesRoundTripButInterruptedCopiesDoNot() {
        Random random = new Random(39201);
        for (int i = 0; i < 200; i++) {
            ProfileJsonEnvelope generated = schema();
            generated.put("mode", random.nextInt(2));
            generated.put("preset", random.nextInt(9));
            generated.put("accent", random.nextInt());
            generated.put("cornerScale", 60 + random.nextInt(81));
            generated.put("fabHideStories", random.nextBoolean());
            generated.put("wpRipples", random.nextBoolean());
            String profile = generated.serialize();

            ProfileJsonEnvelope decoded = parse(profile);
            assertNotNull(decoded);
            assertEquals(profile, decoded.serialize());
            assertNull(parse(profile.substring(0, profile.length() - 1)));
            assertNull(parse(profile + "\n" + profile));
        }
    }

    @Test
    public void requiredIntegerFieldsCanBeValidatedBeforeInitializingSettings() {
        ProfileJsonEnvelope missing = parse("{\"mode\":1}");
        assertNotNull(missing);
        assertFalse(missing.intInRange("preset", 0, 8));

        ProfileJsonEnvelope outside = parse("{\"v\":2,\"mode\":-1,\"preset\":9}");
        assertNotNull(outside);
        assertEquals(2, outside.optInt("v", 1));
        assertFalse(outside.intInRange("mode", 0, 1));
        assertFalse(outside.intInRange("preset", 0, 8));
        assertTrue(parse("{\"mode\":1,\"preset\":8}").intInRange("preset", 0, 8));
    }

    @Test
    public void mismatchedPrimitivesAndNullSchemaNeverThrow() {
        ProfileJsonEnvelope envelope = new ProfileJsonEnvelope();
        envelope.put("mode", 1);
        envelope.put("wpRipples", true);
        envelope.put(null, 5);
        envelope.put(null, true);

        assertFalse(envelope.has(null));
        assertEquals(7, envelope.optInt("wpRipples", 7));
        assertFalse(envelope.intInRange("wpRipples", 0, 10));
        assertTrue(envelope.optBoolean("mode", true));
        assertFalse(envelope.optBoolean("mode", false));
        assertEquals(9, envelope.optInt(null, 9));
        assertTrue(envelope.optBoolean(null, true));
        assertFalse(envelope.intInRange(null, 0, 10));

        assertNull(ProfileJsonEnvelope.read("{\"mode\":1}", null));
        assertNull(parse("{\"mode\":1,\"preset\":NaN}"));
        assertNull(parse("{\"mode\":1,\"preset\":Infinity}"));
        assertNotNull(parse("{\"mode\":1,\"accent\":2147483647}"));
        assertNotNull(parse("{\"mode\":1,\"accent\":-2147483648}"));
        assertNull(parse("{\"mode\":1,\"accent\":-2147483649}"));
    }
}
