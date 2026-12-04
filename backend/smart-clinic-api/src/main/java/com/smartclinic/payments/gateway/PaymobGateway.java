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
import java.util.*;

/**
 * Paymob (Egypt) via the Intention API + Unified Checkout. Transaction-processed callbacks are
 * verified with Paymob's HMAC-SHA512: the listed transaction fields concatenated in a fixed order,
 * keyed with the account's HMAC secret, compared with the "hmac" query parameter.
 *
 * Before go-live, confirm field names and the HMAC field order against the current Paymob
 * documentation in their sandbox — providers occasionally revise these.
 */
@Component
@ConditionalOnProperty(name = "app.payments.paymob.enabled", havingValue = "true")
public class PaymobGateway implements PaymentGateway {
    public static final String CODE = "PAYMOB";

    /** Paymob's documented HMAC field order for transaction callbacks. */
    static final List<String> HMAC_FIELDS = List.of(
            "amount_cents", "created_at", "currency", "error_occured", "has_parent_transaction", "id", "integration_id",
            "is_3d_secure", "is_auth", "is_capture", "is_refunded", "is_standalone_payment", "is_voided", "order.id",
            "owner", "pending", "source_data.pan", "source_data.sub_type", "source_data.type", "success");

    private final AppProperties.Payments.Paymob cfg;
    private final ObjectMapper mapper;
    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build();

    @org.springframework.beans.factory.annotation.Autowired
    public PaymobGateway(AppProperties props, ObjectMapper mapper) {
        this(props.payments().paymob(), mapper);
    }

    PaymobGateway(AppProperties.Payments.Paymob cfg, ObjectMapper mapper) {
        this.cfg = cfg;
        this.mapper = mapper;
    }

    @Override public String code() { return CODE; }
    @Override public boolean supportsCurrency(String currency) { return "EGP".equals(currency); }

    @Override
    public Checkout createCheckout(CheckoutRequest r) {
        List<Integer> integrations = Arrays.stream(Optional.ofNullable(cfg.integrationIds()).orElse("").split(","))
                .map(String::trim).filter(s -> !s.isEmpty()).map(Integer::valueOf).toList();
        String[] names = splitName(r.customerName());
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("amount", r.amountMinor());
        body.put("currency", r.currency());
        body.put("payment_methods", integrations);
        body.put("items", List.of(Map.of("name", r.description(), "amount", r.amountMinor(), "quantity", 1)));
        body.put("billing_data", Map.of(
                "first_name", names[0], "last_name", names[1],
                "email", Optional.ofNullable(r.customerEmail()).orElse("na@smartclinic.local"),
                "phone_number", Optional.ofNullable(r.customerPhone()).orElse("NA")));
        body.put("special_reference", r.paymentId());
        body.put("notification_url", r.webhookUrl());
        body.put("redirection_url", r.returnUrl());
        body.put("expiration", r.expiresInSeconds());
        try {
            HttpRequest req = HttpRequest.newBuilder(URI.create(cfg.apiBase() + "/v1/intention/"))
                    .header("Authorization", "Token " + cfg.secretKey())
                    .header("Content-Type", "application/json")
                    .timeout(Duration.ofSeconds(30))
                    .POST(HttpRequest.BodyPublishers.ofString(mapper.writeValueAsString(body))).build();
            HttpResponse<String> res = http.send(req, HttpResponse.BodyHandlers.ofString());
            if (res.statusCode() / 100 != 2) throw new ProviderException("Paymob returned " + res.statusCode(), null);
            JsonNode n = mapper.readTree(res.body());
            String url = cfg.apiBase() + "/unifiedcheckout/?publicKey=" + URLEncoder.encode(cfg.publicKey(), StandardCharsets.UTF_8)
                    + "&clientSecret=" + URLEncoder.encode(Json.text(n.path("client_secret")), StandardCharsets.UTF_8);
            // Webhooks reference the order; we look payments up by our own special_reference (merchant order id).
            return new Checkout(r.paymentId(), url);
        } catch (ProviderException e) {
            throw e;
        } catch (Exception e) {
            throw new ProviderException("Paymob is not reachable", e);
        }
    }

    @Override
    public WebhookEvent verifyWebhook(Map<String, String> headers, Map<String, String> query, String rawBody) {
        JsonNode obj;
        try {
            JsonNode root = mapper.readTree(rawBody);
            obj = root.has("obj") ? root.path("obj") : root;
        } catch (Exception e) {
            throw new InvalidWebhookException("Malformed Paymob callback");
        }
        String expected = Hmac.hex("HmacSHA512", cfg.hmacSecret(), concatenated(obj));
        if (!Hmac.equalsHex(expected, query.get("hmac"))) throw new InvalidWebhookException("Bad Paymob HMAC");

        boolean success = obj.path("success").asBoolean();
        boolean pending = obj.path("pending").asBoolean();
        boolean refunded = obj.path("is_refunded").asBoolean();
        EventStatus status = refunded ? EventStatus.REFUNDED : success ? EventStatus.PAID : pending ? EventStatus.PENDING : EventStatus.FAILED;
        String merchantRef = Json.text(obj.path("order").path("merchant_order_id"), null);
        return new WebhookEvent("txn:" + Json.text(obj.path("id")) + ":" + status, "TRANSACTION", merchantRef, Json.text(obj.path("id")),
                status, obj.path("amount_cents").asLong(), Json.text(obj.path("currency")), merchantRef);
    }

    static String concatenated(JsonNode obj) {
        StringBuilder b = new StringBuilder();
        for (String f : HMAC_FIELDS) {
            JsonNode n = obj;
            for (String part : f.split("\\.")) n = n.path(part);
            b.append(n.isMissingNode() || n.isNull() ? "" : Json.text(n));
        }
        return b.toString();
    }

    @Override
    public RefundResult refund(String providerTransactionId, String providerReference, long amountMinor, String currency) {
        if (providerTransactionId == null) return new RefundResult(false, null, "No transaction recorded");
        try {
            String body = mapper.writeValueAsString(Map.of("transaction_id", providerTransactionId, "amount_cents", amountMinor));
            HttpRequest req = HttpRequest.newBuilder(URI.create(cfg.apiBase() + "/api/acceptance/void_refund/refund"))
                    .header("Authorization", "Token " + cfg.secretKey())
                    .header("Content-Type", "application/json")
                    .timeout(Duration.ofSeconds(30))
                    .POST(HttpRequest.BodyPublishers.ofString(body)).build();
            HttpResponse<String> res = http.send(req, HttpResponse.BodyHandlers.ofString());
            if (res.statusCode() / 100 != 2) return new RefundResult(false, null, "Paymob returned " + res.statusCode());
            return new RefundResult(true, Json.text(mapper.readTree(res.body()).path("id")), null);
        } catch (Exception e) {
            return new RefundResult(false, null, "Paymob is not reachable");
        }
    }

    private static String[] splitName(String full) {
        if (full == null || full.isBlank()) return new String[]{"Patient", "NA"};
        String[] p = full.trim().split("\\s+", 2);
        return new String[]{p[0], p.length > 1 ? p[1] : "NA"};
    }
}
