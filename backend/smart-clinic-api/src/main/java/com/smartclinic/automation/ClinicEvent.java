package com.smartclinic.automation;

import java.util.Map;

/**
 * Something that happened at a clinic that automations may react to. Published with Spring's event publisher;
 * subjectKey makes each reaction happen once (e.g. "appt:<id>").
 */
public record ClinicEvent(AutomationTrigger trigger, String organizationId, String clinicId, String patientId, String subjectKey,
                          Map<String, String> values) {}
