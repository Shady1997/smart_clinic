package com.smartclinic.clinical.domain;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Size;
import lombok.Getter;
import lombok.Setter;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

/**
 * The clinical body of a visit. Kept as one value object so a draft save, a finalize and an
 * amendment all replace it as a unit, and an amendment can store complete before/after copies.
 */
@Getter
@Setter
public class VisitContent {
    @Size(max = 500) private String chiefComplaint;
    @Valid @Size(max = 50) private List<Symptom> symptoms = new ArrayList<>();
    @Valid private VitalSigns vitals = new VitalSigns();
    @Size(max = 10000) private String examinationFindings;
    /** The doctor's own assessment. AI output will never be written here (ADR-008). */
    @Size(max = 10000) private String assessment;
    @Valid @Size(max = 30) private List<Diagnosis> diagnoses = new ArrayList<>();
    @Size(max = 10000) private String plan;
    private LocalDate followUpDate;
    /** Structured values for the visit's specialty template (key → value), validated against that exact version. */
    private java.util.Map<String, Object> specialtyValues = new java.util.LinkedHashMap<>();
}
