package com.smartclinic.payments.gateway;

import java.util.Map;
import java.util.Optional;

/**
 * Provider adapter (blueprint 9.3). Domain code never talks to a provider directly.
 * Implementations must verify webhook authenticity themselves and throw InvalidWebhookException otherwise.
 */
public interface PaymentGateway {
    String code();

    boolean supportsCurrency(String currency);

    Checkout createCheckout(CheckoutRequest request);

    /** Verifies the signature and parses the event. Never trusts anything before verification. */
    WebhookEvent verifyWebhook(Map<String, String> headers, Map<String, String> query, String rawBody);

    RefundResult refund(String providerTransactionId, String providerReference, long amountMinor, String currency);

    /** Optional server-side status lookup (reconciliation when webhooks can't reach us). */
    default Optional<WebhookEvent> fetchStatus(String providerReference) { return Optional.empty(); }

    record CheckoutRequest(String paymentId, long amountMinor, String currency, int currencyDigits, String description,
                           String customerEmail, String customerName, String customerPhone, String returnUrl,
                           String webhookUrl, long expiresInSeconds) {}

    record Checkout(String providerReference, String redirectUrl) {}

    enum EventStatus { PAID, FAILED, EXPIRED, REFUNDED, PENDING, IGNORED }

    /**
     * paymentIdHint is our payment id when the provider echoes it back (metadata / merchant reference),
     * used only as a cross-check — lookups go by providerReference.
     */
    record WebhookEvent(String eventId, String eventType, String providerReference, String providerTransactionId,
                        EventStatus status, Long amountMinor, String currency, String paymentIdHint) {}

    record RefundResult(boolean success, String providerRefundId, String error) {}

    class InvalidWebhookException extends RuntimeException {
        public InvalidWebhookException(String m) { super(m); }
    }

    class ProviderException extends RuntimeException {
        public ProviderException(String m, Throwable c) { super(m, c); }
    }
}
