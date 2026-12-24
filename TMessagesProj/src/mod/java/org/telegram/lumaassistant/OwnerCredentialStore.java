package org.telegram.lumaassistant;

import android.content.Context;
import android.content.SharedPreferences;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;
import android.util.Base64;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.Key;
import java.security.KeyStore;
import java.security.MessageDigest;
import java.security.ProviderException;
import java.security.SecureRandom;
import java.util.Arrays;

import javax.crypto.Cipher;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;

/** Account-scoped credential. Its plaintext is never persisted, displayed or written to the clipboard. */
final class OwnerCredentialStore {
    private static final String PROVIDER = "AndroidKeyStore";
    private static final String ALIAS_PREFIX = "luma.qwen.owner.v1.";
    private static final String TRANSFORM = "AES/GCM/NoPadding";
    private static final int IV_BYTES = 12;
    private static final int TOKEN_BYTES = 32;
    private static final int FLAGS = Base64.URL_SAFE | Base64.NO_PADDING | Base64.NO_WRAP;

    private OwnerCredentialStore() {}

    static synchronized String existingToken(Context app, long userId) {
        if (app == null || userId <= 0) return null;
        try {
            String stored = preferences(app).getString(Long.toString(userId), null);
            return stored == null ? null : read(userId, stored);
        } catch (GeneralSecurityException | IOException | IllegalArgumentException | ProviderException e) {
            return null;
        }
    }

    static synchronized String createOrGetFingerprint(Context app, long userId) {
        if (app == null || userId <= 0) return null;
        try {
            SharedPreferences prefs = preferences(app);
            String key = Long.toString(userId);
            String stored = prefs.getString(key, null);
            if (stored != null) {
                try {
                    String token = read(userId, stored);
                    if (token != null) return fingerprint(token);
                } catch (GeneralSecurityException | IOException | IllegalArgumentException | ProviderException ignored) {
                    // Key invalidated or ciphertext corrupted; clear and regenerate below.
                }
                prefs.edit().remove(key).apply();
                deleteKey(userId);
            }
            byte[] generated = new byte[TOKEN_BYTES];
            new SecureRandom().nextBytes(generated);
            try {
                SecretKey localKey = getKey(userId, true);
                if (localKey == null) return null;
                Cipher cipher = Cipher.getInstance(TRANSFORM);
                cipher.init(Cipher.ENCRYPT_MODE, localKey);
                cipher.updateAAD(aad(userId));
                byte[] iv = cipher.getIV();
                if (iv == null || iv.length != IV_BYTES) return null;
                byte[] encrypted = cipher.doFinal(generated);
                byte[] blob = Arrays.copyOf(iv, IV_BYTES + encrypted.length);
                System.arraycopy(encrypted, 0, blob, IV_BYTES, encrypted.length);
                String encoded = Base64.encodeToString(blob, FLAGS);
                if (!prefs.edit().putString(key, encoded).commit()) return null;
                return fingerprint(Base64.encodeToString(generated, FLAGS));
            } finally {
                Arrays.fill(generated, (byte) 0);
            }
        } catch (GeneralSecurityException | IOException | IllegalArgumentException | ProviderException e) {
            return null;
        }
    }

    private static SharedPreferences preferences(Context app) {
        // App backup is disabled. Neither this ciphertext nor its Keystore key is synced.
        Context ctx = app.getApplicationContext();
        return (ctx != null ? ctx : app).getSharedPreferences("luma_qwen_owner_v1", Context.MODE_PRIVATE);
    }

    private static void deleteKey(long userId) {
        try {
            KeyStore store = KeyStore.getInstance(PROVIDER);
            store.load(null);
            store.deleteEntry(ALIAS_PREFIX + userId);
        } catch (GeneralSecurityException | IOException | ProviderException ignored) {
        }
    }

    private static SecretKey getKey(long userId, boolean create) throws GeneralSecurityException, IOException {
        KeyStore store = KeyStore.getInstance(PROVIDER);
        store.load(null);
        String alias = ALIAS_PREFIX + userId;
        Key existing = store.getKey(alias, null);
        if (existing != null || !create) return existing instanceof SecretKey ? (SecretKey) existing : null;
        KeyGenerator generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, PROVIDER);
        generator.init(new KeyGenParameterSpec.Builder(alias,
                KeyProperties.PURPOSE_ENCRYPT | KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setRandomizedEncryptionRequired(true)
                .setKeySize(256)
                .build());
        return generator.generateKey();
    }

    private static byte[] aad(long userId) {
        return (ALIAS_PREFIX + userId).getBytes(StandardCharsets.US_ASCII);
    }

    private static String read(long userId, String stored) throws GeneralSecurityException, IOException {
        byte[] blob = Base64.decode(stored, FLAGS);
        if (blob.length != IV_BYTES + TOKEN_BYTES + 16) return null;
        SecretKey localKey = getKey(userId, false);
        if (localKey == null) return null;
        Cipher cipher = Cipher.getInstance(TRANSFORM);
        cipher.init(Cipher.DECRYPT_MODE, localKey, new GCMParameterSpec(128, blob, 0, IV_BYTES));
        cipher.updateAAD(aad(userId));
        byte[] decoded = cipher.doFinal(blob, IV_BYTES, blob.length - IV_BYTES);
        try {
            return decoded.length == TOKEN_BYTES ? Base64.encodeToString(decoded, FLAGS) : null;
        } finally {
            Arrays.fill(decoded, (byte) 0);
        }
    }

    static String fingerprint(String token) throws GeneralSecurityException {
        byte[] digest = MessageDigest.getInstance("SHA-256").digest(token.getBytes(StandardCharsets.US_ASCII));
        char[] result = new char[digest.length * 2];
        String hex = "0123456789abcdef";
        for (int i = 0; i < digest.length; i++) {
            result[i * 2] = hex.charAt((digest[i] & 0xFF) >>> 4);
            result[i * 2 + 1] = hex.charAt(digest[i] & 0xF);
        }
        return new String(result);
    }
}
