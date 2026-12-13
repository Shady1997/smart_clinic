package com.smartclinic.insurance;

import com.smartclinic.common.model.BaseDocument;
import lombok.Getter;
import lombok.Setter;
import org.springframework.data.mongodb.core.index.CompoundIndex;
import org.springframework.data.mongodb.core.index.Indexed;
import org.springframework.data.mongodb.core.mapping.Document;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

@Getter
@Setter
@Document("insurance_claims")
@CompoundIndex(name = "clinic_number", def = "{'clinicId': 1, 'claimNumber': 1}", unique = true)
public class InsuranceClaim extends BaseDocument {
    public enum Status { DRAFT, SUBMITTED, APPROVED, PARTIALLY_APPROVED, REJECTED, PAID }

    private String organizationId;
    @Indexed
    private String clinicId;
    private String claimNumber;
    private String patientId;
    private String patientName;
    private String companyId;
    private String companyName;
    private String coverageId;
    private String memberNumber;
    private String visitId;
    private String appointmentId;
    private LocalDate serviceDate;
    private String currency;
    private List<Line> lines = new ArrayList<>();
    private long totalMinor;
    private int coveragePercent;
    private long claimedMinor;
    private long patientShareMinor;
    private Long approvedMinor;
    private long paidMinor;
    private Status status = Status.DRAFT;
    private String rejectionReason;
    private String notes;
    private List<Event> history = new ArrayList<>();

    @Getter
    @Setter
    public static class Line {
        private String description;
        private String code;
        private long amountMinor;
    }

    @Getter
    @Setter
    public static class Event {
        private Status status;
        private String note;
        private String byName;
        private Instant at;
    }
}
