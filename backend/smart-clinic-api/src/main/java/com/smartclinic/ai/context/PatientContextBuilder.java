package com.smartclinic.ai.context;

import com.smartclinic.ai.context.PatientContext.Source;
import com.smartclinic.ai.context.PatientContext.SourceType;
import com.smartclinic.clinical.domain.HistoryCategory;
import com.smartclinic.clinical.domain.HistoryEntry;
import com.smartclinic.clinical.domain.MedicalVisit;
import com.smartclinic.clinical.domain.VisitStatus;
import com.smartclinic.clinical.repo.ExamOrderRepository;
import com.smartclinic.clinical.repo.HistoryEntryRepository;
import com.smartclinic.clinical.repo.MedicalVisitRepository;
import com.smartclinic.documents.domain.ExtractionStatus;
import com.smartclinic.documents.domain.MedicalDocument;
import com.smartclinic.documents.extraction.DocumentExtractionRepository;
import com.smartclinic.documents.repo.MedicalDocumentRepository;
import com.smartclinic.patients.repo.PatientClinicLinkRepository;
import com.smartclinic.patients.repo.PatientRepository;
import com.smartclinic.prescriptions.Prescription;
import com.smartclinic.prescriptions.PrescriptionRepository;
import com.smartclinic.specialty.SpecialtyTemplateService;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Component;

import java.time.*;
import java.time.format.DateTimeFormatter;
import java.util.*;

/**
 * Builds the bounded, cited context for one patient at one clinic. Only data from this clinic's records is
 * used. National IDs and contact details are never included; with deidentify=true, names, exact dates and
 * other identifiers are also removed from free text.
 */
@Component
public class PatientContextBuilder {
    static final int MAX_CHARS = 14_000;
    private static final DateTimeFormatter DAY = DateTimeFormatter.ISO_LOCAL_DATE;

    private final PatientRepository patients;
    private final PatientClinicLinkRepository links;
    private final HistoryEntryRepository history;
    private final MedicalVisitRepository visits;
    private final ExamOrderRepository orders;
    private final PrescriptionRepository prescriptions;
    private final MedicalDocumentRepository documents;
    private final DocumentExtractionRepository extractions;
    private final SpecialtyTemplateService templates;

    public PatientContextBuilder(PatientRepository patients, PatientClinicLinkRepository links, HistoryEntryRepository history,
                                 MedicalVisitRepository visits, ExamOrderRepository orders, PrescriptionRepository prescriptions,
                                 MedicalDocumentRepository documents, DocumentExtractionRepository extractions,
                                 SpecialtyTemplateService templates) {
        this.patients = patients;
        this.links = links;
        this.history = history;
        this.visits = visits;
        this.orders = orders;
        this.prescriptions = prescriptions;
        this.documents = documents;
        this.extractions = extractions;
        this.templates = templates;
    }

