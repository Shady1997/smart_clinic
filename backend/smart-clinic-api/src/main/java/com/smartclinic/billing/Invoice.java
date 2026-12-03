package com.smartclinic.billing;

import lombok.Getter;
import lombok.Setter;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.index.CompoundIndex;
import org.springframework.data.mongodb.core.mapping.Document;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

/**
 * Subscription invoice. Created OPEN with the checkout; becomes PAID (and gets its number) on a
 * verified payment, or VOID if the payment fails or expires. Tax e-invoicing (Egypt ETA, KSA ZATCA)
 * is not integrated yet.
 */
@Getter
@Setter
@Document("invoices")
@CompoundIndex(name = "org_time", def = "{'organizationId': 1, 'createdAt': -1}")
public class Invoice {
    public enum Status { OPEN, PAID, VOID }
    public enum Kind { NEW, RENEWAL, CHANGE }

    @Id
    private String id;
    private String number;
    private String organizationId;
    private String organizationName;
    private String countryCode;
    private Status status = Status.OPEN;
    private Kind kind;
    private String planCode;
    private PlanCatalog.Cycle cycle;
    private String currency;
    private int currencyDigits;
    private List<Line> lines = new ArrayList<>();
    private long subtotalMinor;
    private BigDecimal vatRate;
    private long vatMinor;
    private long totalMinor;
    /** For CHANGE: period starts at payment; for RENEWAL: period continues from the current end. */
    private Instant periodStart;
    private Instant periodEnd;
    private String paymentId;
    private String createdBy;
    private Instant createdAt;
    private Instant paidAt;

    @Getter @Setter
    public static class Line {
        private String description;
        private long amountMinor;
    }
}
