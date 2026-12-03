package com.smartclinic.ai.service;

import com.smartclinic.ai.AiTask;
import com.smartclinic.prescriptions.Prescription;
import lombok.Getter;
import lombok.Setter;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.index.CompoundIndex;
import org.springframework.data.mongodb.core.mapping.Document;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

/**
 * One AI request and its review (blueprint "AiRequest": prompt version, model, input sources, output,
 * user decision). Stores which records were used and their citations, not the raw prompt, so PHI isn't
 * duplicated. AI output never enters the medical record directly: only accepted items create orders or
 * prescription items, through the normal services and permissions.
 */
@Getter
@Setter
@Document("ai_suggestions")
@CompoundIndex(name = "clinic_patient_time", def = "{'clinicId': 1, 'patientId': 1, 'createdAt': -1}")
public class AiSuggestion {
    public enum Status { PENDING_REVIEW, REVIEWED, FAILED }

    @Id
    private String id;
    private String organizationId;
    private String clinicId;
    private String patientId;
    private String visitId;
    private AiTask task;
    private Status status;
    /** INTERNAL / EXTERNAL / DEMO */
    private String routing;
    private String model;
    private String promptVersion;
    private boolean deidentified;
    private String language;
    private String summary;
    private List<String> gaps = new ArrayList<>();
    /** Citations the model produced that don't exist in the context (a quality signal). */
    private List<String> unknownRefs = new ArrayList<>();
    private List<SourceRef> sources = new ArrayList<>();
    private List<Item> items = new ArrayList<>();
    private String requestedBy;
    private String requestedByName;
    private long latencyMs;
    private Integer inputTokens;
    private Integer outputTokens;
    private String error;
    private Instant createdAt;

    @Getter @Setter
    public static class SourceRef {
        private String ref;
        private String type;
        private String recordId;
        private String label;
    }

    @Getter @Setter
    public static class Item {
        public enum Decision { PENDING, ACCEPTED, REJECTED }

        private String id;
        private String kind;
        private String text;
        private String category;
        private String priority;
        private String rationale;
        private List<String> sources = new ArrayList<>();
        /** No valid citation: not backed by the patient's record. */
        private boolean unsupported;
        // medication items
        private boolean inCatalog;
        private List<MedOption> options = new ArrayList<>();
        private List<Prescription.Alert> safetyAlerts = new ArrayList<>();
        // review
        private Decision decision = Decision.PENDING;
        private String decisionReason;
        private String decidedBy;
        private Instant decidedAt;
        /** What acceptance created: ORDER:<id> or PRESCRIPTION:<id>. */
        private String result;
    }

    @Getter @Setter
    public static class MedOption {
        private String medicationId;
        private String brandName;
        private String strength;
        private String form;
    }
}
