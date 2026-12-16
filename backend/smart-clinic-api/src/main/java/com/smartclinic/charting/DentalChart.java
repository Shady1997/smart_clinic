package com.smartclinic.charting;

import com.smartclinic.common.model.BaseDocument;
import lombok.Getter;
import lombok.Setter;
import org.springframework.data.mongodb.core.index.CompoundIndex;
import org.springframework.data.mongodb.core.mapping.Document;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.TreeSet;

/**
 * The patient's teeth at this clinic, by FDI number (11–48 permanent, 51–85 primary), with the surfaces involved
 * (M mesial, D distal, O occlusal/incisal, B buccal/labial, L lingual/palatal) and every change kept in the history.
 */
@Getter
@Setter
@Document("dental_charts")
@CompoundIndex(name = "clinic_patient", def = "{'clinicId': 1, 'patientId': 1}", unique = true)
public class DentalChart extends BaseDocument {
    public enum Dentition { PERMANENT, PRIMARY, MIXED }
    public enum Condition { HEALTHY, CARIES, FILLED, CROWN, ROOT_CANAL, FRACTURED, MISSING, IMPLANT, BRIDGE, EXTRACTION_PLANNED, TREATMENT_PLANNED }

    private String organizationId;
    private String clinicId;
    private String patientId;
    private Dentition dentition = Dentition.PERMANENT;
    private Map<String, Tooth> teeth = new TreeMap<>();
    /** Newest first; capped so the document stays small. */
    private List<Change> history = new ArrayList<>();

    @Getter
    @Setter
    public static class Tooth {
        private Condition condition = Condition.HEALTHY;
        private TreeSet<String> surfaces = new TreeSet<>();
        private String note;
        private Instant updatedAt;
        private String updatedByName;
    }

    @Getter
    @Setter
    public static class Change {
        private String tooth;
        private Condition from;
        private Condition to;
        private List<String> surfaces = new ArrayList<>();
        private String note;
        private String visitId;
        private Instant at;
        private String byName;
    }
}
