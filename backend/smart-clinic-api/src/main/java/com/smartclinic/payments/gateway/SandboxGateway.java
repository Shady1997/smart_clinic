package com.smartclinic.payments.gateway;

import com.smartclinic.common.Json;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import com.smartclinic.config.AppProperties;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

import java.util.Map;
import java.util.UUID;

/**
 * Fake provider for development and tests. Its "checkout page" is part of the web app
 * (/pay/sandbox/{paymentId}); completing it produces an HMAC-signed webhook that goes through
 * exactly the same verification and processing path as a real provider's.
 */
@Component
@ConditionalOnProperty(name = "app.payments.sandbox.enabled", havingValue = "true")
public class SandboxGateway implements PaymentGateway {
    public static final String CODE = "SANDBOX";
    public static final String SIGNATURE_HEADER = "x-sandbox-signature";

    private final String secret;
    private final String webBase;
    private final ObjectMapper mapper;

    public SandboxGateway(AppProperties props, ObjectMapper mapper) {
        this.secret = props.payments().sandbox().secret();
        this.webBase = props.web().baseUrl();
        this.mapper = mapper;
    }

    @Override public String code() { return CODE; }
    @Override public boolean supportsCurrency(String currency) { return true; }

    @Override
    public Checkout createCheckout(CheckoutRequest r) {
        String ref = "sbx_" + UUID.randomUUID();
        return new Checkout(ref, webBase + "/pay/sandbox/" + r.paymentId());
    }

    /** Builds the signed event the sandbox checkout page triggers. */
    public String[] signedEvent(String providerReference, String paymentId, String outcome, long amountMinor, String currency) {
        try {
            String body = mapper.writeValueAsString(Map.of(
                    "id", "evt_" + UUID.randomUUID(), "type", "payment." + outcome.toLowerCase(),
                    "reference", providerReference, "transactionId", "txn_" + UUID.randomUUID(),
                    "paymentId", paymentId, "amountMinor", amountMinor, "currency", currency));
            return new String[]{body, Hmac.hex("HmacSHA256", secret, body)};
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    @Override
    public WebhookEvent verifyWebhook(Map<String, String> headers, Map<String, String> query, String rawBody) {
        if (!Hmac.equalsHex(Hmac.hex("HmacSHA256", secret, rawBody), headers.get(SIGNATURE_HEADER))) {
            throw new InvalidWebhookException("Bad sandbox signature");
        }
        try {
            JsonNode n = mapper.readTree(rawBody);
            String type = Json.text(n.path("type"));
            EventStatus status = switch (type) {
                case "payment.paid" -> EventStatus.PAID;
                case "payment.failed" -> EventStatus.FAILED;
                case "payment.refunded" -> EventStatus.REFUNDED;
                default -> EventStatus.IGNORED;
            };
            return new WebhookEvent(Json.text(n.path("id")), type, Json.text(n.path("reference")), Json.text(n.path("transactionId")),
                    status, n.path("amountMinor").asLong(), Json.text(n.path("currency")), Json.text(n.path("paymentId")));
        } catch (Exception e) {
            throw new InvalidWebhookException("Malformed sandbox event");
        }
    }

    @Override
    public RefundResult refund(String providerTransactionId, String providerReference, long amountMinor, String currency) {
        return new RefundResult(true, "re_" + UUID.randomUUID(), null);
    }
}
