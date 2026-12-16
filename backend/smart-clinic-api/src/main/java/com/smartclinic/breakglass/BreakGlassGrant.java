package com.smartclinic.breakglass;

import com.smartclinic.common.model.BaseDocument;
import lombok.Getter;
import lombok.Setter;
import org.springframework.data.mongodb.core.index.CompoundIndex;
import org.springframework.data.mongodb.core.mapping.Document;

import java.time.Instant;

/**
 * Emergency ("break-glass") access: someone without clinical access to a patient reads the record for a limited
 * time, giving a reason. Every use is audited, the organization's administrators are told at once, and each grant
 * waits for their review.
 */
@Getter
@Setter
@Document("break_glass_grants")
@CompoundIndex(name = "user_clinic_patient", def = "{'userId': 1, 'clinicId': 1, 'patientId': 1, 'expiresAt': -1}")
public class BreakGlassGrant extends BaseDocument {
    private String organizationId;
    private String clinicId;
    private String userId;
    private String userName;
    private String patientId;
    private String patientName;
    private String reason;
    private Instant grantedAt;
    private Instant expiresAt;
    private Instant endedAt;
    private int requests;
    private Instant reviewedAt;
    private String reviewedByName;
    private Boolean appropriate;
    private String reviewNote;
}
