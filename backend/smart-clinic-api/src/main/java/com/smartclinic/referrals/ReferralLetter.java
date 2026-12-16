package com.smartclinic.referrals;

import com.smartclinic.common.model.BaseDocument;
import lombok.Getter;
import lombok.Setter;
import org.springframework.data.mongodb.core.index.CompoundIndex;
import org.springframework.data.mongodb.core.mapping.Document;

import java.time.Instant;

/**
 * A letter sending the patient to another doctor or hospital. Drafted from the record (problems, medicines,
 * allergies, recent results), edited by the doctor, then issued: issued letters can't change and the patient sees them.
 */
@Getter
@Setter
@Document("referral_letters")
@CompoundIndex(name = "clinic_patient", def = "{'clinicId': 1, 'patientId': 1, 'createdAt': -1}")
public class ReferralLetter extends BaseDocument {
    public enum Urgency { ROUTINE, SOON, URGENT }
    public enum Status { DRAFT, ISSUED, CANCELLED }

    private String organizationId;
    private String clinicId;
    private String patientId;
    private String patientName;
    private String visitId;
    private String number;
    private Status status = Status.DRAFT;
    private Urgency urgency = Urgency.ROUTINE;
    private String toSpecialty;
    private String toName;
    private String toFacility;
    private String toContact;
    private String reason;
    private String question;
    private String history;
    private String findings;
    private String diagnoses;
    private String medications;
    private String allergies;
    private String investigations;
    private String doctorId;
    private String doctorName;
    private Instant issuedAt;
}
