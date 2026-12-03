package com.smartclinic.followup;

import lombok.Getter;
import lombok.Setter;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.index.CompoundIndex;
import org.springframework.data.mongodb.core.mapping.Document;

import java.time.Instant;
import java.util.List;

@Getter
@Setter
@Document("followup_escalations")
@CompoundIndex(name = "clinic_doctor_status", def = "{'clinicId': 1, 'doctorId': 1, 'status': 1, 'createdAt': -1}")
public class FollowUpEscalation {
    public enum Level { URGENT, ROUTINE }
    public enum Reason { RED_FLAG, WORSENING, QUESTION, MISSED_CHECK_INS }
    public enum Status { OPEN, ACKNOWLEDGED, RESOLVED }

    @Id
    private String id;
    private String planId;
    private String organizationId;
    private String clinicId;
    private String patientId;
    private String patientName;
    private String doctorId;
    private Level level;
    private Reason reason;
    private List<String> signs;
    private String detail;
    private String messageId;
    private String checkInId;
    private Status status = Status.OPEN;
    private Instant createdAt;
    private Instant acknowledgedAt;
    private String acknowledgedBy;
    private Instant resolvedAt;
    private String resolvedBy;
    private String note;
}
