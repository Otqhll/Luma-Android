package org.telegram.messenger.forkgram;

import org.junit.Test;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.zip.CRC32;
import java.util.zip.Deflater;

import static org.junit.Assert.*;

public class LumaStyleCodeTest {
    @Test
    public void roundTripsRealisticProfileCompactly() {
        String json = "{\"v\":1,\"mode\":1,\"preset\":6,\"accent\":-10453621,\"systemAccent\":false,"
                + "\"tonalCards\":true,\"motionStyle\":2,\"cornerScale\":105,\"bounce\":1,"
                + "\"sheen\":true,\"haptic\":1,\"fabShape\":1,\"fabStyle\":1,\"fabRadius\":18,"
                + "\"fabSize\":56,\"fabIconScale\":100,\"fabAlpha\":85,\"fabBorder\":10,"
                + "\"hdrStyle\":2,\"hdrCenter\":true,\"hdrHairline\":false,\"dockStyle\":0,"
                + "\"dockInd\":2,\"dockLabels\":0,\"dockRadius\":26,\"dockOpacity\":80,"
                + "\"rowStyle\":4,\"rowRadius\":18,\"rowMarginH\":8,\"rowGapV\":4,\"rowOpacity\":70,"
                + "\"bubbleRadius\":18,\"bubbleInAlpha\":82,\"bubbleOutAlpha\":90,\"bubbleRim\":true}";
        String code = LumaStyleCode.encode(json);
        assertNotNull(code);
        assertTrue(code.startsWith(LumaStyleCode.PREFIX));
        assertFalse(code.contains("\n"));
        assertFalse(code.contains("="));
        assertTrue(LumaStyleCode.isStyleCode(code));
        assertTrue("Expected compact code shorter than JSON", code.length() < json.length());
        assertEquals(json, LumaStyleCode.decode(code));
        assertEquals(json, LumaStyleCode.decode("  \n\uFEFF" + code + "  \n"));
    }

    @Test
    public void rejectsTamperedPrefixEmptyAndOversizedInputs() {
        String json = "{\"v\":1,\"mode\":1,\"preset\":0,\"accent\":0}";
        String code = LumaStyleCode.encode(json);
        assertNotNull(code);

        // Flip one payload character -> CRC32 or inflate must reject.
        char[] chars = code.toCharArray();
        int idx = chars.length - 2;
        chars[idx] = chars[idx] == 'A' ? 'B' : 'A';
        assertNull(LumaStyleCode.decode(new String(chars)));

        assertFalse(LumaStyleCode.isStyleCode(null));
        assertFalse(LumaStyleCode.isStyleCode(""));
        assertFalse(LumaStyleCode.isStyleCode("{\"v\":1}"));
        assertNull(LumaStyleCode.decode("LUMA1:"));
        assertNull(LumaStyleCode.decode("LUMA1:!!!invalid!!!"));
        assertNull(LumaStyleCode.decode(code.substring(0, code.length() - 3)));
        assertNull(LumaStyleCode.encode(""));
        assertNull(LumaStyleCode.encode(null));

        char[] huge = new char[LumaStyleCode.MAX_CODE_CHARS + 10];
        Arrays.fill(huge, 'A');
        System.arraycopy(LumaStyleCode.PREFIX.toCharArray(), 0, huge, 0, LumaStyleCode.PREFIX.length());
        assertFalse(LumaStyleCode.isStyleCode(new String(huge)));
        assertNull(LumaStyleCode.decode(new String(huge)));
    }

    @Test
    public void base64UrlRoundTripsEveryRemainder() {
        for (int len = 1; len <= 10; len++) {
            byte[] data = new byte[len];
            for (int i = 0; i < len; i++) data[i] = (byte) (i * 37 + 13);
            String enc = LumaStyleCode.encodeBase64Url(data);
            assertArrayEquals(data, LumaStyleCode.decodeBase64Url(enc));
        }
        assertNull(LumaStyleCode.decodeBase64Url(""));
        assertNull(LumaStyleCode.decodeBase64Url("A"));
        assertNull(LumaStyleCode.decodeBase64Url(null));
        assertNull(LumaStyleCode.encodeBase64Url(null));
    }

    @Test
    public void base64UrlRejectsNonCanonicalPaddingBits() {
        String oneByte = LumaStyleCode.encodeBase64Url(new byte[]{0x01});
        assertEquals("AQ", oneByte);
        assertNull(LumaStyleCode.decodeBase64Url("AR"));
        assertNull(LumaStyleCode.decodeBase64Url("AS"));
        assertNull(LumaStyleCode.decodeBase64Url("Af"));

        String twoBytes = LumaStyleCode.encodeBase64Url(new byte[]{0x00, 0x01});
        assertEquals("AAE", twoBytes);
        assertNull(LumaStyleCode.decodeBase64Url("AAF"));
        assertNull(LumaStyleCode.decodeBase64Url("AAG"));
        assertNull(LumaStyleCode.decodeBase64Url("AAH"));
    }

    @Test
    public void rejectsInvalidUtf8EvenWithMatchingCrcAndRejectsUnpairedSurrogates() {
        assertNull(LumaStyleCode.encode("{\"bad\":\"\ud800\"}"));

        byte[] invalidUtf8 = new byte[]{(byte) 0xFF, (byte) 0xC3, 0x28};
        CRC32 crc = new CRC32();
        crc.update(invalidUtf8);
        long checksum = crc.getValue();

        Deflater deflater = new Deflater(Deflater.DEFAULT_COMPRESSION, true);
        deflater.setInput(invalidUtf8);
        deflater.finish();
        ByteArrayOutputStream compressed = new ByteArrayOutputStream();
        byte[] buf = new byte[64];
        while (!deflater.finished()) {
            int n = deflater.deflate(buf);
            if (n > 0) compressed.write(buf, 0, n);
        }
        deflater.end();

        byte[] comp = compressed.toByteArray();
        byte[] packet = new byte[4 + comp.length];
        packet[0] = (byte) ((checksum >>> 24) & 0xFF);
        packet[1] = (byte) ((checksum >>> 16) & 0xFF);
        packet[2] = (byte) ((checksum >>> 8) & 0xFF);
        packet[3] = (byte) (checksum & 0xFF);
        System.arraycopy(comp, 0, packet, 4, comp.length);

        String forged = LumaStyleCode.PREFIX + LumaStyleCode.encodeBase64Url(packet);
        assertNull(LumaStyleCode.decode(forged));
    }

    @Test
    public void roundTripsMultibyteUtf8Content() {
        String json = "{\"v\":1,\"label\":\"Привет 🎨\"}";
        String code = LumaStyleCode.encode(json);
        assertNotNull(code);
        assertEquals(json, LumaStyleCode.decode(code));
        assertTrue(json.getBytes(StandardCharsets.UTF_8).length > json.length());
    }
}
