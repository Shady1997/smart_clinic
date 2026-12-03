package com.smartclinic.common;

import com.smartclinic.common.crypto.FieldEncryptor;
import com.smartclinic.common.crypto.Tokens;
import com.smartclinic.config.AppProperties;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.Base64;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class FieldEncryptorTest {
    static AppProperties props(String key, String hmac) {
        return new AppProperties(new AppProperties.Security("x", Duration.ofMinutes(15), Duration.ofDays(1), true, key, hmac, List.of()),
                null, null, null, null, null, null, null, null, null, null, null, null, null, null);
    }

    static final String KEY = Base64.getEncoder().encodeToString(new byte[32]);
    final FieldEncryptor enc = new FieldEncryptor(props(KEY, "hmac-key"));

    @Test
    void roundTripsAndUsesAFreshIvEachTime() {
        String a = enc.encrypt("29001010101234");
        String b = enc.encrypt("29001010101234");
        assertThat(a).isNotEqualTo(b);
        assertThat(enc.decrypt(a)).isEqualTo("29001010101234");
        assertThat(enc.decrypt(enc.encrypt("رقم قومي"))).isEqualTo("رقم قومي");
    }

    @Test
    void tamperingIsDetected() {
        byte[] raw = Base64.getDecoder().decode(enc.encrypt("secret"));
        raw[raw.length - 1] ^= 1;
        assertThatThrownBy(() -> enc.decrypt(Base64.getEncoder().encodeToString(raw))).isInstanceOf(IllegalStateException.class);
    }

    @Test
    void searchHashIsDeterministicScopedAndKeyed() {
        assertThat(enc.searchHash("EG", "123")).isEqualTo(enc.searchHash("EG", "123"));
        assertThat(enc.searchHash("EG", "123")).isNotEqualTo(enc.searchHash("SA", "123"));
        assertThat(new FieldEncryptor(props(KEY, "other-key")).searchHash("EG", "123")).isNotEqualTo(enc.searchHash("EG", "123"));
    }

    @Test
    void misconfiguredKeysFailAtStartup() {
        assertThatThrownBy(() -> new FieldEncryptor(props(null, "h"))).isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> new FieldEncryptor(props(Base64.getEncoder().encodeToString(new byte[16]), "h"))).isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> new FieldEncryptor(props(KEY, " "))).isInstanceOf(IllegalStateException.class);
    }

    @Test
    void tokensAreRandomAndHashedConsistently() {
        String t1 = Tokens.newToken(), t2 = Tokens.newToken();
        assertThat(t1).isNotEqualTo(t2);
        assertThat(t1.length()).isGreaterThanOrEqualTo(40);
        assertThat(Tokens.sha256(t1)).isEqualTo(Tokens.sha256(t1)).hasSize(64);
    }
}
