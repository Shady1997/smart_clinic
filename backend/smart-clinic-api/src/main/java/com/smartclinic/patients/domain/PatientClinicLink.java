package com.smartclinic.patients.domain;

import com.smartclinic.common.model.BaseDocument;
import lombok.Getter;
import lombok.Setter;
import org.springframework.data.mongodb.core.index.CompoundIndex;
import org.springframework.data.mongodb.core.index.CompoundIndexes;
import org.springframework.data.mongodb.core.mapping.Document;

import java.time.LocalDate;

/** The clinic's relationship with a patient: the only path to that patient's data in clinic context. */
@Getter
@Setter
@Document("patient_clinic_links")
@CompoundIndexes({
        @CompoundIndex(name = "clinic_patient", def = "{'clinicId': 1, 'patientId': 1}", unique = true),
        @CompoundIndex(name = "clinic_mrn", def = "{'clinicId': 1, 'medicalRecordNumber': 1}", unique = true),
        @CompoundIndex(name = "clinic_name", def = "{'clinicId': 1, 'searchName': 1}"),
        @CompoundIndex(name = "clinic_phone", def = "{'clinicId': 1, 'demographics.phone': 1}"),
        @CompoundIndex(name = "patient", def = "{'patientId': 1}"),
        @CompoundIndex(name = "clinic_tags", def = "{'clinicId': 1, 'tags': 1}")
})
public class PatientClinicLink extends BaseDocument {
    private String patientId;
    private String organizationId;
    private String clinicId;
    private String medicalRecordNumber;
    private Demographics demographics = new Demographics();
    /** Lower-cased, diacritics-folded name for prefix search within the clinic. */
    private String searchName;
    /** Denormalized for clinic-local duplicate detection. */
    private LocalDate dateOfBirth;
    private String status = "ACTIVE";
    private RegistrationSource linkSource;
    /** Clinic labels such as Diabetic, VIP, Pregnant (chips on the record; search filter). */
    private java.util.List<String> tags = new java.util.ArrayList<>();
    /** When this record was merged into another one: the record that was kept. */
    private String mergedIntoPatientId;
    /** Reference into patient_consents once SC-048 lands. */
    private String consentReference;
}
