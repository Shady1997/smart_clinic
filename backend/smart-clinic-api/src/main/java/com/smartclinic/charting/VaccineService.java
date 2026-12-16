package com.smartclinic.charting;

import com.smartclinic.audit.AuditOutcome;
import com.smartclinic.audit.AuditService;
import com.smartclinic.authorization.TenantContext;
import com.smartclinic.clinical.service.ClinicalAccess;
import com.smartclinic.common.error.BusinessException;
import com.smartclinic.common.error.ErrorCode;
import com.smartclinic.inventory.InventoryService;
import org.springframework.data.domain.Sort;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

@Service
public class VaccineService {
    public record RecordInput(String code, String name, Integer doseNumber, Vaccination.Status status, LocalDate givenOn, String lotNumber,
                              LocalDate lotExpiry, Vaccination.Site site, String note, String stockItemId) {}
    public enum DueState { DONE, OVERDUE, DUE, UPCOMING, DECLINED }
    public record DueDose(String code, String name, int doseNumber, int ageDays, LocalDate dueOn, DueState state, String vaccinationId) {}
    public record Card(LocalDate dateOfBirth, boolean exampleSchedule, List<DueDose> schedule, List<Vaccination> records) {}

    /** A dose counts as overdue this many days after its due date. */
    static final int GRACE_DAYS = 28;
    /** Shown as "due" from this many days before. */
    static final int DUE_SOON_DAYS = 14;

    private final MongoTemplate mongo;
    private final PatientFacts facts;
    private final ClinicalAccess access;
    private final InventoryService inventory;
    private final AuditService audit;

    public VaccineService(MongoTemplate mongo, PatientFacts facts, ClinicalAccess access, InventoryService inventory, AuditService audit) {
        this.mongo = mongo;
        this.facts = facts;
        this.access = access;
        this.inventory = inventory;
        this.audit = audit;
    }

    public VaccineSchedule schedule(TenantContext ctx) {
        VaccineSchedule s = mongo.findOne(new Query(Criteria.where("clinicId").is(ctx.clinicId())), VaccineSchedule.class);
        if (s != null) return s;
        s = starter();
        s.setClinicId(ctx.clinicId());
        s.setOrganizationId(ctx.organizationId());
        return s;
    }

    public VaccineSchedule saveSchedule(TenantContext ctx, String name, List<VaccineSchedule.Dose> doses) {
        if (doses == null || doses.isEmpty() || doses.size() > 80) throw invalid("Add between 1 and 80 doses.");
        Set<String> seen = new HashSet<>();
        for (var d : doses) {
            d.setCode(code(d.getCode()));
            if (d.getName() == null || d.getName().isBlank() || d.getName().length() > 80) throw invalid("Give each vaccine a name (up to 80 characters).");
            d.setName(d.getName().strip());
            if (d.getDoseNumber() < 1 || d.getDoseNumber() > 10) throw invalid("Dose numbers go from 1 to 10.");
            if (d.getAgeDays() < 0 || d.getAgeDays() > 365 * 100) throw invalid("Enter the age in days (0 or more).");
            if (!seen.add(d.getCode() + "#" + d.getDoseNumber())) throw invalid("Each vaccine dose can appear only once.");
        }
        VaccineSchedule s = schedule(ctx);
        s.setName(name == null || name.isBlank() ? s.getName() : name.strip().substring(0, Math.min(80, name.strip().length())));
        s.setDoses(new ArrayList<>(doses.stream().sorted((a, b) -> Integer.compare(a.getAgeDays(), b.getAgeDays())).toList()));
        s.setExample(false);
        s = mongo.save(s);
        audit.record("VACCINE_SCHEDULE_SAVED", "Clinic", ctx.clinicId(), AuditOutcome.SUCCESS, Map.of());
        return s;
    }

