package com.smartclinic.integrations.fhir;

import com.smartclinic.appointments.domain.Appointment;
import com.smartclinic.charting.Vaccination;
import com.smartclinic.clinical.domain.Diagnosis;
import com.smartclinic.clinical.domain.ExamOrder;
import com.smartclinic.clinical.domain.HistoryEntry;
import com.smartclinic.clinical.domain.MedicalVisit;
import com.smartclinic.clinical.domain.VitalSigns;
import com.smartclinic.patients.service.PatientService;
import com.smartclinic.prescriptions.Prescription;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Builds FHIR R4 JSON (as maps) from the clinic's records. Codes: ICD-10 for diagnoses, LOINC for vital signs;
 * lab tests are sent as text because the clinic records them by name.
 */
public final class FhirMapper {
    public static final String ICD10 = "http://hl7.org/fhir/sid/icd-10";
    public static final String LOINC = "http://loinc.org";
    static final String OBS_CATEGORY = "http://terminology.hl7.org/CodeSystem/observation-category";

    private FhirMapper() {}

    public static String mrnSystem(String clinicId) { return "urn:smartclinic:clinic:" + clinicId + ":mrn"; }

    public static Map<String, Object> patient(String clinicId, PatientService.PatientView p) {
        var r = res("Patient", p.id());
        r.put("identifier", List.of(Map.of("system", mrnSystem(clinicId), "value", p.medicalRecordNumber())));
        var d = p.demographics();
        if (d != null) {
            r.put("name", List.of(Map.of("text", d.getFullName())));
            List<Map<String, Object>> telecom = new ArrayList<>();
            if (d.getPhone() != null) telecom.add(Map.of("system", "phone", "value", d.getPhone()));
            if (d.getEmail() != null) telecom.add(Map.of("system", "email", "value", d.getEmail()));
            if (!telecom.isEmpty()) r.put("telecom", telecom);
            if (d.getCity() != null) r.put("address", List.of(Map.of("city", d.getCity())));
        }
        if (p.gender() != null) r.put("gender", switch (p.gender()) { case MALE -> "male"; case FEMALE -> "female"; default -> "unknown"; });
        if (p.dateOfBirth() != null) r.put("birthDate", p.dateOfBirth().toString());
        return r;
    }

    public static Map<String, Object> encounter(MedicalVisit v) {
        var r = res("Encounter", v.getId());
        r.put("status", v.getStatus() == com.smartclinic.clinical.domain.VisitStatus.FINALIZED ? "finished" : "in-progress");
        r.put("class", Map.of("system", "http://terminology.hl7.org/CodeSystem/v3-ActCode", "code", "AMB", "display", "ambulatory"));
        r.put("subject", ref("Patient", v.getPatientId()));
        if (v.getVisitDate() != null) r.put("period", Map.of("start", v.getVisitDate().toString()));
        if (v.getDoctorName() != null) r.put("participant", List.of(Map.of("individual", Map.of("display", v.getDoctorName()))));
        if (v.getContent() != null && v.getContent().getChiefComplaint() != null) r.put("reasonCode", List.of(Map.of("text", v.getContent().getChiefComplaint())));
        return r;
    }

    public static Map<String, Object> conditionFromVisit(MedicalVisit v, int i, Diagnosis d) {
        var r = res("Condition", v.getId() + "-" + i);
        r.put("clinicalStatus", concept("http://terminology.hl7.org/CodeSystem/condition-clinical", "active"));
        r.put("verificationStatus", concept("http://terminology.hl7.org/CodeSystem/condition-ver-status",
                switch (d.getCertainty() == null ? Diagnosis.Certainty.PROVISIONAL : d.getCertainty()) {
                    case CONFIRMED -> "confirmed"; case PROVISIONAL -> "provisional"; case DIFFERENTIAL -> "differential";
                }));
        r.put("category", List.of(concept("http://terminology.hl7.org/CodeSystem/condition-category", "encounter-diagnosis")));
        r.put("code", code(d.getCode() == null || d.getCode().isBlank() ? null : ICD10, d.getCode(), d.getDescription()));
        r.put("subject", ref("Patient", v.getPatientId()));
        r.put("encounter", ref("Encounter", v.getId()));
        if (v.getVisitDate() != null) r.put("recordedDate", v.getVisitDate().toString());
        return r;
    }

