package com.smartclinic.prescriptions;

import com.smartclinic.common.model.BaseDocument;
import com.smartclinic.medications.Medication;
import lombok.Getter;
import lombok.Setter;
import org.springframework.data.mongodb.core.index.CompoundIndex;
import org.springframework.data.mongodb.core.index.CompoundIndexes;
import org.springframework.data.mongodb.core.mapping.Document;

import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Blueprint 4.11. Items are embedded (a prescription is always read and approved as a whole).
 * A FINALIZED prescription is never edited; it can only be CANCELLED and replaced.
 * The safety check result and the doctor's acknowledgements are stored with it, so the record shows
 * exactly what the doctor was warned about and why they proceeded.
 */
@Getter
@Setter
@Document("prescriptions")
@CompoundIndexes({
        @CompoundIndex(name = "clinic_patient_time", def = "{'clinicId': 1, 'patientId': 1, 'createdAt': -1}"),
        @CompoundIndex(name = "clinic_visit", def = "{'clinicId': 1, 'visitId': 1}"),
        @CompoundIndex(name = "patient_status", def = "{'patientId': 1, 'status': 1, 'finalizedAt': -1}")
})
public class Prescription extends BaseDocument {
    public enum Status { DRAFT, FINALIZED, CANCELLED }

    private String organizationId;
    private String clinicId;
    private String clinicName;
    private String clinicPhone;
    private String clinicCity;
    private String patientId;
    private String patientName;
    private String medicalRecordNumber;
    private LocalDate patientDateOfBirth;
    private String patientGender;
    private String visitId;
    private String createdByName;
    private String prescriptionNumber;
    private Status status = Status.DRAFT;
    private List<Item> items = new ArrayList<>();
    /** General advice printed under the items. */
    private String notes;
    private Safety safety;
    private List<Acknowledgement> acknowledgements = new ArrayList<>();
    private Instant finalizedAt;
    private String finalizedBy;
    private String finalizedByName;
    private Instant cancelledAt;
    private String cancelledBy;
    private String cancelReason;

    @Getter @Setter
    public static class Item {
        private String id;
        private String medicationId;
        private String displayName;
        private List<Medication.Ingredient> ingredients = new ArrayList<>();
        private Medication.Form form;
        private String strength;
        /** All four dosing fields are required to finalize and are always set by a clinician. */
        private String dose;
        private String route;
        private String frequency;
        private String duration;
        private String quantity;
        private String instructions;
        private boolean asNeeded;
        /** False for free-text items not found in the catalogue: they can't be safety-checked. */
        private boolean verified;
        private boolean controlled;
        /** CLINICIAN, or AI_SUGGESTED when added from an accepted AI suggestion (dosing is always set by the clinician). */
        private String source = "CLINICIAN";
        private String aiSuggestionId;
    }

    @Getter @Setter
    public static class Safety {
        private Instant checkedAt;
        private List<Alert> alerts = new ArrayList<>();
        private String catalogVersion;
        private String interactionsVersion;
        private boolean demoData;
    }

    @Getter @Setter
    public static class Alert {
        private String type;
        private String level;
        private String code;
        private List<String> itemIds;
        private Map<String, String> params;
    }

    @Getter @Setter
    public static class Acknowledgement {
        private String code;
        private String type;
        private String reason;
        private String by;
        private Instant at;
    }
}
