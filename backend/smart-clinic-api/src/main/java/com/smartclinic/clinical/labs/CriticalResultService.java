package com.smartclinic.clinical.labs;

import com.smartclinic.audit.AuditOutcome;
import com.smartclinic.audit.AuditService;
import com.smartclinic.authorization.TenantContext;
import com.smartclinic.clinical.domain.ExamOrder;
import com.smartclinic.clinical.service.ClinicalAccess;
import com.smartclinic.common.error.BusinessException;
import com.smartclinic.common.error.ErrorCode;
import com.smartclinic.notifications.NotificationService;
import com.smartclinic.notifications.NotificationType;
import com.smartclinic.patients.repo.PatientClinicLinkRepository;
import com.smartclinic.tasks.StaffTask;
import com.smartclinic.tasks.StaffTaskService;
import org.springframework.data.domain.Sort;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;

/**
 * Checks every recorded result against the clinic's critical limits. A critical result is flagged on the order,
 * the ordering doctor is notified and gets an urgent task, and it stays on the "critical results" list until a
 * doctor records what was done.
 */
@Service
public class CriticalResultService {
    public record LimitsInput(List<CriticalLimits.Limit> limits) {}
    public record CriticalRow(ExamOrder order, String patientName) {}

    private final MongoTemplate mongo;
    private final StaffTaskService tasks;
    private final NotificationService notifications;
    private final PatientClinicLinkRepository links;
    private final ClinicalAccess access;
    private final AuditService audit;
    private final org.springframework.context.ApplicationEventPublisher events;

    public CriticalResultService(MongoTemplate mongo, StaffTaskService tasks, NotificationService notifications,
                                 PatientClinicLinkRepository links, ClinicalAccess access, AuditService audit,
                                 org.springframework.context.ApplicationEventPublisher events) {
        this.events = events;
        this.mongo = mongo;
        this.tasks = tasks;
        this.notifications = notifications;
        this.links = links;
        this.access = access;
        this.audit = audit;
    }

    public CriticalLimits limits(TenantContext ctx) { return limits(ctx.organizationId(), ctx.clinicId()); }

    CriticalLimits limits(String organizationId, String clinicId) {
        CriticalLimits l = mongo.findOne(new Query(Criteria.where("clinicId").is(clinicId)), CriticalLimits.class);
        if (l != null) return l;
        l = starter();
        l.setClinicId(clinicId);
        l.setOrganizationId(organizationId);
        return l;
    }

    public CriticalLimits save(TenantContext ctx, LimitsInput in) {
        if (in == null || in.limits() == null || in.limits().size() > 100) throw invalid("Add up to 100 critical limits.");
        for (var x : in.limits()) {
            List<String> names = x.getNames() == null ? List.of() : x.getNames().stream().filter(Objects::nonNull).map(String::strip)
                    .filter(s -> !s.isEmpty() && s.length() <= 60).distinct().limit(10).toList();
            if (names.isEmpty()) throw invalid("Give each critical limit the test name.");
            if (x.getBelow() == null && x.getAbove() == null) throw invalid("Enter a low limit, a high limit or both.");
            if (x.getBelow() != null && x.getAbove() != null && x.getBelow() >= x.getAbove()) throw invalid("The low limit must be below the high limit.");
            x.setNames(new ArrayList<>(names));
            x.setUnit(x.getUnit() == null || x.getUnit().isBlank() ? null : x.getUnit().strip());
        }
        CriticalLimits l = limits(ctx);
        l.setLimits(new ArrayList<>(in.limits()));
        l.setStarter(false);
        l = mongo.save(l);
        audit.record("CRITICAL_LIMITS_SAVED", "Clinic", ctx.clinicId(), AuditOutcome.SUCCESS, Map.of());
        return l;
    }

    /** Called right after a result is saved. Returns the order (updated if critical). */
    public ExamOrder check(TenantContext ctx, ExamOrder o) {
        List<String> hits = evaluate(limits(ctx).getLimits(), o.getResultValues());
        if (hits.isEmpty()) return o;
        o.setCritical(true);
        o.setCriticalValues(hits);
        o = mongo.save(o);
        String patient = links.findByClinicIdAndPatientId(ctx.clinicId(), o.getPatientId()).map(x -> x.getDemographics().getFullName()).orElse("");
        audit.record("CRITICAL_RESULT", "ExamOrder", o.getId(), AuditOutcome.SUCCESS, Map.of("values", String.join("; ", hits)));
        events.publishEvent(new com.smartclinic.integrations.WebhookEvent("lab.critical_result", ctx.organizationId(), ctx.clinicId(),
                Map.of("orderId", o.getId(), "patientId", o.getPatientId())));
        StaffTask t = tasks.system(ctx.organizationId(), ctx.clinicId(), StaffTask.Source.LAB_RESULT,
                "Critical result: " + o.getTestName(), String.join("\n", hits), o.getPatientId(), patient, Instant.now(), StaffTask.Priority.HIGH, null, null);
        if (o.getOrderedBy() != null) {
            t.setAssigneeId(o.getOrderedBy());
            t.setAssigneeName(o.getOrderedByName());
            mongo.save(t);
            notifications.notify(o.getOrderedBy(), NotificationType.CRITICAL_RESULT, ctx.organizationId(), ctx.clinicId(),
                    Map.of("patient", patient, "test", o.getTestName()), "/lab?critical=1");
        }
        return o;
    }

