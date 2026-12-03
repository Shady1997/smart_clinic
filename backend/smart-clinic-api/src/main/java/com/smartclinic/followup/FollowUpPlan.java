package com.smartclinic.followup;

import com.smartclinic.common.model.BaseDocument;
import lombok.Getter;
import lombok.Setter;
import org.springframework.data.mongodb.core.index.CompoundIndex;
import org.springframework.data.mongodb.core.index.CompoundIndexes;
import org.springframework.data.mongodb.core.mapping.Document;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/** A doctor's follow-up plan after a visit: instructions (the chatbot's only knowledge), check-ins, questions. */
@Getter
@Setter
@Document("followup_plans")
@CompoundIndexes({
        @CompoundIndex(name = "clinic_status", def = "{'clinicId': 1, 'status': 1, 'lastActivityAt': -1}"),
        @CompoundIndex(name = "patient_user", def = "{'patientUserId': 1, 'startedAt': -1}")
})
public class FollowUpPlan extends BaseDocument {
    public enum Status { ACTIVE, COMPLETED, ENDED }

    private String organizationId;
    private String clinicId;
    private String clinicName;
    private String patientId;
    private String patientUserId;
    private String patientName;
    private String visitId;
    private String doctorId;
    private String doctorName;
    private Status status = Status.ACTIVE;
    /** Patient-facing instructions written by the doctor. */
    private String instructions;
    /** Instructions split into numbered statements (I1, I2 …) that answers must cite. */
    private List<String> instructionItems = new ArrayList<>();
    private List<String> questionKeys = new ArrayList<>();
    private List<CheckIn> checkIns = new ArrayList<>();
    private String emergencyNumber;
    private String language;
    private Instant startedAt;
    private Instant endsAt;
    private Instant endedAt;
    private String endedBy;
    private int openEscalations;
    private int unreadForDoctor;
    private int unreadForPatient;
    private Instant lastActivityAt;
    /** Deterministic summary of check-in answers, written when the plan completes. */
    private String outcomeSummary;

    @Getter @Setter
    public static class CheckIn {
        public enum Status { SCHEDULED, DUE, ANSWERED, MISSED }

        private String id;
        private int number;
        private Instant dueAt;
        private Status status = Status.SCHEDULED;
        private Instant answeredAt;
        private Map<String, Object> answers;
        private List<String> redFlags = new ArrayList<>();
    }
}
