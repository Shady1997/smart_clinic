package com.smartclinic.charting;

import com.smartclinic.audit.AuditOutcome;
import com.smartclinic.audit.AuditService;
import com.smartclinic.authorization.TenantContext;
import com.smartclinic.charting.GrowthReference.Indicator;
import com.smartclinic.charting.GrowthReference.Sex;
import com.smartclinic.clinical.domain.MedicalVisit;
import com.smartclinic.clinical.service.ClinicalAccess;
import com.smartclinic.common.error.BusinessException;
import com.smartclinic.common.error.ErrorCode;
import com.smartclinic.patients.domain.Gender;
import org.springframework.data.domain.Sort;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Service
public class GrowthService {
    public record MeasurementInput(LocalDate measuredOn, Double weightKg, Double heightCm, Double headCm, String note) {}
    public record Point(String id, String source, LocalDate date, double ageMonths, Double weightKg, Double heightCm, Double headCm,
                        Double bmi, Map<Indicator, Double> z, Map<Indicator, Double> percentile) {}
    public record CurvePoint(double month, double p3, double p15, double p50, double p85, double p97) {}
    public record GrowthView(LocalDate dateOfBirth, Gender gender, boolean officialTables, boolean canChart,
                             List<Point> points, Map<Indicator, List<CurvePoint>> curves) {}

    static final double[] CURVE_Z = {-1.881, -1.036, 0, 1.036, 1.881}; // 3rd, 15th, 50th, 85th, 97th percentile

    private final MongoTemplate mongo;
    private final PatientFacts facts;
    private final GrowthReference ref;
    private final ClinicalAccess access;
    private final AuditService audit;

    public GrowthService(MongoTemplate mongo, PatientFacts facts, GrowthReference ref, ClinicalAccess access, AuditService audit) {
        this.mongo = mongo;
        this.facts = facts;
        this.ref = ref;
        this.access = access;
        this.audit = audit;
    }

    public GrowthView view(TenantContext ctx, String patientId) {
        var f = facts.of(ctx, patientId);
        Sex sex = f.gender() == Gender.MALE ? Sex.BOYS : f.gender() == Gender.FEMALE ? Sex.GIRLS : null;
        boolean canChart = sex != null && f.dateOfBirth() != null;
        List<Point> points = new ArrayList<>();
        for (GrowthMeasurement m : mongo.find(new Query(Criteria.where("clinicId").is(ctx.clinicId()).and("patientId").is(patientId)
                .and("enteredInError").ne(true)).with(Sort.by("measuredOn")), GrowthMeasurement.class)) {
            points.add(point(m.getId(), "ENTRY", m.getMeasuredOn(), m.getWeightKg(), m.getHeightCm(), m.getHeadCm(), f.dateOfBirth(), sex));
        }
        ZoneId zone = ZoneId.of("Africa/Cairo");
        for (MedicalVisit v : mongo.find(new Query(Criteria.where("clinicId").is(ctx.clinicId()).and("patientId").is(patientId)
                .and("content.vitals.weightKg").ne(null)).with(Sort.by("visitDate")).limit(500), MedicalVisit.class)) {
            var vs = v.getContent().getVitals();
            if (v.getVisitDate() == null) continue;
            points.add(point(v.getId(), "VISIT", v.getVisitDate().atZone(zone).toLocalDate(),
                    vs.getWeightKg() == null ? null : vs.getWeightKg().doubleValue(), vs.getHeightCm() == null ? null : vs.getHeightCm().doubleValue(),
                    null, f.dateOfBirth(), sex));
        }
        points.sort(Comparator.comparing(Point::date));
        Map<Indicator, List<CurvePoint>> curves = new EnumMap<>(Indicator.class);
        if (canChart) for (Indicator ind : Indicator.values()) curves.put(ind, curve(ind, sex));
        return new GrowthView(f.dateOfBirth(), f.gender(), ref.official(), canChart, points, curves);
    }