    static List<String> evaluate(List<CriticalLimits.Limit> limits, List<ExamOrder.ResultValue> values) {
        List<String> hits = new ArrayList<>();
        if (values == null) return hits;
        for (var v : values) {
            Double x = number(v.getValue());
            if (x == null) continue;
            String name = norm(v.getName());
            for (var l : limits) {
                if (l.getNames().stream().map(CriticalResultService::norm).noneMatch(name::equals)) continue;
                if (l.getUnit() != null && !norm(l.getUnit()).equals(norm(v.getUnit()))) continue;
                if (l.getBelow() != null && x < l.getBelow() || l.getAbove() != null && x > l.getAbove()) {
                    hits.add(v.getName() + " " + v.getValue() + (v.getUnit() == null ? "" : " " + v.getUnit())
                            + " (critical " + (l.getBelow() != null && x < l.getBelow() ? "< " + trim(l.getBelow()) : "> " + trim(l.getAbove())) + ")");
                    break;
                }
            }
        }
        return hits;
    }

    public List<CriticalRow> open(TenantContext ctx, boolean includeDone) {
        Criteria c = Criteria.where("clinicId").is(ctx.clinicId()).and("critical").is(true);
        if (!includeDone) c = c.and("criticalAcknowledgedAt").isNull();
        List<ExamOrder> orders = mongo.find(new Query(c).with(Sort.by(Sort.Direction.DESC, "resultedAt")).limit(200), ExamOrder.class);
        var ids = new HashSet<String>();
        orders.forEach(o -> ids.add(o.getPatientId()));
        Map<String, String> names = new java.util.HashMap<>();
        for (String id : ids) links.findByClinicIdAndPatientId(ctx.clinicId(), id).ifPresent(l -> names.put(id, l.getDemographics().getFullName()));
        return orders.stream().map(o -> new CriticalRow(o, names.get(o.getPatientId()))).toList();
    }

    public ExamOrder acknowledge(TenantContext ctx, String orderId, String action) {
        ExamOrder o = mongo.findOne(new Query(Criteria.where("_id").is(orderId).and("clinicId").is(ctx.clinicId())), ExamOrder.class);
        if (o == null || !Boolean.TRUE.equals(o.getCritical())) throw new BusinessException(ErrorCode.RECORD_NOT_FOUND, "This critical result was not found.");
        if (action == null || action.isBlank()) throw invalid("Write what was done (e.g. patient called, sent to emergency).");
        o.setCriticalAcknowledgedAt(Instant.now());
        o.setCriticalAcknowledgedBy(ctx.userId());
        o.setCriticalAcknowledgedByName(access.displayName(ctx.userId()));
        o.setCriticalAction(action.strip().length() > 500 ? action.strip().substring(0, 500) : action.strip());
        o = mongo.save(o);
        audit.record("CRITICAL_RESULT_ACKNOWLEDGED", "ExamOrder", orderId, AuditOutcome.SUCCESS, Map.of());
        return o;
    }

    /**
     * Commonly used adult starting values. Every lab sets its own; the clinic is asked to check them before relying
     * on the list (the screen shows this until they save it).
     */
    static CriticalLimits starter() {
        var l = new CriticalLimits();
        l.setLimits(new ArrayList<>(List.of(
                new CriticalLimits.Limit(List.of("Potassium", "K", "K+", "البوتاسيوم"), "mmol/L", 2.8, 6.2),
                new CriticalLimits.Limit(List.of("Sodium", "Na", "Na+", "الصوديوم"), "mmol/L", 120.0, 160.0),
                new CriticalLimits.Limit(List.of("Glucose", "Blood glucose", "FBS", "RBS", "السكر"), "mg/dL", 40.0, 450.0),
                new CriticalLimits.Limit(List.of("Glucose", "Blood glucose", "FBS", "RBS", "السكر"), "mmol/L", 2.2, 25.0),
                new CriticalLimits.Limit(List.of("Hemoglobin", "Haemoglobin", "Hb", "HGB", "الهيموجلوبين"), "g/dL", 7.0, null),
                new CriticalLimits.Limit(List.of("Platelets", "PLT", "الصفائح"), null, 20.0, 1000.0),
                new CriticalLimits.Limit(List.of("WBC", "White cells", "TLC", "كرات الدم البيضاء"), null, 2.0, 30.0),
                new CriticalLimits.Limit(List.of("INR"), null, null, 5.0),
                new CriticalLimits.Limit(List.of("Calcium", "Ca", "الكالسيوم"), "mg/dL", 6.0, 13.0))));
        return l;
    }

    static String norm(String s) {
        return s == null ? "" : s.toLowerCase(Locale.ROOT).replaceAll("[\\s()\\-_.µμ]", "").replace("+", "plus");
    }

    static Double number(String s) {
        if (s == null) return null;
        StringBuilder b = new StringBuilder();
        for (char c : s.strip().toCharArray()) {
            if (c >= '٠' && c <= '٩') b.append((char) ('0' + (c - '٠')));
            else if (c == '٫' || c == ',') b.append('.');
            else b.append(c);
        }
        try {
            return Double.parseDouble(b.toString().replaceAll("^[<>≤≥=\\s]+", ""));
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private static String trim(Double d) { return d == Math.rint(d) ? String.valueOf(d.longValue()) : String.valueOf(d); }

    private static BusinessException invalid(String m) { return new BusinessException(ErrorCode.VALIDATION_FAILED, m); }
}
