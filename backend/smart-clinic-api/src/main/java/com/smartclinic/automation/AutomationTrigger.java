package com.smartclinic.automation;

/** What starts an automation. Time-based triggers are checked every hour between 08:00 and 20:00 clinic time. */
public enum AutomationTrigger {
    APPOINTMENT_BOOKED, APPOINTMENT_COMPLETED, APPOINTMENT_NO_SHOW, APPOINTMENT_CANCELLED,
    INTAKE_SUBMITTED, SURVEY_LOW_SCORE,
    /** An invoice still unpaid {days} days after its due date. */
    INVOICE_OVERDUE,
    /** The patient's birthday. */
    PATIENT_BIRTHDAY,
    /** No visit for {days} days since the last completed one (recall). */
    NO_VISIT_FOR_DAYS;

    public boolean timeBased() { return this == INVOICE_OVERDUE || this == PATIENT_BIRTHDAY || this == NO_VISIT_FOR_DAYS; }
}
