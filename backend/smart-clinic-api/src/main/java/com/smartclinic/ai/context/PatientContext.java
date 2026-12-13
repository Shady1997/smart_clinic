package com.smartclinic.ai.context;

import java.util.List;

/**
 * Everything an AI task may use, each fact tagged with a citation ref (S1, S2 …, C for the current
 * visit). Outputs must cite these refs; anything else is flagged as unsupported.
 */
public record PatientContext(String ageText, String sex, String language, boolean deidentified, String specialtyGuidance,
                             List<Source> sources) {
    public enum SourceType { CURRENT_VISIT, VISIT, ALLERGY, CONDITION, MEDICATION, PRESCRIPTION, RESULT, DOCUMENT, HISTORY, INSTRUCTION, QUESTION, TRANSCRIPT }

    /** label is what the doctor sees on the citation chip; text is what the model sees. */
    public record Source(String ref, SourceType type, String recordId, String label, String text) {}

    public java.util.Optional<Source> find(String ref) {
        return sources.stream().filter(s -> s.ref().equals(ref)).findFirst();
    }

    public List<Source> ofType(SourceType t) {
        return sources.stream().filter(s -> s.type() == t).toList();
    }
}
