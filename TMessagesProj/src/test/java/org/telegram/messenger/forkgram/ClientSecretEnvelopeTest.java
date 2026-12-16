package org.telegram.messenger.forkgram;

import org.junit.Test;

import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.util.Arrays;
import java.util.UUID;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;

import static org.junit.Assert.*;

public class ClientSecretEnvelopeTest {
    private static String synthetic() { return UUID.randomUUID().toString().replace("-", ""); }

    @Test public void roundTripWithFreshNonces() throws Exception {
        SecretKey key = KeyGenerator.getInstance("AES").generateKey();
        String value = synthetic();
        byte[] a = ClientSecretEnvelope.seal(value, key, 237);
        byte[] b = ClientSecretEnvelope.seal(value, key, 237);
        assertFalse(Arrays.equals(a, b));
        assertFalse(new String(a, StandardCharsets.ISO_8859_1).contains(value));
        assertEquals(value, ClientSecretEnvelope.open(a, key, 237));
        assertEquals(value, ClientSecretEnvelope.open(b, key, 237));
    }

    @Test public void rejectsWrongKeyAppAndTampering() throws Exception {
        KeyGenerator generator = KeyGenerator.getInstance("AES");
        SecretKey key = generator.generateKey();
        byte[] record = ClientSecretEnvelope.seal(synthetic(), key, 237);
        assertThrows(GeneralSecurityException.class, () -> ClientSecretEnvelope.open(record, generator.generateKey(), 237));
        assertThrows(GeneralSecurityException.class, () -> ClientSecretEnvelope.open(record, key, 238));
        assertThrows(GeneralSecurityException.class, () -> ClientSecretEnvelope.open(Arrays.copyOf(record, 32), key, 237));
        for (int index : new int[]{0, 12, record.length - 1}) {
            byte[] changed = record.clone();
            changed[index] ^= 1;
            assertThrows(GeneralSecurityException.class, () -> ClientSecretEnvelope.open(changed, key, 237));
        }
    }

    @Test public void strictFormat() {
        assertTrue(ClientSecretEnvelope.valid(synthetic()));
        assertTrue(ClientSecretEnvelope.valid(synthetic().toUpperCase(java.util.Locale.ROOT)));
        assertFalse(ClientSecretEnvelope.valid(null));
        assertFalse(ClientSecretEnvelope.valid("z".repeat(32)));
        assertFalse(ClientSecretEnvelope.valid(synthetic() + "\n"));
        assertFalse(ClientSecretEnvelope.valid("0123"));
    }
}
