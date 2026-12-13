package com.smartclinic.insurance;

import com.smartclinic.common.model.BaseDocument;
import lombok.Getter;
import lombok.Setter;
import org.springframework.data.mongodb.core.index.CompoundIndex;
import org.springframework.data.mongodb.core.index.Indexed;
import org.springframework.data.mongodb.core.mapping.Document;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

@Getter
@Setter
@Document("insurance_coverages")
public class PatientCoverage extends BaseDocument {
    private String organizationId;
    @Indexed
    private String clinicId;
    @Indexed
    private String patientId;
    private String companyId;
    private String companyName;
    private String memberNumber;
    private String planName;
    /** Overrides the company's usual share for this patient, %. */
    private Integer coveragePercent;
    private LocalDate validFrom;
    private LocalDate validTo;
    private boolean active = true;
}
