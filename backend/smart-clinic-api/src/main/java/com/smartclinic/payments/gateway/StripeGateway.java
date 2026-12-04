package com.smartclinic.payments.gateway;

import com.smartclinic.common.Json;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import com.smartclinic.config.AppProperties;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.*;
import java.util.stream.Collectors;

/**
 * Stripe Checkout via the REST API (no SDK). Webhooks are verified with the Stripe-Signature header:
 * HMAC-SHA256 of "timestamp.payload" with the endpoint secret, within a 5-minute tolerance.
 * Stripe's three-decimal currencies (KWD, BHD, JOD, OMR) require amounts divisible by 10.
 */
@Component
@ConditionalOnProperty(name = "app.payments.stripe.enabled", havingValue = "true")
public class StripeGateway implements PaymentGateway {
    public static final String CODE = "STRIPE";
    private static final String API = "https://api.stripe.com/v1/";
    static final Duration TOLERANCE = Duration.ofMinutes(5);
    private static final Set<String> THREE_DECIMAL = Set.of("KWD", "BHD", "JOD", "OMR", "TND");

    private final String secretKey;
    private final String webhookSecret;
    private final ObjectMapper mapper;
    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build();

    @org.springframework.beans.factory.annotation.Autowired
    public StripeGateway(AppProperties props, ObjectMapper mapper) {
        this(props.payments().stripe().secretKey(), props.payments().stripe().webhookSecret(), mapper);
    }

    StripeGateway(String secretKey, String webhookSecret, ObjectMapper mapper) {
        this.secretKey = secretKey;
        this.webhookSecret = webhookSecret;
        this.mapper = mapper;
    }

    @Override public String code() { return CODE; }
    @Override public boolean supportsCurrency(String currency) { return true; }

    @Override
    public Checkout createCheckout(CheckoutRequest r) {
        long amount = r.amountMinor();
        if (THREE_DECIMAL.contains(r.currency()) && amount % 10 != 0) amount = (amount / 10) * 10; // Stripe rule
        Map<String, String> form = new LinkedHashMap<>();
        form.put("mode", "payment");
        form.put("success_url", r.returnUrl());
        form.put("cancel_url", r.returnUrl());
        form.put("client_reference_id", r.paymentId());
        form.put("metadata[paymentId]", r.paymentId());
        form.put("payment_intent_data[metadata][paymentId]", r.paymentId());
        form.put("line_items[0][quantity]", "1");
        form.put("line_items[0][price_data][currency]", r.currency().toLowerCase(Locale.ROOT));
        form.put("line_items[0][price_data][unit_amount]", String.valueOf(amount));
        form.put("line_items[0][price_data][product_data][name]", r.description());
        // Stripe requires 30 minutes minimum; our own expiry job releases the slot earlier if unpaid.
        form.put("expires_at", String.valueOf(Instant.now().plusSeconds(Math.max(r.expiresInSeconds(), 1800) + 60).getEpochSecond()));
        if (r.customerEmail() != null) form.put("customer_email", r.customerEmail());
        JsonNode s = post("checkout/sessions", form, r.paymentId());
        return new Checkout(Json.text(s.path("id")), Json.text(s.path("url")));
    }

    @Override
    public WebhookEvent verifyWebhook(Map<String, String> headers, Map<String, String> query, String rawBody) {
        verifySignature(headers.get("stripe-signature"), rawBody, webhookSecret, Instant.now());
        try {
            JsonNode e = mapper.readTree(rawBody);
            JsonNode o = e.path("data").path("object");
            String type = Json.text(e.path("type"));
            return switch (type) {
                case "checkout.session.completed", "checkout.session.async_payment_succeeded" ->
                        new WebhookEvent(Json.text(e.path("id")), type, Json.text(o.path("id")), Json.text(o.path("payment_intent"), null),
                                "paid".equals(Json.text(o.path("payment_status"))) ? EventStatus.PAID : EventStatus.PENDING,
                                o.path("amount_total").asLong(), Json.text(o.path("currency"), "").toUpperCase(Locale.ROOT),
                                Json.text(o.path("metadata").path("paymentId"), null));
                case "checkout.session.async_payment_failed" ->
                        new WebhookEvent(Json.text(e.path("id")), type, Json.text(o.path("id")), null, EventStatus.FAILED, null, null,
                                Json.text(o.path("metadata").path("paymentId"), null));
                case "checkout.session.expired" ->
                        new WebhookEvent(Json.text(e.path("id")), type, Json.text(o.path("id")), null, EventStatus.EXPIRED, null, null,
                                Json.text(o.path("metadata").path("paymentId"), null));
                default -> new WebhookEvent(Json.text(e.path("id")), type, null, null, EventStatus.IGNORED, null, null, null);
            };
        } catch (InvalidWebhookException ex) {
            throw ex;
        } catch (Exception ex) {
            throw new InvalidWebhookException("Malformed Stripe event");
        }
    }

