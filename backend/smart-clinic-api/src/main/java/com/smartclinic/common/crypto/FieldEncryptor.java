package com.smartclinic.common.crypto;

import com.smartclinic.config.AppProperties;
import org.springframework.stereotype.Component;

import javax.crypto.Cipher;
import javax.crypto.Mac;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.HexFormat;

/**
 * AES-256-GCM for sensitive identifiers (e.g. national ID) plus a keyed HMAC for
 * exact-match lookups without storing plaintext. In production, replace the static
 * key with KMS envelope encryption and store a key id with each ciphertext for rotation.
 */
@Component
public class FieldEncryptor {
    private static final int IV_LEN = 12;
    private static final int TAG_BITS = 128;
    private final SecretKeySpec aesKey;
    private final SecretKeySpec hmacKey;
    private final SecureRandom random = new SecureRandom();

    public FieldEncryptor(AppProperties props) {
        byte[] key = Base64.getDecoder().decode(require(props.security().fieldEncryptionKey(), "FIELD_ENCRYPTION_KEY"));
        if (key.length != 32) throw new IllegalStateException("FIELD_ENCRYPTION_KEY must be 32 bytes (base64)");
        this.aesKey = new SecretKeySpec(key, "AES");
        this.hmacKey = new SecretKeySpec(
                require(props.security().identityHmacKey(), "IDENTITY_HMAC_KEY").getBytes(StandardCharsets.UTF_8),
                "HmacSHA256");
    }

    private static String require(String v, String name) {
        if (v == null || v.isBlank()) throw new IllegalStateException(name + " is not configured (for local development, run with the \"dev\" profile: -Dspring.profiles.active=dev)");
        return v;
    }

    public String encrypt(String plaintext) {
        try {
            byte[] iv = new byte[IV_LEN];
            random.nextBytes(iv);
            Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
            c.init(Cipher.ENCRYPT_MODE, aesKey, new GCMParameterSpec(TAG_BITS, iv));
            byte[] ct = c.doFinal(plaintext.getBytes(StandardCharsets.UTF_8));
            return Base64.getEncoder().encodeToString(ByteBuffer.allocate(IV_LEN + ct.length).put(iv).put(ct).array());
        } catch (Exception e) {
            throw new IllegalStateException("Encryption failed", e);
        }
    }

    public String decrypt(String encoded) {
        try {
            byte[] all = Base64.getDecoder().decode(encoded);
            Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
            c.init(Cipher.DECRYPT_MODE, aesKey, new GCMParameterSpec(TAG_BITS, all, 0, IV_LEN));
            return new String(c.doFinal(all, IV_LEN, all.length - IV_LEN), StandardCharsets.UTF_8);
        } catch (Exception e) {
            throw new IllegalStateException("Decryption failed", e);
        }
    }

    /** Deterministic keyed hash for lookups, scoped (e.g. by country) to avoid cross-format collisions. */
    public String searchHash(String scope, String value) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(hmacKey);
            return HexFormat.of().formatHex(mac.doFinal((scope + ":" + value).getBytes(StandardCharsets.UTF_8)));
        } catch (Exception e) {
            throw new IllegalStateException("Hashing failed", e);
        }
    }
}
