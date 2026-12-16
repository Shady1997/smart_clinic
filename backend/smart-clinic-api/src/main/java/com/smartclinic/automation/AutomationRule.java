package com.smartclinic.automation;

import com.smartclinic.common.model.BaseDocument;
import com.smartclinic.messaging.PatientMessenger;
import lombok.Getter;
import lombok.Setter;
import org.springframework.data.mongodb.core.index.CompoundIndex;
import org.springframework.data.mongodb.core.mapping.Document;

import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/** "When X happens → wait → do Y": e.g. no-show → WhatsApp message → after 24 h a call-back task for reception. */
@Getter
@Setter
@Document("automation_rules")
@CompoundIndex(name = "clinic_trigger", def = "{'clinicId': 1, 'trigger': 1, 'active': 1}")
public class AutomationRule extends BaseDocument {
    public enum Action { SEND_MESSAGE, CREATE_TASK, SEND_SURVEY, ADD_TAG }

    private String organizationId;
    private String clinicId;
    private String name;
    private AutomationTrigger trigger;
    /** Paused rules run nothing (steps already waiting are skipped too). New rules start paused. */
    private boolean active;
    /** For INVOICE_OVERDUE and NO_VISIT_FOR_DAYS. */
    private Integer days;
    /** Only for appointments with this doctor (optional). */
    private String doctorId;
    /** Only for patients with this label (optional). */
    private String tag;
    private List<Step> steps = new ArrayList<>();
    private long runs;
    private Instant lastRunAt;

    @Getter
    @Setter
    public static class Step {
        /** Wait before this step, counted from the event. */
        private int delayMinutes;
        private Action action;
        private Set<PatientMessenger.Channel> channels = new LinkedHashSet<>();
        /** Message text with {firstName} {clinic} {doctor} {date} {time} {link}; or the task title. */
        private String text;
        private String assigneeId;
        private String tag;
    }
}