    public PatientContext build(String organizationId, String clinicId, String patientId, MedicalVisit currentVisit,
                                String language, boolean deidentify) {
        Instant now = Instant.now();
        var patient = patients.findById(patientId).orElseThrow();
        var link = links.findByClinicIdAndPatientIdAndStatus(clinicId, patientId, "ACTIVE").orElseThrow();
        List<String> names = List.of(Objects.toString(link.getDemographics().getFullName(), ""),
                patient.getSelfProfile() == null ? "" : Objects.toString(patient.getSelfProfile().getFullName(), ""));
        Fmt f = new Fmt(deidentify, names, now);

        List<Source> out = new ArrayList<>();
        int[] n = {0};
        java.util.function.Function<SourceType, String> nextRef = t -> "S" + (++n[0]);
        String guidance = null;

        if (currentVisit != null) {
            out.add(new Source("C", SourceType.CURRENT_VISIT, currentVisit.getId(), "current visit", describeVisit(currentVisit, f, true)));
            if (currentVisit.getTemplateCode() != null) {
                try {
                    guidance = templates.version(organizationId, currentVisit.getTemplateOwner(), currentVisit.getTemplateCode(),
                            currentVisit.getTemplateVersion()).getAiGuidance();
                } catch (RuntimeException ignored) { }
            }
        }

        for (HistoryEntry h : history.findByClinicIdAndPatientIdOrderByCreatedAtDesc(clinicId, patientId)) {
            if (h.getStatus() != HistoryEntry.Status.ACTIVE || out.size() > 40) continue;
            SourceType type = switch (h.getCategory()) {
                case ALLERGY -> SourceType.ALLERGY;
                case CHRONIC_CONDITION -> SourceType.CONDITION;
                case CURRENT_MEDICATION -> SourceType.MEDICATION;
                default -> SourceType.HISTORY;
            };
            StringBuilder t = new StringBuilder(category(h.getCategory())).append(": ").append(f.text(h.getTitle()));
            if (h.getSeverity() != null) t.append(" (severity ").append(h.getSeverity().name().toLowerCase()).append(")");
            if (h.getReaction() != null) t.append("; reaction: ").append(f.text(h.getReaction()));
            if (h.getDetails() != null) t.append("; ").append(f.text(h.getDetails()));
            if (h.getOnsetDate() != null) t.append("; since ").append(f.date(h.getOnsetDate()));
            out.add(new Source(nextRef.apply(type), type, h.getId(), category(h.getCategory()) + ": " + h.getTitle(), t.toString()));
        }

        var past = visits.findByClinicIdAndPatientIdOrderByVisitDateDesc(clinicId, patientId, PageRequest.of(0, 8)).getContent().stream()
                .filter(v -> v.getStatus() == VisitStatus.FINALIZED && (currentVisit == null || !v.getId().equals(currentVisit.getId())))
                .limit(5).toList();
        for (MedicalVisit v : past) {
            out.add(new Source(nextRef.apply(SourceType.VISIT), SourceType.VISIT, v.getId(),
                    "Visit " + DAY.format(v.getVisitDate().atZone(ZoneOffset.UTC)), describeVisit(v, f, false)));
        }

        orders.findByClinicIdAndPatientIdOrderByOrderedAtDesc(clinicId, patientId).stream()
                .filter(o -> o.getResultSummary() != null).limit(10).forEach(o -> out.add(new Source(nextRef.apply(SourceType.RESULT),
                        SourceType.RESULT, o.getId(), "Result: " + o.getTestName(),
                        "Result of " + f.text(o.getTestName()) + " (" + f.date(o.getResultedAt()) + ")"
                                + (Boolean.TRUE.equals(o.getResultAbnormal()) ? " [ABNORMAL]" : "") + ": " + f.text(o.getResultSummary()))));

        Instant since = now.minus(Duration.ofDays(180));
        prescriptions.findByClinicIdAndPatientIdOrderByCreatedAtDesc(clinicId, patientId).stream()
                .filter(p -> p.getStatus() == Prescription.Status.FINALIZED && p.getFinalizedAt() != null && p.getFinalizedAt().isAfter(since))
                .limit(5).forEach(p -> out.add(new Source(nextRef.apply(SourceType.PRESCRIPTION), SourceType.PRESCRIPTION, p.getId(),
                        "Prescription " + DAY.format(p.getFinalizedAt().atZone(ZoneOffset.UTC)),
                        "Prescription (" + f.date(p.getFinalizedAt()) + "): " + String.join("; ", p.getItems().stream()
                                .map(i -> i.getDisplayName() + " " + Objects.toString(i.getDose(), "") + " " + Objects.toString(i.getFrequency(), "")
                                        + " " + Objects.toString(i.getDuration(), "")).toList()))));

        documents.findByClinicIdAndPatientIdOrderByCreatedAtDesc(clinicId, patientId).stream()
                .filter(d -> d.getStatus() == MedicalDocument.Status.ACTIVE && d.getExtractionStatus() == ExtractionStatus.COMPLETED)
                .limit(4).forEach(d -> extractions.findByDocumentIdAndClinicId(d.getId(), clinicId).ifPresent(x -> {
                    String text = x.getText() == null ? "" : x.getText().strip();
                    if (text.length() > 1500) text = text.substring(0, 1500) + " …";
                    out.add(new Source(nextRef.apply(SourceType.DOCUMENT), SourceType.DOCUMENT, d.getId(), "Document: " + d.getTitle(),
                            "Document \"" + f.text(d.getTitle()) + "\" (" + d.getDocumentType() + ", " + f.date(d.getCreatedAt())
                                    + ", machine-extracted text): " + f.text(text)));
                }));

        // Keep within budget: drop the oldest/longest optional items first (documents, then old visits).
        int total = out.stream().mapToInt(s -> s.text().length()).sum();
        ListIterator<Source> it = out.listIterator(out.size());
        while (total > MAX_CHARS && it.hasPrevious()) {
            Source s = it.previous();
            if (s.type() == SourceType.DOCUMENT || s.type() == SourceType.VISIT) {
                total -= s.text().length();
                it.remove();
            }
        }

        String sex = patient.getIdentity().getGender() == null ? "unspecified" : patient.getIdentity().getGender().name().toLowerCase();
        return new PatientContext(Deidentifier.ageText(patient.getIdentity().getDateOfBirth(), LocalDate.now()), sex,
                "ar".equals(language) ? "ar" : "en", deidentify, guidance, List.copyOf(out));
    }

