package com.smartclinic.payments.domain;

import com.smartclinic.common.model.BaseDocument;
import lombok.Getter;
import lombok.Setter;
import org.springframework.data.mongodb.core.index.CompoundIndex;
import org.springframework.data.mongodb.core.index.CompoundIndexes;
import org.springframework.data.mongodb.core.index.Indexed;
import org.springframework.data.mongodb.core.mapping.Document;

import java.time.Instant;

/**
 * Blueprint 4.14. Amounts are integer minor units (piastres, fils, cents) with the currency's own
 * precision (EGP 2, KWD/BHD/JOD/OMR 3). No card data is ever stored — card entry happens on the provider's page.
 */
@Getter
@Setter
@Document("payment_transactions")
@CompoundIndexes({
        @CompoundIndex(name = "provider_ref", def = "{'provider': 1, 'providerReference': 1}", unique = true, sparse = true),
        @CompoundIndex(name = "clinic_time", def = "{'clinicId': 1, 'createdAt': -1}"),
        @CompoundIndex(name = "payer_time", def = "{'payerUserId': 1, 'createdAt': -1}"),
        @CompoundIndex(name = "purpose_ref", def = "{'purpose': 1, 'referenceId': 1}")
})
public class PaymentTransaction extends BaseDocument {
    private String organizationId;
    private String clinicId;
    private String clinicName;
    private String payerUserId;
    private String patientId;
    private String patientName;
    private PaymentPurpose purpose;
    /** e.g. the appointment id for APPOINTMENT_PREPAYMENT. */
    private String referenceId;
    private String description;
    private long amountMinor;
    private String currency;
    private int currencyDigits;
    private long refundedMinor;
    private String provider;
    /** Provider's checkout/session/intention id — what webhooks refer to. */
    private String providerReference;
    /** Provider's payment/transaction id once paid (needed for refunds). */
    private String providerTransactionId;
    private String checkoutUrl;
    private PaymentStatus status = PaymentStatus.CREATED;
    /** Client-supplied key; the same key returns the same payment instead of charging twice. */
    @Indexed(unique = true, sparse = true)
    private String idempotencyKey;
    private Instant expiresAt;
    private Instant paidAt;
    private Instant failedAt;
    private String failureReason;
    private Instant refundedAt;
    private String refundReason;
}