    public Card card(TenantContext ctx, String patientId) {
        var f = facts.of(ctx, patientId);
        VaccineSchedule s = schedule(ctx);
        List<Vaccination> records = mongo.find(new Query(Criteria.where("clinicId").is(ctx.clinicId()).and("patientId").is(patientId)
                .and("enteredInError").ne(true)).with(Sort.by(Sort.Direction.DESC, "givenOn")), Vaccination.class);
        return new Card(f.dateOfBirth(), s.isExample(), due(s, records, f.dateOfBirth(), f.today()), records);
    }

    static List<DueDose> due(VaccineSchedule s, List<Vaccination> records, LocalDate dob, LocalDate today) {
        List<DueDose> out = new ArrayList<>();
        for (var d : s.getDoses()) {
            Vaccination match = records.stream().filter(r -> r.getCode().equals(d.getCode()) && r.getDoseNumber() == d.getDoseNumber())
                    .findFirst().orElse(null);
            LocalDate dueOn = dob == null ? null : dob.plusDays(d.getAgeDays());
            DueState st;
            if (match != null) st = match.getStatus() == Vaccination.Status.GIVEN || match.getStatus() == Vaccination.Status.GIVEN_ELSEWHERE ? DueState.DONE : DueState.DECLINED;
            else if (dueOn == null) st = DueState.UPCOMING;
            else if (dueOn.plusDays(GRACE_DAYS).isBefore(today)) st = DueState.OVERDUE;
            else if (!dueOn.isAfter(today.plusDays(DUE_SOON_DAYS))) st = DueState.DUE;
            else st = DueState.UPCOMING;
            out.add(new DueDose(d.getCode(), d.getName(), d.getDoseNumber(), d.getAgeDays(), dueOn, st, match == null ? null : match.getId()));
        }
        return out;
    }

    public Vaccination record(TenantContext ctx, String patientId, RecordInput in) {
        var f = facts.of(ctx, patientId);
        if (in == null) throw invalid("Choose the vaccine.");
        String code = code(in.code());
        if (in.name() == null || in.name().isBlank()) throw invalid("Give each vaccine a name (up to 80 characters).");
        int dose = in.doseNumber() == null ? 1 : in.doseNumber();
        if (dose < 1 || dose > 10) throw invalid("Dose numbers go from 1 to 10.");
        Vaccination.Status status = in.status() == null ? Vaccination.Status.GIVEN : in.status();
        if (in.givenOn() == null) throw invalid("Enter the date.");
        if (in.givenOn().isAfter(f.today())) throw invalid("The date can't be in the future.");
        if (status == Vaccination.Status.GIVEN && in.lotExpiry() != null && in.lotExpiry().isBefore(in.givenOn())) {
            throw invalid("This batch had expired on that date. Check the batch before giving it.");
        }
        boolean exists = mongo.exists(new Query(Criteria.where("clinicId").is(ctx.clinicId()).and("patientId").is(patientId).and("code").is(code)
                .and("doseNumber").is(dose).and("enteredInError").ne(true)), Vaccination.class);
        if (exists) throw invalid("This dose is already recorded.");

        var v = new Vaccination();
        v.setOrganizationId(ctx.organizationId());
        v.setClinicId(ctx.clinicId());
        v.setPatientId(patientId);
        v.setCode(code);
        v.setName(in.name().strip().substring(0, Math.min(80, in.name().strip().length())));
        v.setDoseNumber(dose);
        v.setStatus(status);
        v.setGivenOn(in.givenOn());
        v.setLotNumber(clip(in.lotNumber(), 40));
        v.setLotExpiry(in.lotExpiry());
        v.setSite(in.site());
        v.setNote(clip(in.note(), 300));
        v.setByName(access.displayName(ctx.userId()));
        if (status == Vaccination.Status.GIVEN && in.stockItemId() != null && !in.stockItemId().isBlank()) {
            // Takes one unit out of the clinic's stock (earliest expiry first); fails before saving if there is none.
            inventory.dispense(ctx, in.stockItemId(), new InventoryService.ChangeInput(1, "Vaccination: " + v.getName() + " dose " + dose, patientId));
            v.setStockItemId(in.stockItemId());
        }
        v = mongo.save(v);
        audit.record("VACCINATION_RECORDED", "Patient", patientId, AuditOutcome.SUCCESS, Map.of("code", code, "dose", String.valueOf(dose)));
        return v;
    }

