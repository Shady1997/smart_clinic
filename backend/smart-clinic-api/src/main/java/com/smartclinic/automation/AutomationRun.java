package com.smartclinic.automation;

import lombok.Getter;
import lombok.Setter;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.index.CompoundIndex;
import org.springframework.data.mongodb.core.index.Indexed;
import org.springframework.data.mongodb.core.mapping.Document;

import java.time.Instant;
import java.util.Map;

/** One step of one rule for one event: the automation's log (scheduled, done, skipped, failed). Kept 180 days. */
@Getter
@Setter
@Document("automation_runs")
@CompoundIndex(name = "once", def = "{'ruleId': 1, 'subjectKey': 1, 'stepIndex': 1}", unique = true)
@CompoundIndex(name = "clinic_time", def = "{'clinicId': 1, 'createdAt': -1}")
public class AutomationRun {
    public enum Status { SCHEDULED, DONE, SKIPPED, FAILED }

    @Id
    private String id;
    private String ruleId;
    private String ruleName;
    private String organizationId;
    private String clinicId;
    private String subjectKey;
    private String patientId;
    private String patientName;
    private int stepIndex;
    private AutomationRule.Action action;
    private Status status = Status.SCHEDULED;
    private Instant runAt;
    private Instant createdAt;
    private Instant doneAt;
    private String result;
    private Map<String, String> values;
    @Indexed(expireAfter = "180d")
    private Instant expireAt;
}
