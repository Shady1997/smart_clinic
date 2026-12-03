package com.smartclinic.payments.gateway;

import com.smartclinic.payments.gateway.PaymentGateway.InvalidWebhookException;
import java.time.Duration;
import java.time.Instant;
import java.util.*;

/** Verifies Stripe-Signature headers (HMAC-SHA256 over "t.payload", 5-minute tolerance). Pure; unit-tested. */
public final class StripeSignature {
    static final Duration TOLERANCE = Duration.ofMinutes(5);

    private StripeSignature() {}

    public static void verify(String header, String payload, String secret, Instant now) {
        if (header == null || secret == null || secret.isBlank()) throw new InvalidWebhookException("Missing Stripe signature");
        String t = null;
        List<String> sigs = new ArrayList<>();
        for (String part : header.split(",")) {
            String[] kv = part.trim().split("=", 2);
            if (kv.length != 2) continue;
            if (kv[0].equals("t")) t = kv[1];
            if (kv[0].equals("v1")) sigs.add(kv[1]);
        }
        if (t == null || sigs.isEmpty()) throw new InvalidWebhookException("Malformed Stripe signature");
        long ts;
        try { ts = Long.parseLong(t); } catch (NumberFormatException e) { throw new InvalidWebhookException("Bad timestamp"); }
        if (Duration.between(Instant.ofEpochSecond(ts), now).abs().compareTo(TOLERANCE) > 0) {
            throw new InvalidWebhookException("Stripe signature outside tolerance (possible replay)");
        }
        String expected = Hmac.hex("HmacSHA256", secret, t + "." + payload);
        if (sigs.stream().noneMatch(s -> Hmac.equalsHex(expected, s))) throw new InvalidWebhookException("Bad Stripe signature");
    }
}
