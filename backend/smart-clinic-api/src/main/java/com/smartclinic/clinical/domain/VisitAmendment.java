package com.smartclinic.clinical.domain;

import lombok.Getter;
import lombok.Setter;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.index.CompoundIndex;
import org.springframework.data.mongodb.core.mapping.Document;

import java.time.Instant;
import java.util.List;

/**
 * Immutable record of a correction to a finalized visit: who, when, why, which fields,
 * and full before/after copies so the signed original can always be reconstructed.
 */
@Getter
@Setter
@Document("visit_amendments")
@CompoundIndex(name = "visit_time", def = "{'clinicId': 1, 'visitId': 1, 'amendedAt': 1}")
public class VisitAmendment {
    @Id
    private String id;
    private String organizationId;
    private String clinicId;
    private String patientId;
    private String visitId;
    private int sequence;
    private String reason;
    private List<String> changedFields;
    private VisitContent before;
    private VisitContent after;
    private String amendedBy;
    private String amendedByName;
    private Instant amendedAt;
}
