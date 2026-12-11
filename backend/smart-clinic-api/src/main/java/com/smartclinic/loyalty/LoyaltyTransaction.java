package com.smartclinic.loyalty;

import lombok.Getter;
import lombok.Setter;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.index.CompoundIndex;
import org.springframework.data.mongodb.core.index.CompoundIndexes;
import org.springframework.data.mongodb.core.mapping.Document;

import java.time.Instant;

/** One line of a patient's points history at a clinic. Never edited: a correction is another line. */
@Getter
@Setter
@Document("loyalty_transactions")
@CompoundIndexes({
        @CompoundIndex(name = "clinic_patient_time", def = "{'clinicId': 1, 'patientId': 1, 'createdAt': 1}"),
        @CompoundIndex(name = "clinic_appointment", def = "{'clinicId': 1, 'appointmentId': 1}"),
        @CompoundIndex(name = "clinic_cash", def = "{'clinicId': 1, 'cashEntryId': 1}")
})
public class LoyaltyTransaction {
    public enum Type { EARN_VISIT, EARN_PAYMENT, REDEEM, REVERSE, ADJUST }

    @Id
    private String id;
    private String organizationId;
    private String clinicId;
    private String patientId;
    private Type type;
    /** Positive adds points, negative uses them. */
    private int points;
    /** For REDEEM: the discount given (minor units). */
    private long discountMinor;
    private String currency;
    private String appointmentId;
    private String cashEntryId;
    /** For REVERSE: the line it cancels. */
    private String reversesId;
    private String note;
    private Instant createdAt;
    /** For earned points: when they stop counting (null = never). */
    private Instant expiresAt;
    private String createdBy;
}
