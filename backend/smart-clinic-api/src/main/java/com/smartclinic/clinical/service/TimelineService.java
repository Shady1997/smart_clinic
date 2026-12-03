package com.smartclinic.clinical.service;

import com.smartclinic.authorization.TenantContext;
import com.smartclinic.clinical.repo.ExamOrderRepository;
import com.smartclinic.clinical.repo.MedicalVisitRepository;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/** Chronological view of a patient's record at this clinic (SC-057). */
@Service
public class TimelineService {
    public enum Kind { VISIT, ORDER, RESULT }
    public record TimelineItem(Kind kind, String id, String visitId, Instant at, String title, String subtitle, String status) {}

    private static final int LIMIT = 100;
    private final MedicalVisitRepository visits;
    private final ExamOrderRepository orders;
    private final ClinicalAccess access;

    public TimelineService(MedicalVisitRepository visits, ExamOrderRepository orders, ClinicalAccess access) {
        this.visits = visits;
        this.orders = orders;
        this.access = access;
    }

    public List<TimelineItem> timeline(TenantContext ctx, String patientId) {
        access.requirePatient(ctx, patientId);
        List<TimelineItem> items = new ArrayList<>();
        visits.findByClinicIdAndPatientIdOrderByVisitDateDesc(ctx.clinicId(), patientId, PageRequest.of(0, LIMIT))
                .forEach(v -> {
                    var s = VisitService.summary(v);
                    items.add(new TimelineItem(Kind.VISIT, v.getId(), v.getId(), v.getVisitDate(),
                            s.chiefComplaint(), s.primaryDiagnosis(), v.getStatus().name()));
                });
        orders.findByClinicIdAndPatientIdOrderByOrderedAtDesc(ctx.clinicId(), patientId).stream().limit(LIMIT).forEach(o -> {
            items.add(new TimelineItem(Kind.ORDER, o.getId(), o.getVisitId(), o.getOrderedAt(), o.getTestName(),
                    o.getClinicalIndication(), o.getStatus().name()));
            if (o.getResultedAt() != null) {
                items.add(new TimelineItem(Kind.RESULT, o.getId(), o.getVisitId(), o.getResultedAt(), o.getTestName(),
                        o.getResultSummary(), Boolean.TRUE.equals(o.getResultAbnormal()) ? "ABNORMAL" : "NORMAL"));
            }
        });
        items.sort(Comparator.comparing(TimelineItem::at, Comparator.nullsLast(Comparator.reverseOrder())));
        return items.size() > LIMIT ? items.subList(0, LIMIT) : items;
    }
}