    public static Map<String, Object> conditionFromHistory(HistoryEntry h) {
        var r = res("Condition", h.getId());
        r.put("clinicalStatus", concept("http://terminology.hl7.org/CodeSystem/condition-clinical", h.getStatus() == HistoryEntry.Status.ACTIVE ? "active" : "resolved"));
        r.put("category", List.of(concept("http://terminology.hl7.org/CodeSystem/condition-category", "problem-list-item")));
        r.put("code", Map.of("text", h.getTitle()));
        r.put("subject", ref("Patient", h.getPatientId()));
        if (h.getOnsetDate() != null) r.put("onsetDateTime", h.getOnsetDate().toString());
        if (h.getDetails() != null) r.put("note", List.of(Map.of("text", h.getDetails())));
        return r;
    }

    public static Map<String, Object> allergy(HistoryEntry h) {
        var r = res("AllergyIntolerance", h.getId());
        r.put("clinicalStatus", concept("http://terminology.hl7.org/CodeSystem/allergyintolerance-clinical", h.getStatus() == HistoryEntry.Status.ACTIVE ? "active" : "resolved"));
        r.put("code", Map.of("text", h.getTitle()));
        r.put("patient", ref("Patient", h.getPatientId()));
        if (h.getSeverity() != null) r.put("criticality", h.getSeverity() == HistoryEntry.Severity.SEVERE || h.getSeverity() == HistoryEntry.Severity.LIFE_THREATENING ? "high" : "low");
        if (h.getReaction() != null) r.put("reaction", List.of(Map.of("manifestation", List.of(Map.of("text", h.getReaction())))));
        return r;
    }

    public static List<Map<String, Object>> labObservations(ExamOrder o) {
        List<Map<String, Object>> out = new ArrayList<>();
        int i = 0;
        for (var v : o.getResultValues()) {
            var r = res("Observation", o.getId() + "-" + i++);
            r.put("status", "final");
            r.put("category", List.of(concept(OBS_CATEGORY, "laboratory")));
            r.put("code", Map.of("text", v.getName()));
            r.put("subject", ref("Patient", o.getPatientId()));
            if (o.getVisitId() != null) r.put("encounter", ref("Encounter", o.getVisitId()));
            if (o.getResultedAt() != null) r.put("effectiveDateTime", o.getResultedAt().toString());
            Double x = number(v.getValue());
            if (x != null) {
                var q = new LinkedHashMap<String, Object>();
                q.put("value", x);
                if (v.getUnit() != null) q.put("unit", v.getUnit());
                r.put("valueQuantity", q);
            } else {
                r.put("valueString", v.getValue());
            }
            if (v.getFlag() != null) r.put("interpretation", List.of(concept("http://terminology.hl7.org/CodeSystem/v3-ObservationInterpretation",
                    switch (v.getFlag()) { case LOW -> "L"; case HIGH -> "H"; case NORMAL -> "N"; })));
            if (v.getRefLow() != null || v.getRefHigh() != null) {
                var range = new LinkedHashMap<String, Object>();
                if (v.getRefLow() != null) range.put("low", quantity(v.getRefLow(), v.getUnit()));
                if (v.getRefHigh() != null) range.put("high", quantity(v.getRefHigh(), v.getUnit()));
                r.put("referenceRange", List.of(range));
            }
            out.add(r);
        }
        return out;
    }

