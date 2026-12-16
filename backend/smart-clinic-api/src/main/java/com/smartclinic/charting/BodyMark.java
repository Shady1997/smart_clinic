package com.smartclinic.charting;

import com.smartclinic.common.model.BaseDocument;
import lombok.Getter;
import lombok.Setter;
import org.springframework.data.mongodb.core.index.CompoundIndex;
import org.springframework.data.mongodb.core.mapping.Document;

import java.time.Instant;

/** A point on the body outline (front or back): pain, a rash, a wound… x and y are 0–1 across the drawing. */
@Getter
@Setter
@Document("body_marks")
@CompoundIndex(name = "clinic_patient", def = "{'clinicId': 1, 'patientId': 1, 'recordedAt': -1}")
public class BodyMark extends BaseDocument {
    public enum View { FRONT, BACK }
    public enum Kind { PAIN, LESION, RASH, WOUND, SWELLING, SCAR, BURN, OTHER }
    public enum Status { ACTIVE, RESOLVED, ENTERED_IN_ERROR }

    private String organizationId;
    private String clinicId;
    private String patientId;
    private String visitId;
    private View view = View.FRONT;
    private double x;
    private double y;
    private Kind kind = Kind.OTHER;
    private String label;
    private String note;
    /** 0–10, for pain. */
    private Integer severity;
    private Status status = Status.ACTIVE;
    private Instant recordedAt;
    private String byName;
    private Instant resolvedAt;
}
