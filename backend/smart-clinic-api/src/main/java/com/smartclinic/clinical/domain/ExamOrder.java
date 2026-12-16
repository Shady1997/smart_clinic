package com.smartclinic.clinical.domain;

import com.smartclinic.common.model.BaseDocument;
import lombok.Getter;
import lombok.Setter;
import org.springframework.data.mongodb.core.index.CompoundIndex;
import org.springframework.data.mongodb.core.index.CompoundIndexes;
import org.springframework.data.mongodb.core.mapping.Document;

import java.time.Instant;

/**
 * An investigation the doctor requests (lab test, imaging, ECG…). Created only by a clinician;
 * future AI suggestions (Epic 09) can propose orders but a doctor must place them.
 */
@Getter
@Setter
@Document("exam_orders")
@CompoundIndexes({
        @CompoundIndex(name = "clinic_patient_time", def = "{'clinicId': 1, 'patientId': 1, 'orderedAt': -1}"),
        @CompoundIndex(name = "clinic_status", def = "{'clinicId': 1, 'status': 1, 'priority': 1}"),
        @CompoundIndex(name = "clinic_visit", def = "{'clinicId': 1, 'visitId': 1}")
})
public class ExamOrder extends BaseDocument {
    public enum Category { LABORATORY, IMAGING, CARDIOLOGY, PATHOLOGY, OTHER }
    public enum Priority { ROUTINE, URGENT }
    public enum Status { ORDERED, RESULTED, CANCELLED }
    /** Where the order came from; AI_SUGGESTED_ACCEPTED is reserved for Epic 09. */
    public enum Origin { CLINICIAN, AI_SUGGESTED_ACCEPTED }

    private String organizationId;
    private String clinicId;
    private String patientId;
    private String visitId;
    private Category category;
    private String testName;
    private Priority priority = Priority.ROUTINE;
    /** Why it was ordered — the clinical question for the lab or radiologist. */
    private String clinicalIndication;
    private String instructions;
    private Status status = Status.ORDERED;
    private Origin origin = Origin.CLINICIAN;
    /** Set when a doctor accepted an AI suggestion to create this order. */
    private String aiSuggestionId;
    private String orderedBy;
    private String orderedByName;
    private Instant orderedAt;
    private String resultSummary;
    private Boolean resultAbnormal;
    /** Structured lab values with their reference range and flag (low/high/normal). Optional; the summary is always kept. */
    private java.util.List<ResultValue> resultValues = new java.util.ArrayList<>();
    private String resultedBy;
    private String resultedByName;
    private Instant resultedAt;
    /** A value crossed the clinic's critical limits: the ordering doctor must confirm they have acted on it. */
    private Boolean critical;
    private java.util.List<String> criticalValues = new java.util.ArrayList<>();
    private Instant criticalAcknowledgedAt;
    private String criticalAcknowledgedBy;
    private String criticalAcknowledgedByName;
    private String criticalAction;
    private String cancelReason;
    private Instant cancelledAt;

    @Getter
    @Setter
    public static class ResultValue {
        public enum Flag { LOW, NORMAL, HIGH }
        private String name;
        private String value;
        private String unit;
        private Double refLow;
        private Double refHigh;
        private Flag flag;
    }
}
