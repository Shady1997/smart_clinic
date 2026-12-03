package com.smartclinic.medications;

import lombok.Getter;
import lombok.Setter;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.index.CompoundIndex;
import org.springframework.data.mongodb.core.mapping.Document;

/**
 * Pairwise rule between two ingredients or classes ("class:nsaids"), stored with a = alphabetically
 * first. Deterministic data from a maintained source — the AI is never the interaction checker.
 */
@Getter
@Setter
@Document("medication_interactions")
@CompoundIndex(name = "pair", def = "{'a': 1, 'b': 1}", unique = true)
public class DrugInteraction {
    public enum Severity { CONTRAINDICATED, MAJOR, MODERATE, MINOR }

    @Id
    private String id;
    private String a;
    private String b;
    private Severity severity;
    private String effect;
    private String recommendation;
    private String source;
    private String datasetVersion;
}
