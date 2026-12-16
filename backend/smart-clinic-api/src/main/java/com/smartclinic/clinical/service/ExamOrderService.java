package com.smartclinic.clinical.service;

import com.smartclinic.audit.AuditOutcome;
import com.smartclinic.audit.AuditService;
import com.smartclinic.authorization.TenantContext;
import com.smartclinic.clinical.domain.ExamOrder;
import com.smartclinic.clinical.repo.ExamOrderRepository;
import com.smartclinic.common.error.BusinessException;
import com.smartclinic.common.error.ErrorCode;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.util.List;
import java.util.Map;

@Service
public class ExamOrderService {
    public record OrderInput(ExamOrder.Category category, String testName, ExamOrder.Priority priority,
                             String clinicalIndication, String instructions) {}

    private final ExamOrderRepository orders;
    private final VisitService visits;
    private final ClinicalAccess access;
    private final AuditService audit;
    private final com.smartclinic.notifications.NotificationService notifications;
    private final com.smartclinic.patients.repo.PatientClinicLinkRepository links;
    private final com.smartclinic.clinical.labs.CriticalResultService critical;

    public ExamOrderService(ExamOrderRepository orders, VisitService visits, ClinicalAccess access, AuditService audit,
                            com.smartclinic.notifications.NotificationService notifications,
                            com.smartclinic.patients.repo.PatientClinicLinkRepository links,
                            com.smartclinic.clinical.labs.CriticalResultService critical) {
        this.critical = critical;
        this.notifications = notifications;
        this.links = links;
        this.orders = orders;
        this.visits = visits;
        this.access = access;
        this.audit = audit;
    }

    /** Orders hang off a visit (draft or finalized): every investigation has a clinical context. */
    public ExamOrder place(TenantContext ctx, String visitId, OrderInput in) {
        return place(ctx, visitId, in, null);
    }

    /** aiSuggestionId != null: the doctor accepted an AI suggestion; the order is marked as such. */
    public ExamOrder place(TenantContext ctx, String visitId, OrderInput in, String aiSuggestionId) {
        var v = visits.require(ctx, visitId);
        var o = new ExamOrder();
        o.setOrganizationId(ctx.organizationId());
        o.setClinicId(ctx.clinicId());
        o.setPatientId(v.getPatientId());
        o.setVisitId(v.getId());
        o.setCategory(in.category());
        o.setTestName(in.testName().trim());
        o.setPriority(in.priority() == null ? ExamOrder.Priority.ROUTINE : in.priority());
        o.setClinicalIndication(trimToNull(in.clinicalIndication()));
        o.setInstructions(trimToNull(in.instructions()));
        o.setOrderedBy(ctx.userId());
        o.setOrderedByName(access.displayName(ctx.userId()));
        o.setOrderedAt(Instant.now());
        if (aiSuggestionId != null) {
            o.setOrigin(ExamOrder.Origin.AI_SUGGESTED_ACCEPTED);
            o.setAiSuggestionId(aiSuggestionId);
        }
        o = orders.save(o);
        audit.record("EXAM_ORDERED", "ExamOrder", o.getId(), AuditOutcome.SUCCESS,
                Map.of("visitId", visitId, "category", in.category().name(), "priority", o.getPriority().name()));
        return o;
    }

    public List<ExamOrder> forPatient(TenantContext ctx, String patientId) {
        access.requirePatient(ctx, patientId);
        return orders.findByClinicIdAndPatientIdOrderByOrderedAtDesc(ctx.clinicId(), patientId);
    }

    public List<ExamOrder> forVisit(TenantContext ctx, String visitId) {
        visits.require(ctx, visitId);
        return orders.findByClinicIdAndVisitIdOrderByOrderedAtAsc(ctx.clinicId(), visitId);
    }

    public record WorklistRow(ExamOrder order, String patientName, String medicalRecordNumber) {}

