package com.smartclinic.medications;

import lombok.Getter;
import lombok.Setter;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.mapping.Document;

import java.time.Instant;

/** Which drug data is loaded per country, its source and whether it is demo data. Shown with every safety check. */
@Getter
@Setter
@Document("medication_datasets")
public class MedicationDataset {
    /** Country code, or "INTERACTIONS" for the interaction rule set. */
    @Id
    private String id;
    private String source;
    private String version;
    private boolean demo;
    private int records;
    private Instant importedAt;
    private String importedBy;
}
