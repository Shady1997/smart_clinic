package com.smartclinic.clinical.domain;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
public class Symptom {
    public enum Severity { MILD, MODERATE, SEVERE }
    /** Who reported it — keeps patient-reported and clinician-observed findings distinguishable. */
    public enum Source { PATIENT_REPORTED, CLINICIAN_OBSERVED }

    @NotBlank @Size(max = 300) private String description;
    @Size(max = 60) private String duration;
    private Severity severity;
    private Source source = Source.PATIENT_REPORTED;
}
