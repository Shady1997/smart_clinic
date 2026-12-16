package com.smartclinic.charting;

import com.smartclinic.common.model.BaseDocument;
import lombok.Getter;
import lombok.Setter;
import org.springframework.data.mongodb.core.index.Indexed;
import org.springframework.data.mongodb.core.mapping.Document;

import java.util.ArrayList;
import java.util.List;

/** The clinic's routine vaccination schedule: which dose is due at what age. Starts as an editable example. */
@Getter
@Setter
@Document("vaccine_schedules")
public class VaccineSchedule extends BaseDocument {
    private String organizationId;
    @Indexed(unique = true)
    private String clinicId;
    private String name;
    private List<Dose> doses = new ArrayList<>();
    /** True until someone at the clinic saves it: the screen asks them to check it against the national schedule. */
    private boolean example = true;

    @Getter
    @Setter
    public static class Dose {
        private String code;
        private String name;
        private int doseNumber;
        /** Age in days at which the dose is due. */
        private int ageDays;
        private String note;

        public Dose() {}

        public Dose(String code, String name, int doseNumber, int ageDays) {
            this.code = code;
            this.name = name;
            this.doseNumber = doseNumber;
            this.ageDays = ageDays;
        }
    }
}
