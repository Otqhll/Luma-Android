package org.telegram.messenger.forkgram;

import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.util.Arrays;

import javax.crypto.Cipher;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;

/** The key is created by Android Keystore. Never serialize it with the ciphertext. */
public final class ClientSecretEnvelope {
    private static final int IV = 12, SIZE = 32, TAG = 16;

    private ClientSecretEnvelope() {}

    public static boolean valid(CharSequence value) {
        if (value == null || value.length() != SIZE) return false;
        for (int i = 0; i < SIZE; i++) {
            char c = value.charAt(i);
            if (!(c >= '0' && c <= '9' || c >= 'a' && c <= 'f' || c >= 'A' && c <= 'F')) return false;
        }
        return true;
    }

    public static byte[] seal(String input, SecretKey key, int id) throws GeneralSecurityException {
        if (!valid(input)) throw new GeneralSecurityException();
        Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(Cipher.ENCRYPT_MODE, key);
        cipher.updateAAD(("mod-client-v1:" + id).getBytes(StandardCharsets.US_ASCII));
        byte[] iv = cipher.getIV();
        if (iv.length != IV) throw new GeneralSecurityException();
        byte[] bytes = input.getBytes(StandardCharsets.US_ASCII);
        try {
            byte[] result = Arrays.copyOf(iv, IV + SIZE + TAG);
            if (cipher.doFinal(bytes, 0, SIZE, result, IV) != SIZE + TAG) throw new GeneralSecurityException();
            return result;
        } finally {
            Arrays.fill(bytes, (byte) 0);
        }
    }

    public static String open(byte[] record, SecretKey key, int id) throws GeneralSecurityException {
        if (record.length != IV + SIZE + TAG) throw new GeneralSecurityException();
        Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(Cipher.DECRYPT_MODE, key, new GCMParameterSpec(TAG * 8, record, 0, IV));
        cipher.updateAAD(("mod-client-v1:" + id).getBytes(StandardCharsets.US_ASCII));
        byte[] bytes = cipher.doFinal(record, IV, SIZE + TAG);
        try {
            String result = new String(bytes, StandardCharsets.US_ASCII);
            if (!valid(result)) throw new GeneralSecurityException();
            return result;
        } finally {
            Arrays.fill(bytes, (byte) 0);
        }
    }
}
