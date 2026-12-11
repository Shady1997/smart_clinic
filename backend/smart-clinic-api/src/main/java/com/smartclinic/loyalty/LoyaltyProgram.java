package com.smartclinic.loyalty;

import com.smartclinic.common.model.BaseDocument;
import lombok.Getter;
import lombok.Setter;
import org.springframework.data.mongodb.core.index.Indexed;
import org.springframework.data.mongodb.core.mapping.Document;

/**
 * A clinic's points program, set by the doctor: how patients earn points (per visit and/or per amount paid),
 * what a point is worth as a discount, the largest discount on one visit, and when points expire.
 */
@Getter
@Setter
@Document("loyalty_programs")
public class LoyaltyProgram extends BaseDocument {
    @Indexed(unique = true)
    private String clinicId;
    private String organizationId;
    private boolean enabled;
    /** Points for each completed visit. */
    private int pointsPerVisit = 10;
    /** One point for every this much paid (minor units, e.g. 1000 = 10 EGP). 0 = no points for payments. */
    private long amountPerPointMinor = 0;
    /** Discount one point gives (minor units, e.g. 100 = 1 EGP). */
    private long pointValueMinor = 100;
    /** Smallest number of points a patient can use at once. */
    private int minRedeemPoints = 50;
    /** Largest discount on one visit, as a % of its price (1–90). */
    private int maxDiscountPercent = 50;
    /** Points expire this many months after they were earned; 0 = never. */
    private int expiryMonths = 12;
    /** Patients may use points when booking online. */
    private boolean onlineRedemption = true;
}