    /** Lab/imaging worklist of the clinic: open orders (oldest first, urgent first) or results of the last 30 days. */
    public List<WorklistRow> worklist(TenantContext ctx, boolean resulted) {
        List<ExamOrder> list = resulted
                ? orders.findTop200ByClinicIdAndStatusAndResultedAtAfterOrderByResultedAtDesc(ctx.clinicId(), ExamOrder.Status.RESULTED, Instant.now().minus(java.time.Duration.ofDays(30)))
                : orders.findTop200ByClinicIdAndStatusOrderByOrderedAtAsc(ctx.clinicId(), ExamOrder.Status.ORDERED).stream()
                    .sorted(java.util.Comparator.comparing((ExamOrder o) -> o.getPriority() != ExamOrder.Priority.URGENT)).toList();
        java.util.Map<String, String[]> names = new java.util.HashMap<>();
        return list.stream().map(o -> {
            String[] n = names.computeIfAbsent(o.getPatientId(), id -> links.findByClinicIdAndPatientId(ctx.clinicId(), id)
                    .map(l -> new String[]{l.getDemographics().getFullName(), l.getMedicalRecordNumber()}).orElse(new String[]{null, null}));
            return new WorklistRow(o, n[0], n[1]);
        }).toList();
    }

    public ExamOrder recordResult(TenantContext ctx, String orderId, String summary, Boolean abnormal) {
        return recordResult(ctx, orderId, summary, abnormal, List.of());
    }

    public ExamOrder recordResult(TenantContext ctx, String orderId, String summary, Boolean abnormal, List<ExamOrder.ResultValue> values) {
        var o = requireOpen(ctx, orderId);
        List<ExamOrder.ResultValue> clean = LabValues.clean(values);
        String text = summary == null ? "" : summary.trim();
        if (text.isEmpty()) text = LabValues.summary(clean);
        if (text.isEmpty()) throw new BusinessException(ErrorCode.VALIDATION_FAILED, "Enter the result or at least one value.");
        if (abnormal == null && !clean.isEmpty()) abnormal = clean.stream().anyMatch(v -> v.getFlag() == ExamOrder.ResultValue.Flag.LOW || v.getFlag() == ExamOrder.ResultValue.Flag.HIGH);
        o.setStatus(ExamOrder.Status.RESULTED);
        o.setResultSummary(text.length() > 5000 ? text.substring(0, 5000) : text);
        o.setResultValues(new java.util.ArrayList<>(clean));
        o.setResultAbnormal(abnormal);
        o.setResultedBy(ctx.userId());
        o.setResultedByName(access.displayName(ctx.userId()));
        o.setResultedAt(Instant.now());
        o = orders.save(o);
        audit.record("EXAM_RESULTED", "ExamOrder", orderId, AuditOutcome.SUCCESS, Map.of());
        o = critical.check(ctx, o);
        if (!ctx.userId().equals(o.getOrderedBy())) {
            // Tell the ordering doctor a result arrived. In-app only shows names; the email is generic.
            String patientName = links.findByClinicIdAndPatientId(ctx.clinicId(), o.getPatientId())
                    .map(l -> l.getDemographics().getFullName()).orElse("");
            notifications.notify(o.getOrderedBy(), com.smartclinic.notifications.NotificationType.EXAM_RESULT_RECORDED,
                    ctx.organizationId(), ctx.clinicId(),
                    Map.of("patient", patientName, "test", o.getTestName(), "abnormal", String.valueOf(Boolean.TRUE.equals(abnormal))),
                    "/patients/" + o.getPatientId() + "/visits/" + o.getVisitId());
        }
        return o;
    }

    public ExamOrder cancel(TenantContext ctx, String orderId, String reason) {
        var o = requireOpen(ctx, orderId);
        o.setStatus(ExamOrder.Status.CANCELLED);
        o.setCancelReason(reason.trim());
        o.setCancelledAt(Instant.now());
        o = orders.save(o);
        audit.record("EXAM_CANCELLED", "ExamOrder", orderId, AuditOutcome.SUCCESS, Map.of());
        return o;
    }

    private ExamOrder requireOpen(TenantContext ctx, String orderId) {
        var o = orders.findByIdAndClinicId(orderId, ctx.clinicId())
                .orElseThrow(() -> new BusinessException(ErrorCode.ORDER_NOT_FOUND, "Order not found."));
        access.requirePatient(ctx, o.getPatientId());
        if (o.getStatus() != ExamOrder.Status.ORDERED) {
            throw new BusinessException(ErrorCode.ORDER_NOT_OPEN, "This order is already " + o.getStatus().name().toLowerCase() + ".");
        }
        return o;
    }

    private static String trimToNull(String s) { return s == null || s.isBlank() ? null : s.trim(); }
}