    /** Stripe-Signature: t=1700000000,v1=hex[,v1=hex...] */
    static void verifySignature(String header, String payload, String secret, Instant now) {
        StripeSignature.verify(header, payload, secret, now);
    }

    @Override
    public RefundResult refund(String providerTransactionId, String providerReference, long amountMinor, String currency) {
        if (providerTransactionId == null) return new RefundResult(false, null, "No payment intent recorded");
        try {
            JsonNode r = post("refunds", Map.of("payment_intent", providerTransactionId, "amount", String.valueOf(amountMinor)),
                    "refund-" + providerTransactionId + "-" + amountMinor);
            return new RefundResult(true, Json.text(r.path("id")), null);
        } catch (ProviderException e) {
            return new RefundResult(false, null, e.getMessage());
        }
    }

    @Override
    public Optional<WebhookEvent> fetchStatus(String providerReference) {
        try {
            HttpRequest req = HttpRequest.newBuilder(URI.create(API + "checkout/sessions/" + URLEncoder.encode(providerReference, StandardCharsets.UTF_8)))
                    .header("Authorization", "Bearer " + secretKey).timeout(Duration.ofSeconds(20)).GET().build();
            HttpResponse<String> res = http.send(req, HttpResponse.BodyHandlers.ofString());
            if (res.statusCode() != 200) return Optional.empty();
            JsonNode o = mapper.readTree(res.body());
            EventStatus st = "paid".equals(Json.text(o.path("payment_status"))) ? EventStatus.PAID
                    : "expired".equals(Json.text(o.path("status"))) ? EventStatus.EXPIRED : EventStatus.PENDING;
            return Optional.of(new WebhookEvent("poll:" + providerReference + ":" + st, "poll", providerReference,
                    Json.text(o.path("payment_intent"), null), st, o.path("amount_total").asLong(),
                    Json.text(o.path("currency"), "").toUpperCase(Locale.ROOT), Json.text(o.path("metadata").path("paymentId"), null)));
        } catch (Exception e) {
            return Optional.empty();
        }
    }

    private JsonNode post(String path, Map<String, String> form, String idempotencyKey) {
        String body = form.entrySet().stream()
                .map(e -> URLEncoder.encode(e.getKey(), StandardCharsets.UTF_8) + "=" + URLEncoder.encode(e.getValue(), StandardCharsets.UTF_8))
                .collect(Collectors.joining("&"));
        try {
            HttpRequest req = HttpRequest.newBuilder(URI.create(API + path))
                    .header("Authorization", "Bearer " + secretKey)
                    .header("Content-Type", "application/x-www-form-urlencoded")
                    .header("Idempotency-Key", idempotencyKey)
                    .timeout(Duration.ofSeconds(30))
                    .POST(HttpRequest.BodyPublishers.ofString(body)).build();
            HttpResponse<String> res = http.send(req, HttpResponse.BodyHandlers.ofString());
            if (res.statusCode() / 100 != 2) throw new ProviderException("Stripe returned " + res.statusCode(), null);
            return mapper.readTree(res.body());
        } catch (ProviderException e) {
            throw e;
        } catch (Exception e) {
            throw new ProviderException("Stripe is not reachable", e);
        }
    }
}
