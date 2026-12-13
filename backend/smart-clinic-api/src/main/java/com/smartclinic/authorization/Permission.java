package com.smartclinic.authorization;

import static com.smartclinic.authorization.PermissionScope.CLINIC;
import static com.smartclinic.authorization.PermissionScope.ORGANIZATION;

/** Permission codes from blueprint 5.2, each bound to the scope at which it can be granted. */
public enum Permission {
    // Organization administration
    ORG_SETTINGS_UPDATE(ORGANIZATION),
    CLINIC_CREATE(ORGANIZATION),
    ORG_MEMBER_MANAGE(ORGANIZATION),
    SUBSCRIPTION_MANAGE(ORGANIZATION),
    AUDIT_VIEW(ORGANIZATION),

    // Clinic administration
    CLINIC_SETTINGS_UPDATE(CLINIC),
    CLINIC_MEMBER_MANAGE(CLINIC),
    ASSISTANT_MANAGE(CLINIC),
    ROLE_MANAGE(CLINIC),

    // Patients
    PATIENT_VIEW(CLINIC),
    PATIENT_CREATE(CLINIC),
    PATIENT_UPDATE(CLINIC),
    PATIENT_EXPORT(CLINIC),

    // Clinical
    MEDICAL_HISTORY_VIEW(CLINIC),
    MEDICAL_HISTORY_CREATE(CLINIC),
    MEDICAL_HISTORY_UPDATE(CLINIC),
    /** Sign off a visit and amend signed visits. Doctor-only. */
    VISIT_FINALIZE(CLINIC),
    DOCUMENT_UPLOAD(CLINIC),
    DOCUMENT_VIEW(CLINIC),
    DOCUMENT_DOWNLOAD(CLINIC),
    PRESCRIPTION_CREATE(CLINIC),
    PRESCRIPTION_EDIT(CLINIC),
    PRESCRIPTION_APPROVE(CLINIC),
    AI_ANALYSIS_REQUEST(CLINIC),
    AI_ANALYSIS_VIEW(CLINIC),
    AI_RECOMMENDATION_APPROVE(CLINIC),
    FOLLOWUP_VIEW(CLINIC),
    FOLLOWUP_MANAGE(CLINIC),

    // Scheduling & communication
    APPOINTMENT_VIEW(CLINIC),
    APPOINTMENT_CREATE(CLINIC),
    APPOINTMENT_UPDATE(CLINIC),
    CHAT_VIEW(CLINIC),
    CHAT_REPLY(CLINIC),
    CHAT_MUTE(CLINIC),
    CHAT_BLOCK(CLINIC),

    // Finance
    PAYMENT_VIEW(CLINIC),
    PAYMENT_REFUND(CLINIC),
    /** See the cash desk: receipts, expenses and day totals. */
    CASH_VIEW(CLINIC),
    /** Take payments, record expenses, void entries and close the day. */
    CASH_MANAGE(CLINIC),
    /** Income and visit reports. */
    REPORTS_VIEW(CLINIC),

    // Stock and insurance
    /** See medicines and supplies in stock, expiry dates and movements. */
    INVENTORY_VIEW(CLINIC),
    /** Add items, receive stock, dispense and correct quantities. */
    INVENTORY_MANAGE(CLINIC),
    /** See insurance companies, patients' coverage and claims. */
    INSURANCE_VIEW(CLINIC),
    /** Add insurance companies and coverage, create and update claims. */
    INSURANCE_MANAGE(CLINIC);

    private final PermissionScope scope;
    Permission(PermissionScope scope) { this.scope = scope; }
    public PermissionScope scope() { return scope; }
}
