package com.smartclinic.clinical.domain;

import com.smartclinic.common.model.BaseDocument;
import lombok.Getter;
import lombok.Setter;
import org.springframework.data.mongodb.core.index.CompoundIndex;
import org.springframework.data.mongodb.core.index.CompoundIndexes;
import org.springframework.data.mongodb.core.mapping.Document;

import java.time.Instant;

/** Blueprint 4.7. Always reached through clinicId + patientId; never by id alone. */
@Getter
@Setter
@Document("medical_visits")
@CompoundIndexes({
        @CompoundIndex(name = "clinic_patient_date", def = "{'clinicId': 1, 'patientId': 1, 'visitDate': -1}"),
        @CompoundIndex(name = "clinic_doctor_status", def = "{'clinicId': 1, 'doctorId': 1, 'status': 1}")
})
public class MedicalVisit extends BaseDocument {
    private String organizationId;
    private String clinicId;
    private String patientId;
    private String doctorId;
    private String doctorName;
    private String specialtyCode;
    /** The exact template version this visit was recorded with (never changes after values are entered). */
    private String templateOwner;
    private String templateCode;
    private Integer templateVersion;
    private VisitType visitType;
    private Instant visitDate;
    private VisitContent content = new VisitContent();
    private VisitStatus status = VisitStatus.DRAFT;
    private Instant finalizedAt;
    private String finalizedBy;
    private int amendmentCount;
    private Instant lastAmendedAt;
}
