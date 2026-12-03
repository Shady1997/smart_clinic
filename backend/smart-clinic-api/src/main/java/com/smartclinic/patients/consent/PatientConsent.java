package com.smartclinic.patients.consent;

import lombok.Getter;
import lombok.Setter;
import org.springframework.data.annotation.Id;
import org.springframework.data.annotation.Version;
import org.springframework.data.mongodb.core.index.CompoundIndex;
import org.springframework.data.mongodb.core.index.CompoundIndexes;
import org.springframework.data.mongodb.core.mapping.Document;

import java.time.Instant;

/**
 * One consent decision. Never deleted or edited apart from recording a withdrawal, so the
 * history of what the patient agreed to, when and how is always reconstructable.
 * Granting again after a withdrawal creates a new record.
 */
@Getter
@Setter
@Document("patient_consents")
@CompoundIndexes({
        @CompoundIndex(name = "patient_clinic_type", def = "{'patientId': 1, 'clinicId': 1, 'type': 1, 'grantedAt': -1}"),
        @CompoundIndex(name = "clinic_patient", def = "{'clinicId': 1, 'patientId': 1}")
})
public class PatientConsent {
    public enum Status { GRANTED, WITHDRAWN }

    @Id
    private String id;
    @Version
    private Long version;
    private String patientId;
    private String organizationId;
    private String clinicId;
    private ConsentType type;
    private Status status = Status.GRANTED;
    private ConsentMethod method;
    /** Version of the consent wording the patient saw (per country profile). */
    private String policyVersion;
    private String language;
    private Instant grantedAt;
    /** Staff user who recorded it, or the patient's own user id for portal decisions. */
    private String recordedBy;
    private Instant withdrawnAt;
    private String withdrawnBy;
    private ConsentMethod withdrawalMethod;
}
