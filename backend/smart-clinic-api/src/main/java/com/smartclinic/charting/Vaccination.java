package com.smartclinic.charting;

import com.smartclinic.common.model.BaseDocument;
import lombok.Getter;
import lombok.Setter;
import org.springframework.data.mongodb.core.index.CompoundIndex;
import org.springframework.data.mongodb.core.mapping.Document;

import java.time.LocalDate;

/** A vaccine dose given (here or elsewhere), refused, or not given for a medical reason. */
@Getter
@Setter
@Document("vaccinations")
@CompoundIndex(name = "clinic_patient", def = "{'clinicId': 1, 'patientId': 1, 'givenOn': -1}")
public class Vaccination extends BaseDocument {
    public enum Status { GIVEN, GIVEN_ELSEWHERE, REFUSED, CONTRAINDICATED }
    public enum Site { LEFT_ARM, RIGHT_ARM, LEFT_THIGH, RIGHT_THIGH, ORAL, OTHER }

    private String organizationId;
    private String clinicId;
    private String patientId;
    private String code;
    private String name;
    private int doseNumber;
    private Status status = Status.GIVEN;
    private LocalDate givenOn;
    private String lotNumber;
    private LocalDate lotExpiry;
    private Site site;
    private String note;
    private String stockItemId;
    private String byName;
    private boolean enteredInError;
}
