package com.smartclinic.clinical.summary;

import com.smartclinic.appointments.domain.Appointment;
import com.smartclinic.appointments.domain.AppointmentStatus;
import com.smartclinic.authorization.TenantContext;
import com.smartclinic.charting.BodyMark;
import com.smartclinic.charting.PatientFacts;
import com.smartclinic.charting.VaccineService;
import com.smartclinic.clinical.domain.Diagnosis;
import com.smartclinic.clinical.domain.ExamOrder;
import com.smartclinic.clinical.domain.HistoryCategory;
import com.smartclinic.clinical.domain.HistoryEntry;
import com.smartclinic.clinical.domain.MedicalVisit;
import com.smartclinic.clinical.domain.VitalSigns;
import com.smartclinic.clinical.repo.HistoryEntryRepository;
import com.smartclinic.tasks.StaffTask;
import org.springframework.data.domain.Sort;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.time.LocalDate;
import java.time.Period;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** The patient header card (what a doctor needs in five seconds) and the diagnosis timeline. */
@Service
public class PatientSummaryService {
    public record Allergy(String title, HistoryEntry.Severity severity, String reaction) {}
    public record LastVisit(String id, Instant at, String doctorName, String diagnosis) {}
    public record NextAppointment(String id, Instant at, String doctorName) {}
    public record Card(String ageText, Integer ageYears, Integer ageMonths, String sex, List<Allergy> allergies, List<String> conditions,
                       List<String> medicines, LastVisit lastVisit, NextAppointment next, VitalSigns lastVitals, Instant lastVitalsAt,
                       long criticalOpen, long abnormalRecent, long tasksOpen, long vaccinesOverdue, long bodyMarksActive) {}
    public record Occurrence(Instant at, String visitId, Diagnosis.Certainty certainty, String doctorName) {}
    public record Lane(String key, String code, String description, String source, LocalDate onset, Instant first, Instant last,
                       int count, boolean active, List<Occurrence> occurrences) {}

    private final MongoTemplate mongo;
    private final PatientFacts facts;
    private final HistoryEntryRepository history;
    private final VaccineService vaccines;

    public PatientSummaryService(MongoTemplate mongo, PatientFacts facts, HistoryEntryRepository history, VaccineService vaccines) {
        this.mongo = mongo;
        this.facts = facts;
        this.history = history;
        this.vaccines = vaccines;
    }

    public Card card(TenantContext ctx, String patientId) {
        var f = facts.of(ctx, patientId);
        Criteria mine = Criteria.where("clinicId").is(ctx.clinicId()).and("patientId").is(patientId);
        List<HistoryEntry> active = history.findByClinicIdAndPatientIdOrderByCreatedAtDesc(ctx.clinicId(), patientId).stream()
                .filter(h -> h.getStatus() == HistoryEntry.Status.ACTIVE).toList();
        List<Allergy> allergies = active.stream().filter(h -> h.getCategory() == HistoryCategory.ALLERGY)
                .sorted(Comparator.comparing((HistoryEntry h) -> h.getSeverity() == null ? 0 : -h.getSeverity().ordinal()))
                .map(h -> new Allergy(h.getTitle(), h.getSeverity(), h.getReaction())).toList();
        List<String> conditions = active.stream().filter(h -> h.getCategory() == HistoryCategory.CHRONIC_CONDITION).map(HistoryEntry::getTitle).toList();
        List<String> medicines = active.stream().filter(h -> h.getCategory() == HistoryCategory.CURRENT_MEDICATION).map(HistoryEntry::getTitle).toList();

        MedicalVisit last = mongo.findOne(new Query(Criteria.where("clinicId").is(ctx.clinicId()).and("patientId").is(patientId))
                .with(Sort.by(Sort.Direction.DESC, "visitDate")), MedicalVisit.class);
        LastVisit lastVisit = last == null ? null : new LastVisit(last.getId(), last.getVisitDate(), last.getDoctorName(),
                last.getContent() == null || last.getContent().getDiagnoses().isEmpty() ? null : last.getContent().getDiagnoses().getFirst().getDescription());
        MedicalVisit withVitals = mongo.findOne(new Query(Criteria.where("clinicId").is(ctx.clinicId()).and("patientId").is(patientId)
                .orOperator(Criteria.where("content.vitals.systolicMmHg").ne(null), Criteria.where("content.vitals.weightKg").ne(null),
                        Criteria.where("content.vitals.heartRateBpm").ne(null)))
                .with(Sort.by(Sort.Direction.DESC, "visitDate")), MedicalVisit.class);

        Appointment next = mongo.findOne(new Query(Criteria.where("clinicId").is(ctx.clinicId()).and("patientId").is(patientId)
                .and("status").in(AppointmentStatus.BOOKED, AppointmentStatus.CHECKED_IN).and("startAt").gte(Instant.now()))
                .with(Sort.by("startAt")), Appointment.class);

        long critical = mongo.count(new Query(Criteria.where("clinicId").is(ctx.clinicId()).and("patientId").is(patientId)
                .and("critical").is(true).and("criticalAcknowledgedAt").isNull()), ExamOrder.class);
        long abnormal = mongo.count(new Query(Criteria.where("clinicId").is(ctx.clinicId()).and("patientId").is(patientId)
                .and("resultAbnormal").is(true).and("resultedAt").gte(Instant.now().minusSeconds(90L * 86400))), ExamOrder.class);
        long tasks = mongo.count(new Query(Criteria.where("clinicId").is(ctx.clinicId()).and("patientId").is(patientId)
                .and("status").is(StaffTask.Status.OPEN)), StaffTask.class);
        long marks = mongo.count(new Query(mine).addCriteria(Criteria.where("status").is(BodyMark.Status.ACTIVE)), BodyMark.class);
        long overdue = 0;
        if (f.dateOfBirth() != null && Period.between(f.dateOfBirth(), f.today()).getYears() < 19) {
            overdue = vaccines.card(ctx, patientId).schedule().stream().filter(d -> d.state() == VaccineService.DueState.OVERDUE).count();
        }

        Integer years = null, months = null;
        if (f.dateOfBirth() != null) {
            Period p = Period.between(f.dateOfBirth(), f.today());
            years = p.getYears();
            months = p.getYears() * 12 + p.getMonths();
        }
        return new Card(ageText(f.dateOfBirth(), f.today()), years, months, f.gender().name(), allergies, conditions, medicines, lastVisit,
                next == null ? null : new NextAppointment(next.getId(), next.getStartAt(), next.getDoctorName()),
                withVitals == null ? null : withVitals.getContent().getVitals(), withVitals == null ? null : withVitals.getVisitDate(),
                critical, abnormal, tasks, overdue, marks);
    }