    /** Vital signs of a visit with their LOINC codes; blood pressure as one panel with two components. */
    public static List<Map<String, Object>> vitalObservations(MedicalVisit v) {
        List<Map<String, Object>> out = new ArrayList<>();
        VitalSigns s = v.getContent() == null ? null : v.getContent().getVitals();
        if (s == null || v.getVisitDate() == null) return out;
        if (s.getSystolicMmHg() != null && s.getDiastolicMmHg() != null) {
            var r = vital(v, "bp", "85354-9", "Blood pressure panel");
            r.put("component", List.of(
                    Map.of("code", code(LOINC, "8480-6", "Systolic blood pressure"), "valueQuantity", ucum(s.getSystolicMmHg(), "mm[Hg]")),
                    Map.of("code", code(LOINC, "8462-4", "Diastolic blood pressure"), "valueQuantity", ucum(s.getDiastolicMmHg(), "mm[Hg]"))));
            out.add(r);
        }
        add(out, v, "hr", "8867-4", "Heart rate", s.getHeartRateBpm(), "/min");
        add(out, v, "rr", "9279-1", "Respiratory rate", s.getRespiratoryRatePerMin(), "/min");
        add(out, v, "temp", "8310-5", "Body temperature", s.getTemperatureC(), "Cel");
        add(out, v, "spo2", "2708-6", "Oxygen saturation in arterial blood", s.getOxygenSaturationPct(), "%");
        add(out, v, "wt", "29463-7", "Body weight", s.getWeightKg(), "kg");
        add(out, v, "ht", "8302-2", "Body height", s.getHeightCm(), "cm");
        return out;
    }

    public static List<Map<String, Object>> medicationRequests(Prescription p) {
        List<Map<String, Object>> out = new ArrayList<>();
        int i = 0;
        for (var it : p.getItems()) {
            var r = res("MedicationRequest", p.getId() + "-" + i++);
            r.put("status", p.getStatus() == Prescription.Status.CANCELLED ? "cancelled" : "active");
            r.put("intent", "order");
            r.put("medicationCodeableConcept", Map.of("text", it.getDisplayName() + (it.getStrength() == null ? "" : " " + it.getStrength())));
            r.put("subject", ref("Patient", p.getPatientId()));
            if (p.getVisitId() != null) r.put("encounter", ref("Encounter", p.getVisitId()));
            if (p.getFinalizedAt() != null) r.put("authoredOn", p.getFinalizedAt().toString());
            if (p.getFinalizedByName() != null) r.put("requester", Map.of("display", p.getFinalizedByName()));
            String text = String.join(" ", java.util.stream.Stream.of(it.getDose(), it.getRoute(), it.getFrequency(), it.getDuration(), it.getInstructions())
                    .filter(s -> s != null && !s.isBlank()).toList());
            if (!text.isBlank()) r.put("dosageInstruction", List.of(Map.of("text", text, "asNeededBoolean", it.isAsNeeded())));
            out.add(r);
        }
        return out;
    }

    public static Map<String, Object> immunization(Vaccination v) {
        var r = res("Immunization", v.getId());
        r.put("status", switch (v.getStatus()) { case GIVEN, GIVEN_ELSEWHERE -> "completed"; default -> "not-done"; });
        r.put("vaccineCode", Map.of("text", v.getName(), "coding", List.of(Map.of("system", "urn:smartclinic:vaccine", "code", v.getCode()))));
        r.put("patient", ref("Patient", v.getPatientId()));
        if (v.getGivenOn() != null) r.put("occurrenceDateTime", v.getGivenOn().toString());
        r.put("primarySource", v.getStatus() == Vaccination.Status.GIVEN);
        if (v.getLotNumber() != null) r.put("lotNumber", v.getLotNumber());
        if (v.getLotExpiry() != null) r.put("expirationDate", v.getLotExpiry().toString());
        r.put("protocolApplied", List.of(Map.of("doseNumberPositiveInt", v.getDoseNumber())));
        return r;
    }

