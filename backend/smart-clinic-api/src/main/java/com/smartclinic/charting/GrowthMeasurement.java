package com.smartclinic.charting;

import com.smartclinic.common.model.BaseDocument;
import lombok.Getter;
import lombok.Setter;
import org.springframework.data.mongodb.core.index.CompoundIndex;
import org.springframework.data.mongodb.core.mapping.Document;

import java.time.LocalDate;

/** A child's weight, length/height and head size on a date. Weight and height from visit vital signs are used too. */
@Getter
@Setter
@Document("growth_measurements")
@CompoundIndex(name = "clinic_patient_date", def = "{'clinicId': 1, 'patientId': 1, 'measuredOn': 1}")
public class GrowthMeasurement extends BaseDocument {
    private String organizationId;
    private String clinicId;
    private String patientId;
    private LocalDate measuredOn;
    private Double weightKg;
    private Double heightCm;
    private Double headCm;
    private String note;
    private String byName;
    private boolean enteredInError;
}
