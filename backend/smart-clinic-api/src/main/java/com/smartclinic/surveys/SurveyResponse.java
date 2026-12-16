package com.smartclinic.surveys;

import com.smartclinic.common.model.BaseDocument;
import lombok.Getter;
import lombok.Setter;
import org.springframework.data.mongodb.core.index.CompoundIndex;
import org.springframework.data.mongodb.core.index.Indexed;
import org.springframework.data.mongodb.core.mapping.Document;

import java.time.Instant;

/**
 * A satisfaction survey after a visit and the patient's answer. A good review appears on the clinic's website only
 * if the patient allowed it and the clinic approved it, signed with first name and initial.
 */
@Getter
@Setter
@Document("survey_responses")
@CompoundIndex(name = "clinic_time", def = "{'clinicId': 1, 'submittedAt': -1}")
@CompoundIndex(name = "clinic_published", def = "{'clinicId': 1, 'published': 1, 'submittedAt': -1}")
public class SurveyResponse extends BaseDocument {
    public enum Status { SENT, ANSWERED }

    private String organizationId;
    private String clinicId;
    @Indexed(unique = true, sparse = true)
    private String appointmentId;
    private String patientId;
    private String patientName;
    private String doctorId;
    private String doctorName;
    @Indexed(unique = true)
    private String tokenHash;
    private Instant expiresAt;
    private Status status = Status.SENT;
    /** 1–5 stars. */
    private Integer rating;
    /** 0–10: how likely to recommend the clinic. */
    private Integer recommend;
    private String comment;
    private boolean allowPublish;
    private boolean published;
    private Instant submittedAt;
    /** "Mona A." — what the website shows. */
    private String publicName;
    private String clinicReply;
}