    public static Map<String, Object> appointment(Appointment a) {
        var r = res("Appointment", a.getId());
        r.put("status", switch (a.getStatus()) {
            case PENDING_PAYMENT -> "pending"; case BOOKED -> "booked"; case CHECKED_IN -> "arrived"; case COMPLETED -> "fulfilled";
            case CANCELLED -> "cancelled"; case NO_SHOW -> "noshow";
        });
        r.put("start", a.getStartAt().toString());
        if (a.getEndAt() != null) r.put("end", a.getEndAt().toString());
        List<Map<String, Object>> participants = new ArrayList<>();
        if (a.getPatientId() != null) participants.add(Map.of("actor", ref("Patient", a.getPatientId()), "status", "accepted"));
        if (a.getDoctorName() != null) participants.add(Map.of("actor", Map.of("display", a.getDoctorName()), "status", "accepted"));
        r.put("participant", participants);
        return r;
    }

    public static Map<String, Object> bundle(List<Map<String, Object>> resources, String base) {
        var b = new LinkedHashMap<String, Object>();
        b.put("resourceType", "Bundle");
        b.put("type", "searchset");
        b.put("total", resources.size());
        b.put("entry", resources.stream().map(r -> Map.of("fullUrl", base + "/" + r.get("resourceType") + "/" + r.get("id"), "resource", r,
                "search", Map.of("mode", "match"))).toList());
        return b;
    }

    public static Map<String, Object> outcome(String severity, String code, String text) {
        return Map.of("resourceType", "OperationOutcome", "issue", List.of(Map.of("severity", severity, "code", code, "diagnostics", text)));
    }

    // ── helpers ──

    static LinkedHashMap<String, Object> res(String type, String id) {
        var r = new LinkedHashMap<String, Object>();
        r.put("resourceType", type);
        r.put("id", id);
        return r;
    }

    static Map<String, Object> ref(String type, String id) { return Map.of("reference", type + "/" + id); }

    static Map<String, Object> concept(String system, String code) { return Map.of("coding", List.of(Map.of("system", system, "code", code))); }

    static Map<String, Object> code(String system, String code, String text) {
        var m = new LinkedHashMap<String, Object>();
        if (system != null && code != null) m.put("coding", List.of(Map.of("system", system, "code", code)));
        if (text != null) m.put("text", text);
        return m;
    }

    static Map<String, Object> quantity(double v, String unit) {
        var m = new LinkedHashMap<String, Object>();
        m.put("value", v);
        if (unit != null) m.put("unit", unit);
        return m;
    }

    static Map<String, Object> ucum(Number v, String unit) {
        return Map.of("value", v instanceof BigDecimal b ? b.doubleValue() : v.doubleValue(), "unit", unit, "system", "http://unitsofmeasure.org", "code", unit);
    }

    private static Map<String, Object> vital(MedicalVisit v, String suffix, String loinc, String display) {
        var r = res("Observation", v.getId() + "-" + suffix);
        r.put("status", "final");
        r.put("category", List.of(concept(OBS_CATEGORY, "vital-signs")));
        r.put("code", code(LOINC, loinc, display));
        r.put("subject", ref("Patient", v.getPatientId()));
        r.put("encounter", ref("Encounter", v.getId()));
        r.put("effectiveDateTime", v.getVisitDate().toString());
        return r;
    }

    private static void add(List<Map<String, Object>> out, MedicalVisit v, String suffix, String loinc, String display, Number value, String unit) {
        if (value == null) return;
        var r = vital(v, suffix, loinc, display);
        r.put("valueQuantity", ucum(value, unit));
        out.add(r);
    }

    static Double number(String s) {
        if (s == null) return null;
        try {
            return Double.parseDouble(s.strip().replace(',', '.'));
        } catch (NumberFormatException e) {
            return null;
        }
    }

    public static String now() { return Instant.now().toString(); }
}
