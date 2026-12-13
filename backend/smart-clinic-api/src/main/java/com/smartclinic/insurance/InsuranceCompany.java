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
@Document("insurance_companies")
@CompoundIndex(name = "clinic_name", def = "{'clinicId': 1, 'name': 1}", unique = true)
public class InsuranceCompany extends BaseDocument {
    private String organizationId;
    private String clinicId;
    private String name;
    private String phone;
    private String email;
    /** Share of the bill the company usually pays, % (0–100). */
    private int defaultCoveragePercent = 80;
    private boolean active = true;
    private String notes;
}