    public void remove(TenantContext ctx, String patientId, String id) {
        access.requirePatient(ctx, patientId);
        var v = mongo.findOne(new Query(Criteria.where("_id").is(id).and("clinicId").is(ctx.clinicId()).and("patientId").is(patientId)), Vaccination.class);
        if (v == null) throw new BusinessException(ErrorCode.RECORD_NOT_FOUND, "This vaccination was not found.");
        v.setEnteredInError(true);
        mongo.save(v);
        audit.record("VACCINATION_REMOVED", "Patient", patientId, AuditOutcome.SUCCESS, Map.of("id", id));
    }

    /** For the patient portal: the person's own records at one clinic. */
    public List<Vaccination> forPatientAtClinic(String clinicId, String patientId) {
        return mongo.find(new Query(Criteria.where("clinicId").is(clinicId).and("patientId").is(patientId).and("enteredInError").ne(true)
                .and("status").in(Vaccination.Status.GIVEN, Vaccination.Status.GIVEN_ELSEWHERE)).with(Sort.by(Sort.Direction.DESC, "givenOn")), Vaccination.class);
    }

    /**
     * A starting point only: a common WHO-style infant schedule. The clinic must check it against its national
     * schedule (e.g. Egypt's Ministry of Health and Population) and save its own; the screen says so until then.
     */
    static VaccineSchedule starter() {
        var s = new VaccineSchedule();
        s.setName("Example infant schedule");
        s.setDoses(new ArrayList<>(List.of(
                new VaccineSchedule.Dose("HEPB", "Hepatitis B (birth dose)", 1, 0),
                new VaccineSchedule.Dose("BCG", "BCG", 1, 0),
                new VaccineSchedule.Dose("OPV", "Oral polio (OPV)", 1, 0),
                new VaccineSchedule.Dose("PENTA", "Pentavalent (DTP-HepB-Hib)", 1, 60),
                new VaccineSchedule.Dose("OPV", "Oral polio (OPV)", 2, 60),
                new VaccineSchedule.Dose("PCV", "Pneumococcal (PCV)", 1, 60),
                new VaccineSchedule.Dose("ROTA", "Rotavirus", 1, 60),
                new VaccineSchedule.Dose("PENTA", "Pentavalent (DTP-HepB-Hib)", 2, 120),
                new VaccineSchedule.Dose("OPV", "Oral polio (OPV)", 3, 120),
                new VaccineSchedule.Dose("IPV", "Inactivated polio (IPV)", 1, 120),
                new VaccineSchedule.Dose("PCV", "Pneumococcal (PCV)", 2, 120),
                new VaccineSchedule.Dose("ROTA", "Rotavirus", 2, 120),
                new VaccineSchedule.Dose("PENTA", "Pentavalent (DTP-HepB-Hib)", 3, 180),
                new VaccineSchedule.Dose("OPV", "Oral polio (OPV)", 4, 180),
                new VaccineSchedule.Dose("PCV", "Pneumococcal (PCV)", 3, 270),
                new VaccineSchedule.Dose("MMR", "Measles, mumps, rubella (MMR)", 1, 365),
                new VaccineSchedule.Dose("MMR", "Measles, mumps, rubella (MMR)", 2, 548),
                new VaccineSchedule.Dose("DTP", "DTP booster", 1, 548),
                new VaccineSchedule.Dose("OPV", "Oral polio (OPV) booster", 5, 548))));
        return s;
    }

    private static String code(String c) {
        String s = c == null ? "" : c.strip().toUpperCase(Locale.ROOT);
        if (!s.matches("[A-Z0-9_-]{2,20}")) throw invalid("Use a short vaccine code with letters and numbers, e.g. MMR.");
        return s;
    }

    private static String clip(String s, int max) {
        if (s == null || s.isBlank()) return null;
        s = s.strip();
        return s.length() > max ? s.substring(0, max) : s;
    }

    private static BusinessException invalid(String m) { return new BusinessException(ErrorCode.VALIDATION_FAILED, m); }
}
