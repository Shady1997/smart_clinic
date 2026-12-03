package com.smartclinic.billing;

import lombok.Getter;
import lombok.Setter;
import org.springframework.data.annotation.Id;
import org.springframework.data.annotation.Version;
import org.springframework.data.mongodb.core.mapping.Document;

import java.time.Instant;

/** One per organization (id = organization id). Paid in advance per period; no stored cards. */
@Getter
@Setter
@Document("subscriptions")
public class Subscription {
    public enum Status { TRIALING, ACTIVE, PAST_DUE, EXPIRED }

    @Id
    private String organizationId;
    private String planCode;
    private Status status;
    private PlanCatalog.Cycle cycle;
    private String currency;
    private Instant currentPeriodStart;
    private Instant currentPeriodEnd;
    private Instant trialEndsAt;
    /** End of the grace period while PAST_DUE. */
    private Instant graceUntil;
    /** Don't renew: expires at period end. */
    private boolean cancelAtPeriodEnd;
    /** Plan/cycle to use from the next renewal (downgrades and cycle changes take effect then). */
    private String scheduledPlanCode;
    private PlanCatalog.Cycle scheduledCycle;
    /** Granted by a platform administrator without payment (partners, pilots). */
    private boolean complimentary;
    private String adminNote;
    private Instant createdAt;
    private Instant updatedAt;
    @Version
    private Long version;
}
