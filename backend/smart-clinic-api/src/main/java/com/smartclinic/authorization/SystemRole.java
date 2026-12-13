package com.smartclinic.authorization;

import java.util.EnumSet;
import java.util.Optional;
import java.util.Set;

import static com.smartclinic.authorization.Permission.*;

/**
 * Built-in roles. Organizations add custom clinic roles on top (collection: roles).
 * Clinical approval permissions (PRESCRIPTION_APPROVE, AI_RECOMMENDATION_APPROVE)
 * are intentionally only on DOCTOR and cannot be granted through custom roles.
 */
public enum SystemRole {
    ORG_OWNER(PermissionScope.ORGANIZATION, EnumSet.of(
            ORG_SETTINGS_UPDATE, CLINIC_CREATE, ORG_MEMBER_MANAGE, SUBSCRIPTION_MANAGE, AUDIT_VIEW)),
    ORG_ADMIN(PermissionScope.ORGANIZATION, EnumSet.of(
            ORG_SETTINGS_UPDATE, CLINIC_CREATE, ORG_MEMBER_MANAGE, AUDIT_VIEW)),

    CLINIC_MANAGER(PermissionScope.CLINIC, EnumSet.of(
            CLINIC_SETTINGS_UPDATE, CLINIC_MEMBER_MANAGE, ASSISTANT_MANAGE, ROLE_MANAGE,
            PATIENT_VIEW, PATIENT_CREATE, PATIENT_UPDATE,
            APPOINTMENT_VIEW, APPOINTMENT_CREATE, APPOINTMENT_UPDATE, PAYMENT_VIEW, PAYMENT_REFUND, FOLLOWUP_VIEW,
            CASH_VIEW, CASH_MANAGE, REPORTS_VIEW, INVENTORY_VIEW, INVENTORY_MANAGE, INSURANCE_VIEW, INSURANCE_MANAGE)),
    DOCTOR(PermissionScope.CLINIC, EnumSet.of(
            ASSISTANT_MANAGE, ROLE_MANAGE,
            PATIENT_VIEW, PATIENT_CREATE, PATIENT_UPDATE, PATIENT_EXPORT,
            MEDICAL_HISTORY_VIEW, MEDICAL_HISTORY_CREATE, MEDICAL_HISTORY_UPDATE, VISIT_FINALIZE,
            DOCUMENT_UPLOAD, DOCUMENT_VIEW, DOCUMENT_DOWNLOAD,
            PRESCRIPTION_CREATE, PRESCRIPTION_EDIT, PRESCRIPTION_APPROVE,
            AI_ANALYSIS_REQUEST, AI_ANALYSIS_VIEW, AI_RECOMMENDATION_APPROVE,
            APPOINTMENT_VIEW, APPOINTMENT_CREATE, APPOINTMENT_UPDATE,
            CHAT_VIEW, CHAT_REPLY, CHAT_MUTE, CHAT_BLOCK, PAYMENT_VIEW, FOLLOWUP_VIEW, FOLLOWUP_MANAGE,
            CASH_VIEW, CASH_MANAGE, REPORTS_VIEW, INVENTORY_VIEW, INVENTORY_MANAGE, INSURANCE_VIEW, INSURANCE_MANAGE)),
    MEDICAL_ASSISTANT(PermissionScope.CLINIC, EnumSet.of(
            PATIENT_VIEW, PATIENT_CREATE, PATIENT_UPDATE, MEDICAL_HISTORY_VIEW,
            DOCUMENT_UPLOAD, DOCUMENT_VIEW, PRESCRIPTION_CREATE, PRESCRIPTION_EDIT,
            APPOINTMENT_VIEW, APPOINTMENT_CREATE, APPOINTMENT_UPDATE, FOLLOWUP_VIEW, INVENTORY_VIEW, INVENTORY_MANAGE)),
    RECEPTIONIST(PermissionScope.CLINIC, EnumSet.of(
            PATIENT_VIEW, PATIENT_CREATE, PATIENT_UPDATE,
            APPOINTMENT_VIEW, APPOINTMENT_CREATE, APPOINTMENT_UPDATE, CASH_VIEW, CASH_MANAGE, INSURANCE_VIEW, INSURANCE_MANAGE)),
    ACCOUNTANT(PermissionScope.CLINIC, EnumSet.of(PAYMENT_VIEW, PAYMENT_REFUND, CASH_VIEW, CASH_MANAGE, REPORTS_VIEW,
            INVENTORY_VIEW, INSURANCE_VIEW, INSURANCE_MANAGE));

    /** Never grantable via custom roles. */
    public static final Set<Permission> DOCTOR_ONLY = EnumSet.of(PRESCRIPTION_APPROVE, AI_RECOMMENDATION_APPROVE, VISIT_FINALIZE);

    private final PermissionScope scope;
    private final Set<Permission> permissions;

    SystemRole(PermissionScope scope, Set<Permission> permissions) {
        this.scope = scope;
        this.permissions = permissions;
    }

    public PermissionScope scope() { return scope; }
    public Set<Permission> permissions() { return permissions; }

    public static Optional<SystemRole> parse(String code) {
        try {
            return Optional.of(SystemRole.valueOf(code));
        } catch (IllegalArgumentException e) {
            return Optional.empty();
        }
    }
}
