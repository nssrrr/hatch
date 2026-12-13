package com.hatch.engine.secret;

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.HexFormat;
import javax.crypto.Cipher;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

// Encrypts webhook secrets at rest with AES-256-GCM, so the database alone never gives one away. The key is
// ENGINE_ENCRYPTION_KEY (64 hex characters) from the server's .env, never in git or the database: the engine's own, not the connector's. Each value gets its own
// random IV, stored in front of the ciphertext. GCM also detects a stored value that was tampered with.
@Component
class SecretCipher {

    private static final int IV_BYTES = 12;
    private static final int TAG_BITS = 128;
    private static final int KEY_BYTES = 32;

    private final SecureRandom random = new SecureRandom();
    private final String hexKey;

    // Read on use, not at startup: a missing key only fails what needs a secret (Webhook steps and the Settings card)
    SecretCipher(@Value("${hatch.engine.encryption-key:}") String hexKey) {
        this.hexKey = hexKey;
    }

    String encrypt(String secret) {
        byte[] iv = new byte[IV_BYTES];
        random.nextBytes(iv);
        byte[] ciphertext = crypt(Cipher.ENCRYPT_MODE, iv, secret.getBytes(StandardCharsets.UTF_8));
        ByteBuffer stored = ByteBuffer.allocate(iv.length + ciphertext.length);
        stored.put(iv).put(ciphertext);
        return Base64.getEncoder().encodeToString(stored.array());
    }

    String decrypt(String stored) {
        ByteBuffer bytes = ByteBuffer.wrap(Base64.getDecoder().decode(stored));
        byte[] iv = new byte[IV_BYTES];
        bytes.get(iv);
        byte[] ciphertext = new byte[bytes.remaining()];
        bytes.get(ciphertext);
        return new String(crypt(Cipher.DECRYPT_MODE, iv, ciphertext), StandardCharsets.UTF_8);
    }

    private byte[] crypt(int mode, byte[] iv, byte[] input) {
        try {
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(mode, key(), new GCMParameterSpec(TAG_BITS, iv));
            return cipher.doFinal(input);
        } catch (GeneralSecurityException failed) {
            throw new IllegalStateException("Couldn't encrypt or decrypt a webhook secret with ENGINE_ENCRYPTION_KEY", failed);
        }
    }

    private SecretKey key() {
        if (hexKey.isBlank()) throw new IllegalStateException("ENGINE_ENCRYPTION_KEY is not set, so webhook secrets can't be encrypted or read");
        byte[] key = HexFormat.of().parseHex(hexKey);
        if (key.length != KEY_BYTES) throw new IllegalStateException("ENGINE_ENCRYPTION_KEY must be 64 hex characters (32 bytes) for AES-256, but it is " + key.length + " bytes");
        return new SecretKeySpec(key, "AES");
    }
}
