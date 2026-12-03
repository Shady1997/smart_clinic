package com.smartclinic.payments.gateway;

import org.junit.jupiter.api.Test;

import java.time.Instant;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Stripe-Signature: t=<unix>,v1=hex(HMAC-SHA256(secret, t + "." + payload)). */
class StripeSignatureTest {
    static final String SECRET = "whsec_test_123";
    static final String PAYLOAD = "{\"id\":\"evt_1\",\"type\":\"checkout.session.completed\"}";

    private static String header(long t, String payload, String secret) {
        return "t=" + t + ",v1=" + Hmac.hex("HmacSHA256", secret, t + "." + payload);
    }

    @Test
    void acceptsValidSignature() {
        long now = Instant.now().getEpochSecond();
        assertThatCode(() -> StripeSignature.verify(header(now, PAYLOAD, SECRET), PAYLOAD, SECRET, Instant.now())).doesNotThrowAnyException();
    }

    @Test
    void acceptsWhenAnyOfSeveralSignaturesMatches() {
        long now = Instant.now().getEpochSecond();
        String h = "t=" + now + ",v1=deadbeef," + header(now, PAYLOAD, SECRET).split(",")[1];
        assertThatCode(() -> StripeSignature.verify(h, PAYLOAD, SECRET, Instant.now())).doesNotThrowAnyException();
    }

    @Test
    void rejectsTamperedPayloadWrongSecretAndReplays() {
        long now = Instant.now().getEpochSecond();
        assertThatThrownBy(() -> StripeSignature.verify(header(now, PAYLOAD, SECRET), PAYLOAD.replace("evt_1", "evt_2"), SECRET, Instant.now()))
                .isInstanceOf(PaymentGateway.InvalidWebhookException.class);
        assertThatThrownBy(() -> StripeSignature.verify(header(now, PAYLOAD, "other"), PAYLOAD, SECRET, Instant.now()))
                .isInstanceOf(PaymentGateway.InvalidWebhookException.class);
        long old = now - 600;
        assertThatThrownBy(() -> StripeSignature.verify(header(old, PAYLOAD, SECRET), PAYLOAD, SECRET, Instant.now()))
                .isInstanceOf(PaymentGateway.InvalidWebhookException.class);
        assertThatThrownBy(() -> StripeSignature.verify(null, PAYLOAD, SECRET, Instant.now()))
                .isInstanceOf(PaymentGateway.InvalidWebhookException.class);
    }
}
