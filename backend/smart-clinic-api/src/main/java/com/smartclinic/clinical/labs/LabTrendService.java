package com.smartclinic.clinical.labs;

import com.smartclinic.authorization.TenantContext;
import com.smartclinic.clinical.domain.ExamOrder;
import com.smartclinic.clinical.service.ClinicalAccess;
import org.springframework.data.domain.Sort;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Every numeric lab value over time, grouped by test (e.g. HbA1c across two years). */
@Service
public class LabTrendService {
    public record TrendPoint(Instant at, double value, String text, ExamOrder.ResultValue.Flag flag, Double refLow, Double refHigh, String orderId) {}
    public record Series(String name, String unit, List<TrendPoint> points, TrendPoint latest, Double change, boolean anyAbnormal) {}

    private final MongoTemplate mongo;
    private final ClinicalAccess access;

    public LabTrendService(MongoTemplate mongo, ClinicalAccess access) {
        this.mongo = mongo;
        this.access = access;
    }

    public List<Series> trends(TenantContext ctx, String patientId) {
        access.requirePatient(ctx, patientId);
        List<ExamOrder> orders = mongo.find(new Query(Criteria.where("clinicId").is(ctx.clinicId()).and("patientId").is(patientId)
                .and("status").is(ExamOrder.Status.RESULTED).and("resultValues.0").exists(true)).with(Sort.by("resultedAt")).limit(1000), ExamOrder.class);
        return build(orders);
    }

    static List<Series> build(List<ExamOrder> orders) {
        Map<String, List<TrendPoint>> byKey = new LinkedHashMap<>();
        Map<String, String[]> label = new LinkedHashMap<>();
        for (ExamOrder o : orders) {
            for (var v : o.getResultValues()) {
                Double x = CriticalResultService.number(v.getValue());
                if (x == null || o.getResultedAt() == null) continue;
                String key = CriticalResultService.norm(v.getName()) + "|" + CriticalResultService.norm(v.getUnit());
                label.putIfAbsent(key, new String[]{v.getName(), v.getUnit()});
                byKey.computeIfAbsent(key, k -> new ArrayList<>())
                        .add(new TrendPoint(o.getResultedAt(), x, v.getValue(), v.getFlag(), v.getRefLow(), v.getRefHigh(), o.getId()));
            }
        }
        List<Series> out = new ArrayList<>();
        byKey.forEach((key, pts) -> {
            pts.sort(Comparator.comparing(TrendPoint::at));
            TrendPoint last = pts.getLast();
            Double change = pts.size() > 1 ? Math.round((last.value() - pts.get(pts.size() - 2).value()) * 100) / 100.0 : null;
            boolean abnormal = pts.stream().anyMatch(p -> p.flag() == ExamOrder.ResultValue.Flag.LOW || p.flag() == ExamOrder.ResultValue.Flag.HIGH);
            out.add(new Series(label.get(key)[0], label.get(key)[1], pts, last, change, abnormal));
        });
        // Tests with several results first (those are the trends), then by name.
        out.sort(Comparator.comparing((Series s) -> -s.points().size()).thenComparing(Series::name, String.CASE_INSENSITIVE_ORDER));
        return out;
    }
}
