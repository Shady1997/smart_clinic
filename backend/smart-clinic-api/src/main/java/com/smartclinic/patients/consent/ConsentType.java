package com.smartclinic.patients.consent;

/**
 * What the patient agreed to. AI_PROCESSING / EXTERNAL_AI_PROCESSING are read by the AI
 * routing layer (blueprint 6.1 "consent checks") before any patient context is used.
 */
public enum ConsentType {
    /** The patient connected their own platform profile to this clinic. */
    CLINIC_CONNECTION,
    /** Use of this clinic's records for AI decision support on private infrastructure. */
    AI_PROCESSING,
    /** Minimized data may be sent to contract-approved external AI providers. */
    EXTERNAL_AI_PROCESSING,
    /** This clinic may view records held by other clinics of the same organization. */
    CROSS_CLINIC_SHARING,
    /** Reminders and follow-up messages. */
    COMMUNICATIONS
}
