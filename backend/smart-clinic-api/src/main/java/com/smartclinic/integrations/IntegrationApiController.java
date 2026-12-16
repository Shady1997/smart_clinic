package com.smartclinic.integrations;

import com.smartclinic.appointments.domain.Appointment;
import com.smartclinic.audit.AuditOutcome;
import com.smartclinic.audit.AuditService;
import com.smartclinic.common.api.ApiResponse;
import com.smartclinic.common.api.PageResult;
import com.smartclinic.common.error.BusinessException;
import com.smartclinic.common.error.ErrorCode;
import com.smartclinic.patients.service.PatientService;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.data.domain.Sort;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.web.bind.annotation.*;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;

/**
 * A small REST API for other systems (lab systems, accounting, a hospital's booking tool), one clinic per key.
 * Appointment answers carry IDs, times and status only; patient details need the patients.read scope.
 */
@RestController
@RequestMapping("/api/integration/v1")
public class IntegrationApiController {
    public record KeyInfo(String name, String organizationId, String clinicId, List<String> scopes) {}
    public record AppointmentRow(String id, String patientId, String doctorId, String doctorName, Instant startAt, Instant endAt, String status, String source) {}

    private final PatientService patients;
    private final MongoTemplate mongo;
    private final AuditService audit;

    public IntegrationApiController(PatientService patients, MongoTemplate mongo, AuditService audit) {
        this.patients = patients;
        this.mongo = mongo;
        this.audit = audit;
    }

    @GetMapping("/me")
    public ApiResponse<KeyInfo> me(HttpServletRequest req) {
        var c = ctx(req, null);
        return ApiResponse.ok(new KeyInfo(c.keyName(), c.organizationId(), c.clinicId(), c.scopes()));
    }

    @GetMapping("/patients")
    public ApiResponse<PageResult<PatientService.PatientSummary>> search(HttpServletRequest req, @RequestParam(defaultValue = "") String q,
                                                                         @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "50") int size) {
        var c = ctx(req, Scopes.PATIENTS_READ);
        return ApiResponse.ok(patients.search(c.tenant(), q, Math.max(0, page), Math.max(1, Math.min(size, 100))));
    }

    @GetMapping("/patients/{id}")
    public ApiResponse<PatientService.PatientView> patient(HttpServletRequest req, @PathVariable String id) {
        var c = ctx(req, Scopes.PATIENTS_READ);
        return ApiResponse.ok(patients.get(c.tenant(), id));
    }

    @PostMapping("/patients")
    public ApiResponse<PatientService.PatientView> register(HttpServletRequest req, @RequestBody PatientService.PatientInput in) {
        var c = ctx(req, Scopes.PATIENTS_WRITE);
        return ApiResponse.ok(patients.register(c.tenant(), in));
    }

    @GetMapping("/appointments")
    public ApiResponse<List<AppointmentRow>> appointments(HttpServletRequest req, @RequestParam Instant from, @RequestParam Instant to) {
        var c = ctx(req, Scopes.APPOINTMENTS_READ);
        if (!to.isAfter(from) || Duration.between(from, to).toDays() > 31) {
            throw new BusinessException(ErrorCode.VALIDATION_FAILED, "Ask for up to 31 days at a time.");
        }
        List<Appointment> list = mongo.find(new Query(Criteria.where("clinicId").is(c.clinicId()).and("startAt").gte(from).lt(to))
                .with(Sort.by("startAt")).limit(5000), Appointment.class);
        audit.record("INTEGRATION_APPOINTMENTS_READ", "ApiKey", c.keyId(), AuditOutcome.SUCCESS, Map.of("count", String.valueOf(list.size())));
        return ApiResponse.ok(list.stream().map(a -> new AppointmentRow(a.getId(), a.getPatientId(), a.getDoctorId(), a.getDoctorName(), a.getStartAt(),
                a.getEndAt(), a.getStatus().name(), a.getSource() == null ? null : a.getSource().name())).toList());
    }

    static IntegrationContext ctx(HttpServletRequest req, String scope) {
        var c = (IntegrationContext) req.getAttribute(IntegrationContext.ATTR);
        if (c == null) throw new BusinessException(ErrorCode.UNAUTHENTICATED, "Send a valid API key.");
        if (scope != null && !c.allows(scope)) throw new BusinessException(ErrorCode.PERMISSION_DENIED, "This API key may not do that (missing scope " + scope + ").");
        return c;
    }
}
