package com.smartclinic.intake;

import com.smartclinic.common.model.BaseDocument;
import lombok.Getter;
import lombok.Setter;
import org.springframework.data.mongodb.core.index.CompoundIndex;
import org.springframework.data.mongodb.core.index.Indexed;
import org.springframework.data.mongodb.core.mapping.Document;

import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** A form sent to one patient (by link), and their answers. The link's token is stored only as a hash. */
@Getter
@Setter
@Document("intake_requests")
@CompoundIndex(name = "clinic_patient", def = "{'clinicId': 1, 'patientId': 1, 'createdAt': -1}")
public class IntakeRequest extends BaseDocument {
    public enum Status { PENDING, SUBMITTED, CANCELLED }

    private String organizationId;
    private String clinicId;
    private String templateId;
    private String templateName;
    /** The questions as they were when the form was sent (later template edits don't change it). */
    private List<IntakeField> fields = new ArrayList<>();
    private String patientId;
    private String patientName;
    private String appointmentId;
    @Indexed(unique = true)
    private String tokenHash;
    private Instant expiresAt;
    private Status status = Status.PENDING;
    private Map<String, Object> answers = new LinkedHashMap<>();
    private Instant submittedAt;
}
