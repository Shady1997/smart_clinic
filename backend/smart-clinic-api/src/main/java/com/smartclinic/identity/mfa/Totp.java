package com.smartclinic.identity.mfa;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.ByteBuffer;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.OptionalLong;

/** RFC 6238 TOTP (HMAC-SHA1, 30 s step, 6 digits) — compatible with common authenticator apps. */
public final class Totp {
    public static final int PERIOD_SECONDS = 30;
    public static final int DIGITS = 6;
    private static final SecureRandom RANDOM = new SecureRandom();
    private Totp() {}

    public static String newSecret() {
        byte[] b = new byte[20];
        RANDOM.nextBytes(b);
        return Base32.encode(b);
    }

    public static long step(long epochSeconds) {
        return Math.floorDiv(epochSeconds, PERIOD_SECONDS);
    }

    public static String code(byte[] key, long step, int digits) {
        try {
            Mac mac = Mac.getInstance("HmacSHA1");
            mac.init(new SecretKeySpec(key, "HmacSHA1"));
            byte[] h = mac.doFinal(ByteBuffer.allocate(8).putLong(step).array());
            int o = h[h.length - 1] & 0x0F;
            int bin = ((h[o] & 0x7F) << 24) | ((h[o + 1] & 0xFF) << 16) | ((h[o + 2] & 0xFF) << 8) | (h[o + 3] & 0xFF);
            int mod = (int) Math.pow(10, digits);
            return String.format("%0" + digits + "d", bin % mod);
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    /**
     * Returns the matching time step within ±window steps (clock drift), so callers can
     * reject reuse of a step that was already accepted (replay protection).
     */
    public static OptionalLong verify(String base32Secret, String code, long epochSeconds, int window) {
        if (code == null || !code.matches("^\\d{" + DIGITS + "}$")) return OptionalLong.empty();
        byte[] key = Base32.decode(base32Secret);
        long now = step(epochSeconds);
        for (long s = now - window; s <= now + window; s++) {
            if (MessageDigest.isEqual(code(key, s, DIGITS).getBytes(), code.getBytes())) return OptionalLong.of(s);
        }
        return OptionalLong.empty();
    }
}
