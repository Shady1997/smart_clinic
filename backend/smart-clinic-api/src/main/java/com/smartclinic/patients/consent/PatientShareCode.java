package com.smartclinic.patients.consent;

import lombok.Getter;
import lombok.Setter;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.index.Indexed;
import org.springframework.data.mongodb.core.mapping.Document;

import java.time.Instant;

/**
 * Short-lived code a patient shows at reception to connect their own profile to a clinic.
 * Issuing the code is the patient's act of consent; only its hash is stored.
 */
@Getter
@Setter
@Document("patient_share_codes")
public class PatientShareCode {
    @Id
    private String id;
    @Indexed(unique = true)
    private String codeHash;
    @Indexed
    private String patientId;
    private String patientUserId;
    private String language;
    @Indexed(expireAfterSeconds = 0)
    private Instant expiresAt;
    private Instant usedAt;
    private String usedByClinicId;
}
