package com.smartclinic.payments.domain;

import lombok.Getter;
import lombok.Setter;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.index.Indexed;
import org.springframework.data.mongodb.core.mapping.Document;

import java.time.Instant;

/**
 * Every verified provider event, keyed by provider|eventId (unique) so a replayed or duplicated
 * webhook is recognised and ignored. Stores outcome only, never the raw payload.
 */
@Getter
@Setter
@Document("payment_webhooks")
public class PaymentWebhookEvent {
    @Id
    private String id;
    @Indexed(unique = true)
    private String eventKey;
    private String provider;
    private String eventType;
    private String providerReference;
    private String paymentId;
    private String outcome;
    private String bodySha256;
    private Instant receivedAt;
    @Indexed(expireAfterSeconds = 0)
    private Instant expireAt;
}
