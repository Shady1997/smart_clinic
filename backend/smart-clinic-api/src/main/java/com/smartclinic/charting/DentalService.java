package com.smartclinic.charting;

import com.smartclinic.audit.AuditOutcome;
import com.smartclinic.audit.AuditService;
import com.smartclinic.authorization.TenantContext;
import com.smartclinic.clinical.service.ClinicalAccess;
import com.smartclinic.common.error.BusinessException;
import com.smartclinic.common.error.ErrorCode;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

@Service
public class DentalService {
    public record ToothInput(DentalChart.Condition condition, List<String> surfaces, String note, String visitId) {}

    static final int HISTORY_MAX = 500;
    private static final Set<String> SURFACES = Set.of("M", "D", "O", "B", "L");

    private final MongoTemplate mongo;
    private final ClinicalAccess access;
    private final AuditService audit;

    public DentalService(MongoTemplate mongo, ClinicalAccess access, AuditService audit) {
        this.mongo = mongo;
        this.access = access;
        this.audit = audit;
    }

    public DentalChart get(TenantContext ctx, String patientId) {
        access.requirePatient(ctx, patientId);
        DentalChart c = find(ctx, patientId);
        if (c != null) return c;
        c = new DentalChart();
        c.setPatientId(patientId);
        c.setClinicId(ctx.clinicId());
        c.setOrganizationId(ctx.organizationId());
        return c;
    }

    public DentalChart setDentition(TenantContext ctx, String patientId, DentalChart.Dentition d) {
        DentalChart c = get(ctx, patientId);
        c.setDentition(d == null ? DentalChart.Dentition.PERMANENT : d);
        return mongo.save(c);
    }

    public DentalChart setTooth(TenantContext ctx, String patientId, String tooth, ToothInput in) {
        if (!validTooth(tooth)) throw invalid("Choose a tooth by its number (11–48, or 51–85 for baby teeth).");
        if (in == null || in.condition() == null) throw invalid("Choose the tooth's condition.");
        TreeSet<String> surfaces = new TreeSet<>();
        if (in.surfaces() != null) for (String s : in.surfaces()) {
            String u = s == null ? "" : s.strip().toUpperCase();
            if (!SURFACES.contains(u)) throw invalid("Surfaces are M, D, O, B and L.");
            surfaces.add(u);
        }
        String note = in.note() == null || in.note().isBlank() ? null : in.note().strip();
        if (note != null && note.length() > 300) throw invalid("Keep the tooth note to 300 characters.");

        DentalChart c = get(ctx, patientId);
        DentalChart.Tooth t = c.getTeeth().computeIfAbsent(tooth, k -> new DentalChart.Tooth());
        var change = new DentalChart.Change();
        change.setTooth(tooth);
        change.setFrom(t.getCondition());
        change.setTo(in.condition());
        change.setSurfaces(List.copyOf(surfaces));
        change.setNote(note);
        change.setVisitId(in.visitId());
        change.setAt(Instant.now());
        String by = access.displayName(ctx.userId());
        change.setByName(by);

        t.setCondition(in.condition());
        t.setSurfaces(surfaces);
        t.setNote(note);
        t.setUpdatedAt(change.getAt());
        t.setUpdatedByName(by);
        if (in.condition() == DentalChart.Condition.HEALTHY && surfaces.isEmpty() && note == null) c.getTeeth().remove(tooth);
        c.getHistory().addFirst(change);
        while (c.getHistory().size() > HISTORY_MAX) c.getHistory().removeLast();
        c = mongo.save(c);
        audit.record("DENTAL_CHART_UPDATED", "Patient", patientId, AuditOutcome.SUCCESS, Map.of("tooth", tooth));
        return c;
    }

    /** FDI two-digit notation: quadrants 1–4 have teeth 1–8, baby-teeth quadrants 5–8 have teeth 1–5. */
    static boolean validTooth(String s) {
        if (s == null || !s.matches("[1-8][1-8]")) return false;
        int q = s.charAt(0) - '0', n = s.charAt(1) - '0';
        return q <= 4 || n <= 5;
    }

    private DentalChart find(TenantContext ctx, String patientId) {
        return mongo.findOne(new Query(Criteria.where("clinicId").is(ctx.clinicId()).and("patientId").is(patientId)), DentalChart.class);
    }

    private static BusinessException invalid(String m) { return new BusinessException(ErrorCode.VALIDATION_FAILED, m); }
}
