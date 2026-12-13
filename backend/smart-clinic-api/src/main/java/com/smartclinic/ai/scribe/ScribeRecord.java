package com.smartclinic.ai.scribe;

import com.smartclinic.common.model.BaseDocument;
import lombok.Getter;
import lombok.Setter;
import org.springframework.data.mongodb.core.index.Indexed;
import org.springframework.data.mongodb.core.mapping.Document;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

/**
 * Trace of one scribe request: who asked, which model and prompt version, the draft it produced and which parts
 * the doctor applied. The conversation itself is not kept — only its length.
 */
@Getter
@Setter
@Document("ai_scribe_records")
public class ScribeRecord extends BaseDocument {
    private String organizationId;
    @Indexed
    private String clinicId;
    private String patientId;
    @Indexed
    private String visitId;
    private String requestedBy;
    private String routing;
    private String model;
    private String promptVersion;
    private int transcriptChars;
    private long latencyMs;
    private ScribeResult result;
    private String error;
    private List<String> applied = new ArrayList<>();
}
