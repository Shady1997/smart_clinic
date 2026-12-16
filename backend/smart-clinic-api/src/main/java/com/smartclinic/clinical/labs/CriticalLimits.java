package com.smartclinic.clinical.labs;

import com.smartclinic.common.model.BaseDocument;
import lombok.Getter;
import lombok.Setter;
import org.springframework.data.mongodb.core.index.Indexed;
import org.springframework.data.mongodb.core.mapping.Document;

import java.util.ArrayList;
import java.util.List;

/** Values so far out of range that the doctor must be told at once (the lab's "panic values"), per clinic. */
@Getter
@Setter
@Document("lab_critical_limits")
public class CriticalLimits extends BaseDocument {
    private String organizationId;
    @Indexed(unique = true)
    private String clinicId;
    private List<Limit> limits = new ArrayList<>();
    /** True until the clinic saves its own list (the screen asks them to check it with their lab). */
    private boolean starter = true;

    @Getter
    @Setter
    public static class Limit {
        /** Test name and other names it is reported under, e.g. Potassium, K, K+. */
        private List<String> names = new ArrayList<>();
        /** Applies only when the result uses this unit; empty = any unit. */
        private String unit;
        private Double below;
        private Double above;

        public Limit() {}

        public Limit(List<String> names, String unit, Double below, Double above) {
            this.names = new ArrayList<>(names);
            this.unit = unit;
            this.below = below;
            this.above = above;
        }
    }
}
