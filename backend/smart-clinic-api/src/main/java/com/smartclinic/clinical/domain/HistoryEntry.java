package com.smartclinic.clinical.domain;

import com.smartclinic.common.model.BaseDocument;
import lombok.Getter;
import lombok.Setter;
import org.springframework.data.mongodb.core.index.CompoundIndex;
import org.springframework.data.mongodb.core.mapping.Document;

import java.time.Instant;
import java.time.LocalDate;

/**
 * One item of a patient's background history at a clinic. Stored as separate documents
 * (not an array on the patient) to keep documents bounded. Never deleted: wrong entries
 * are marked ENTERED_IN_ERROR so the record shows what was believed and when.
 */
@Getter
@Setter
@Document("history_entries")
@CompoundIndex(name = "clinic_patient_category", def = "{'clinicId': 1, 'patientId': 1, 'category': 1, 'status': 1}")
public class HistoryEntry extends BaseDocument {
    public enum Status { ACTIVE, RESOLVED, ENTERED_IN_ERROR }
    public enum Severity { MILD, MODERATE, SEVERE, LIFE_THREATENING }
    public enum Source { PATIENT_REPORTED, CLINICIAN_RECORDED, EXTERNAL_DOCUMENT }

    private String organizationId;
    private String clinicId;
    private String patientId;
    private HistoryCategory category;
    /** e.g. "Penicillin", "Type 2 diabetes", "Metformin 500 mg twice daily", "Appendectomy". */
    private String title;
    private String details;
    /** Used for allergies (reaction severity). */
    private Severity severity;
    /** For allergies: the reaction, e.g. "Hives". */
    private String reaction;
    private LocalDate onsetDate;
    private Status status = Status.ACTIVE;
    private Source source = Source.CLINICIAN_RECORDED;
    private String recordedByName;
    private String sourceVisitId;
    private Instant statusChangedAt;
    private String statusChangedBy;
}