    private static String describeVisit(MedicalVisit v, Fmt f, boolean current) {
        var c = v.getContent();
        StringBuilder b = new StringBuilder(current ? "Current visit" : "Visit (" + f.date(v.getVisitDate()) + ")");
        if (v.getTemplateCode() != null) b.append(" [").append(v.getTemplateCode()).append("]");
        b.append(": ");
        if (c.getChiefComplaint() != null) b.append("complaint: ").append(f.text(c.getChiefComplaint())).append(". ");
        if (c.getSymptoms() != null && !c.getSymptoms().isEmpty()) {
            b.append("symptoms: ").append(String.join(", ", c.getSymptoms().stream()
                    .map(s -> f.text(s.getDescription()) + (s.getDuration() != null ? " (" + f.text(s.getDuration()) + ")" : "")).toList())).append(". ");
        }
        var vt = c.getVitals();
        if (vt != null) {
            List<String> parts = new ArrayList<>();
            if (vt.getTemperatureC() != null) parts.add("temp " + vt.getTemperatureC() + "°C");
            if (vt.getSystolicMmHg() != null && vt.getDiastolicMmHg() != null) parts.add("BP " + vt.getSystolicMmHg() + "/" + vt.getDiastolicMmHg());
            if (vt.getHeartRateBpm() != null) parts.add("pulse " + vt.getHeartRateBpm());
            if (vt.getRespiratoryRatePerMin() != null) parts.add("RR " + vt.getRespiratoryRatePerMin());
            if (vt.getOxygenSaturationPct() != null) parts.add("SpO2 " + vt.getOxygenSaturationPct() + "%");
            if (vt.getWeightKg() != null) parts.add("weight " + vt.getWeightKg() + " kg");
            if (!parts.isEmpty()) b.append("vitals: ").append(String.join(", ", parts)).append(". ");
        }
        if (c.getSpecialtyValues() != null && !c.getSpecialtyValues().isEmpty()) {
            b.append("specialty findings: ").append(c.getSpecialtyValues().entrySet().stream()
                    .map(e -> e.getKey() + "=" + (e.getValue() instanceof String sv ? f.text(sv) : e.getValue())).toList()).append(". ");
        }
        if (c.getExaminationFindings() != null) b.append("examination: ").append(f.text(c.getExaminationFindings())).append(". ");
        if (!current) {
            if (c.getAssessment() != null) b.append("assessment: ").append(f.text(c.getAssessment())).append(". ");
            if (c.getDiagnoses() != null && !c.getDiagnoses().isEmpty()) {
                b.append("diagnoses: ").append(String.join("; ", c.getDiagnoses().stream()
                        .map(d -> f.text(d.getDescription()) + (d.getCode() != null ? " (" + d.getCode() + ")" : "")).toList())).append(". ");
            }
            if (c.getPlan() != null) b.append("plan: ").append(f.text(c.getPlan())).append(". ");
        }
        String s = b.toString();
        return s.length() > 1200 ? s.substring(0, 1200) + " …" : s;
    }

    private static String category(HistoryCategory c) {
        return switch (c) {
            case ALLERGY -> "Allergy";
            case CHRONIC_CONDITION -> "Chronic condition";
            case CURRENT_MEDICATION -> "Current medication";
            case PAST_SURGERY -> "Past surgery";
            case FAMILY_HISTORY -> "Family history";
            case SOCIAL_HISTORY -> "Social history";
            case IMMUNIZATION -> "Immunization";
        };
    }

    /** Formatting that de-identifies when needed. */
    private record Fmt(boolean deid, List<String> names, Instant now) {
        String text(String s) { return s == null ? "" : deid ? Deidentifier.scrub(s, names) : s; }
        String date(Instant i) { return i == null ? "date unknown" : deid ? Deidentifier.relative(i, now) : DAY.format(i.atZone(ZoneOffset.UTC)); }
        String date(LocalDate d) { return d == null ? "date unknown" : deid ? Deidentifier.relative(d, now) : d.toString(); }
    }
}