    /** Language-neutral age: "3y", "14m", "20d" (the screen translates the unit). */
    static String ageText(LocalDate dob, LocalDate today) {
        if (dob == null) return null;
        Period p = Period.between(dob, today);
        if (p.getYears() >= 3) return p.getYears() + "y";
        int m = p.getYears() * 12 + p.getMonths();
        if (m >= 1) return m + "m";
        return Math.max(0, p.getDays()) + "d";
    }

    /** One lane per diagnosis (by ICD-10 code, or by the wording when there is no code), with each visit it was made. */
    public List<Lane> diagnosisTimeline(TenantContext ctx, String patientId) {
        facts.of(ctx, patientId);
        List<MedicalVisit> visits = mongo.find(new Query(Criteria.where("clinicId").is(ctx.clinicId()).and("patientId").is(patientId)
                .and("content.diagnoses.0").exists(true)).with(Sort.by("visitDate")).limit(1000), MedicalVisit.class);
        List<HistoryEntry> chronic = history.findByClinicIdAndPatientIdOrderByCreatedAtDesc(ctx.clinicId(), patientId).stream()
                .filter(h -> h.getCategory() == HistoryCategory.CHRONIC_CONDITION && h.getStatus() != HistoryEntry.Status.ENTERED_IN_ERROR).toList();
        return lanes(visits, chronic);
    }

    static List<Lane> lanes(List<MedicalVisit> visits, List<HistoryEntry> chronic) {
        Map<String, List<Occurrence>> occ = new LinkedHashMap<>();
        Map<String, String[]> label = new LinkedHashMap<>();
        for (MedicalVisit v : visits) {
            if (v.getVisitDate() == null) continue;
            for (Diagnosis d : v.getContent().getDiagnoses()) {
                String key = key(d.getCode(), d.getDescription());
                label.putIfAbsent(key, new String[]{d.getCode(), d.getDescription()});
                occ.computeIfAbsent(key, k -> new ArrayList<>()).add(new Occurrence(v.getVisitDate(), v.getId(), d.getCertainty(), v.getDoctorName()));
            }
        }
        List<Lane> out = new ArrayList<>();
        for (HistoryEntry h : chronic) {
            String key = key(null, h.getTitle());
            List<Occurrence> o = occ.remove(key);
            String[] l = label.remove(key);
            out.add(lane(key, l == null ? null : l[0], h.getTitle(), "CONDITION", h.getOnsetDate(), o == null ? List.of() : o,
                    h.getStatus() == HistoryEntry.Status.ACTIVE));
        }
        occ.forEach((key, o) -> out.add(lane(key, label.get(key)[0], label.get(key)[1], "VISIT", null, o, false)));
        out.sort(Comparator.comparing((Lane x) -> !x.active()).thenComparing(x -> x.last() == null ? Instant.EPOCH : x.last(), Comparator.reverseOrder()));
        return out;
    }

    private static Lane lane(String key, String code, String description, String source, LocalDate onset, List<Occurrence> o, boolean active) {
        Instant first = o.isEmpty() ? null : o.getFirst().at(), last = o.isEmpty() ? null : o.getLast().at();
        return new Lane(key, code, description, source, onset, first, last, o.size(), active, o);
    }

    static String key(String code, String description) {
        if (code != null && !code.isBlank()) return "icd:" + code.strip().toUpperCase(Locale.ROOT);
        return "text:" + (description == null ? "" : description.strip().toLowerCase(Locale.ROOT).replaceAll("\\s+", " "));
    }
}
