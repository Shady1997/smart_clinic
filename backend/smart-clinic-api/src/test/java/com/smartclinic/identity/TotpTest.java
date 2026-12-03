package com.smartclinic.identity;

import com.smartclinic.identity.mfa.Base32;
import com.smartclinic.identity.mfa.Totp;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;

import static org.assertj.core.api.Assertions.assertThat;

class TotpTest {
    private static final byte[] RFC_KEY = "12345678901234567890".getBytes(StandardCharsets.US_ASCII);

    @Test
    void matchesRfc6238TestVectors() {
        // RFC 6238 Appendix B (SHA-1), 8 digits
        assertThat(Totp.code(RFC_KEY, Totp.step(59), 8)).isEqualTo("94287082");
        assertThat(Totp.code(RFC_KEY, Totp.step(1111111109), 8)).isEqualTo("07081804");
        assertThat(Totp.code(RFC_KEY, Totp.step(1234567890), 8)).isEqualTo("89005924");
        assertThat(Totp.code(RFC_KEY, Totp.step(2000000000), 8)).isEqualTo("69279037");
    }

    @Test
    void verifiesWithinDriftWindowOnly() {
        String secret = Base32.encode(RFC_KEY);
        String now = Totp.code(RFC_KEY, Totp.step(1234567890), 6);
        assertThat(Totp.verify(secret, now, 1234567890, 1)).isPresent();
        assertThat(Totp.verify(secret, now, 1234567890 + 30, 1)).isPresent();   // one step late: accepted
        assertThat(Totp.verify(secret, now, 1234567890 + 90, 1)).isEmpty();     // three steps late: rejected
        assertThat(Totp.verify(secret, "12345", 1234567890, 1)).isEmpty();
        assertThat(Totp.verify(secret, null, 1234567890, 1)).isEmpty();
    }

    @Test
    void base32RoundTrips() {
        assertThat(Base32.encode(RFC_KEY)).isEqualTo("GEZDGNBVGY3TQOJQGEZDGNBVGY3TQOJQ");
        assertThat(Base32.decode("GEZDGNBVGY3TQOJQGEZDGNBVGY3TQOJQ")).isEqualTo(RFC_KEY);
        assertThat(Base32.decode(Totp.newSecret())).hasSize(20);
    }
}