    public GrowthMeasurement add(TenantContext ctx, String patientId, MeasurementInput in) {
        var f = facts.of(ctx, patientId);
        if (in == null || in.measuredOn() == null) throw invalid("Enter the date of the measurement.");
        if (in.measuredOn().isAfter(f.today())) throw invalid("The date can't be in the future.");
        if (f.dateOfBirth() != null && in.measuredOn().isBefore(f.dateOfBirth())) throw invalid("The date is before the date of birth.");
        if (in.weightKg() == null && in.heightCm() == null && in.headCm() == null) throw invalid("Enter at least one measurement.");
        range(in.weightKg(), 0.3, 250, "Weight must be between 0.3 and 250 kg.");
        range(in.heightCm(), 20, 230, "Length or height must be between 20 and 230 cm.");
        range(in.headCm(), 20, 70, "Head circumference must be between 20 and 70 cm.");
        var m = new GrowthMeasurement();
        m.setOrganizationId(ctx.organizationId());
        m.setClinicId(ctx.clinicId());
        m.setPatientId(patientId);
        m.setMeasuredOn(in.measuredOn());
        m.setWeightKg(in.weightKg());
        m.setHeightCm(in.heightCm());
        m.setHeadCm(in.headCm());
        m.setNote(in.note() == null || in.note().isBlank() ? null : in.note().strip().substring(0, Math.min(200, in.note().strip().length())));
        m.setByName(access.displayName(ctx.userId()));
        m = mongo.save(m);
        audit.record("GROWTH_MEASURED", "Patient", patientId, AuditOutcome.SUCCESS, Map.of());
        return m;
    }

    public void remove(TenantContext ctx, String patientId, String id) {
        access.requirePatient(ctx, patientId);
        var m = mongo.findOne(new Query(Criteria.where("_id").is(id).and("clinicId").is(ctx.clinicId()).and("patientId").is(patientId)), GrowthMeasurement.class);
        if (m == null) throw new BusinessException(ErrorCode.RECORD_NOT_FOUND, "This measurement was not found.");
        m.setEnteredInError(true);
        mongo.save(m);
        audit.record("GROWTH_MEASUREMENT_REMOVED", "Patient", patientId, AuditOutcome.SUCCESS, Map.of("id", id));
    }

    Point point(String id, String source, LocalDate date, Double w, Double h, Double head, LocalDate dob, Sex sex) {
        double age = dob == null ? -1 : ChronoUnit.DAYS.between(dob, date) / GrowthReference.DAYS_PER_MONTH;
        age = Math.round(age * 10) / 10.0;
        Double bmi = w != null && h != null && h > 0 ? Math.round(w / Math.pow(h / 100, 2) * 10) / 10.0 : null;
        Map<Indicator, Double> z = new LinkedHashMap<>(), pct = new LinkedHashMap<>();
        if (sex != null && dob != null && ref.covers(age)) {
            put(z, pct, Indicator.WFA, ref.zScore(Indicator.WFA, sex, age, w == null ? 0 : w));
            put(z, pct, Indicator.LHFA, ref.zScore(Indicator.LHFA, sex, age, h == null ? 0 : h));
            put(z, pct, Indicator.HCFA, ref.zScore(Indicator.HCFA, sex, age, head == null ? 0 : head));
        }
        return new Point(id, source, date, age, w, h, head, bmi, z, pct);
    }

    private static void put(Map<Indicator, Double> z, Map<Indicator, Double> pct, Indicator ind, Double value) {
        if (value == null) return;
        z.put(ind, value);
        pct.put(ind, GrowthReference.percentile(value));
    }

    private List<CurvePoint> curve(Indicator ind, Sex sex) {
        List<CurvePoint> out = new ArrayList<>();
        for (int mo = 0; mo <= GrowthReference.MAX_MONTH; mo++) {
            double[] v = new double[5];
            for (int i = 0; i < 5; i++) v[i] = ref.valueAt(ind, sex, mo, CURVE_Z[i]);
            out.add(new CurvePoint(mo, v[0], v[1], v[2], v[3], v[4]));
        }
        return out;
    }

    private static void range(Double v, double lo, double hi, String msg) {
        if (v != null && (v < lo || v > hi)) throw invalid(msg);
    }

    private static BusinessException invalid(String m) { return new BusinessException(ErrorCode.VALIDATION_FAILED, m); }
}
