package com.smartclinic.tasks;

import com.smartclinic.common.model.BaseDocument;
import lombok.Getter;
import lombok.Setter;
import org.springframework.data.mongodb.core.index.CompoundIndex;
import org.springframework.data.mongodb.core.index.CompoundIndexes;
import org.springframework.data.mongodb.core.mapping.Document;

import java.time.Instant;

/** A to-do for someone at the clinic: added by hand, by an automation, a low survey score or the website assistant. */
@Getter
@Setter
@Document("staff_tasks")
@CompoundIndexes({
        @CompoundIndex(name = "clinic_status_due", def = "{'clinicId': 1, 'status': 1, 'dueAt': 1}"),
        @CompoundIndex(name = "assignee_status", def = "{'assigneeId': 1, 'status': 1}")
})
public class StaffTask extends BaseDocument {
    public enum Status { OPEN, DONE, CANCELLED }
    public enum Priority { NORMAL, HIGH }
    public enum Source { MANUAL, AUTOMATION, SURVEY, WEBSITE_ASSISTANT, LAB_RESULT }

    private String organizationId;
    private String clinicId;
    private String title;
    private String details;
    private String patientId;
    private String patientName;
    /** A person, or nobody (anyone at the clinic can take it). */
    private String assigneeId;
    private String assigneeName;
    private Instant dueAt;
    private Priority priority = Priority.NORMAL;
    private Status status = Status.OPEN;
    private Source source = Source.MANUAL;
    private String automationRuleId;
    /** Contact the patient left (website assistant call-back requests). */
    private String contactPhone;
    private Instant doneAt;
    private String doneBy;
    private String doneNote;
}
