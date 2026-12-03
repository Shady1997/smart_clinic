package com.smartclinic.clinical.domain;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
public class Diagnosis {
    public enum Kind { PRIMARY, SECONDARY }
    public enum Certainty { CONFIRMED, PROVISIONAL, DIFFERENTIAL }

    /** Optional ICD-10 code; a terminology service (SC-056) will validate it later. */
    @Size(max = 10) @Pattern(regexp = "^$|^[A-Z][0-9][0-9A-Z](\\.[0-9A-Z]{1,4})?$", message = "Use an ICD-10 code like J06.9") private String code;
    @NotBlank @Size(max = 300) private String description;
    private Kind kind = Kind.PRIMARY;
    private Certainty certainty = Certainty.PROVISIONAL;
}
