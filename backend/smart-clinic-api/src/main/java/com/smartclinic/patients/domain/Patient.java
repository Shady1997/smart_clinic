package com.smartclinic.patients.domain;

import com.smartclinic.common.model.BaseDocument;
import lombok.Getter;
import lombok.Setter;
import org.springframework.data.mongodb.core.index.Indexed;
import org.springframework.data.mongodb.core.mapping.Document;

import java.time.LocalDate;

/**
 * Global patient identity (ADR-004). Deliberately has no organizationId: clinics
 * relate to a patient only through patient_clinic_links, and each clinic keeps its
 * own demographics copy and its own medical records.
 */
@Getter
@Setter
@Document("patients")
public class Patient extends BaseDocument {
    @Indexed(unique = true, sparse = true)
    private String platformUserId;
    private Identity identity = new Identity();
    /** Patient-owned profile (self-registration). Clinics see their own link demographics instead. */
    private Demographics selfProfile;
    private RegistrationSource registrationSource;
    private String status = "ACTIVE";

    @Getter
    @Setter
    public static class Identity {
        private String nationalIdCountry;
        private String nationalIdEncrypted;
        @Indexed(unique = true, sparse = true)
        private String nationalIdSearchHash;
        private String nationalIdLast4;
        private LocalDate dateOfBirth;
        private Gender gender = Gender.UNSPECIFIED;
    }
}
