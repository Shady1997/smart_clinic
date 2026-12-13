package com.smartclinic.ai.scribe;

import java.util.List;

/** A draft clinical note made from the visit conversation. Nothing is saved to the visit until the doctor applies it. */
public record ScribeResult(String id, String chiefComplaint, String subjective, String objective, String assessment, String plan,
                           List<Dx> diagnoses, List<String> questions, List<Med> medications, List<String> gaps,
                           String model, boolean demo) {
    public record Dx(String description, String icd10, String certainty) {}
    public record Med(String genericName, String rationale) {}
}
