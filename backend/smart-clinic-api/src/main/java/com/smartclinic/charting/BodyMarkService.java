package com.smartclinic.charting;

import com.smartclinic.audit.AuditOutcome;
import com.smartclinic.audit.AuditService;
import com.smartclinic.authorization.TenantContext;
import com.smartclinic.clinical.service.ClinicalAccess;
import com.smartclinic.common.error.BusinessException;
import com.smartclinic.common.error.ErrorCode;
import org.springframework.data.domain.Sort;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.util.List;
import java.util.Map;

@Service
public class BodyMarkService {
    public record MarkInput(BodyMark.View view, Double x, Double y, BodyMark.Kind kind, String label, String note, Integer severity, String visitId) {}

    private final MongoTemplate mongo;
    private final ClinicalAccess access;
    private final AuditService audit;

    public BodyMarkService(MongoTemplate mongo, ClinicalAccess access, AuditService audit) {
        this.mongo = mongo;
        this.access = access;
        this.audit = audit;
    }

    public List<BodyMark> list(TenantContext ctx, String patientId, boolean all) {
        access.requirePatient(ctx, patientId);
        Criteria c = Criteria.where("clinicId").is(ctx.clinicId()).and("patientId").is(patientId);
        c = all ? c.and("status").ne(BodyMark.Status.ENTERED_IN_ERROR) : c.and("status").is(BodyMark.Status.ACTIVE);
        return mongo.find(new Query(c).with(Sort.by(Sort.Direction.DESC, "recordedAt")).limit(300), BodyMark.class);
    }

    public BodyMark add(TenantContext ctx, String patientId, MarkInput in) {
        access.requirePatient(ctx, patientId);
        if (in == null || in.x() == null || in.y() == null || in.x() < 0 || in.x() > 1 || in.y() < 0 || in.y() > 1) {
            throw invalid("Tap the place on the body drawing.");
        }
        if (in.severity() != null && (in.severity() < 0 || in.severity() > 10)) throw invalid("Pain is scored from 0 to 10.");
        var m = new BodyMark();
        m.setOrganizationId(ctx.organizationId());
        m.setClinicId(ctx.clinicId());
        m.setPatientId(patientId);
        m.setVisitId(in.visitId());
        m.setView(in.view() == null ? BodyMark.View.FRONT : in.view());
        m.setX(Math.round(in.x() * 1000) / 1000.0);
        m.setY(Math.round(in.y() * 1000) / 1000.0);
        m.setKind(in.kind() == null ? BodyMark.Kind.OTHER : in.kind());
        m.setLabel(clip(in.label(), 80));
        m.setNote(clip(in.note(), 500));
        m.setSeverity(in.severity());
        m.setRecordedAt(Instant.now());
        m.setByName(access.displayName(ctx.userId()));
        m = mongo.save(m);
        audit.record("BODY_MARK_ADDED", "Patient", patientId, AuditOutcome.SUCCESS, Map.of());
        return m;
    }

    public BodyMark setStatus(TenantContext ctx, String patientId, String id, BodyMark.Status status) {
        access.requirePatient(ctx, patientId);
        var m = mongo.findOne(new Query(Criteria.where("_id").is(id).and("clinicId").is(ctx.clinicId()).and("patientId").is(patientId)), BodyMark.class);
        if (m == null) throw new BusinessException(ErrorCode.RECORD_NOT_FOUND, "This mark was not found.");
        m.setStatus(status == null ? BodyMark.Status.RESOLVED : status);
        m.setResolvedAt(m.getStatus() == BodyMark.Status.ACTIVE ? null : Instant.now());
        m = mongo.save(m);
        audit.record("BODY_MARK_" + m.getStatus().name(), "Patient", patientId, AuditOutcome.SUCCESS, Map.of("id", id));
        return m;
    }

    private static String clip(String s, int max) {
        if (s == null || s.isBlank()) return null;
        s = s.strip();
        return s.length() > max ? s.substring(0, max) : s;
    }

    private static BusinessException invalid(String m) { return new BusinessException(ErrorCode.VALIDATION_FAILED, m); }
}
