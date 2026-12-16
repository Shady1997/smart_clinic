package com.smartclinic.integrations.fhir;

import com.smartclinic.appointments.domain.Appointment;
import com.smartclinic.audit.AuditOutcome;
import com.smartclinic.audit.AuditService;
import com.smartclinic.charting.Vaccination;
import com.smartclinic.clinical.domain.ExamOrder;
import com.smartclinic.clinical.domain.HistoryCategory;
import com.smartclinic.clinical.domain.HistoryEntry;
import com.smartclinic.clinical.domain.MedicalVisit;
import com.smartclinic.common.error.BusinessException;
import com.smartclinic.integrations.IntegrationContext;
import com.smartclinic.integrations.Scopes;
import com.smartclinic.patients.service.PatientService;
import com.smartclinic.prescriptions.Prescription;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.data.domain.Sort;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Read-only FHIR R4 API (JSON) for one clinic per API key with the fhir.read scope. Every read is written to the
 * audit log with the key that made it.
 */
@RestController
@RequestMapping(value = "/fhir/r4", produces = {"application/fhir+json", MediaType.APPLICATION_JSON_VALUE})
public class FhirController {
    static final List<String> TYPES = List.of("Patient", "Encounter", "Observation", "Condition", "AllergyIntolerance", "MedicationRequest", "Immunization", "Appointment");

    private final PatientService patients;
    private final MongoTemplate mongo;
    private final AuditService audit;

    public FhirController(PatientService patients, MongoTemplate mongo, AuditService audit) {
        this.patients = patients;
        this.mongo = mongo;
        this.audit = audit;
    }

    @GetMapping("/metadata")
    public Map<String, Object> metadata() {
        var c = new LinkedHashMap<String, Object>();
        c.put("resourceType", "CapabilityStatement");
        c.put("status", "active");
        c.put("date", LocalDate.now().toString());
        c.put("kind", "instance");
        c.put("software", Map.of("name", "Smart Clinic"));
        c.put("fhirVersion", "4.0.1");
        c.put("format", List.of("json"));
        c.put("rest", List.of(Map.of("mode", "server",
                "security", Map.of("description", "Send an API key with the fhir.read scope: Authorization: Bearer sck_… (one clinic per key)."),
                "resource", TYPES.stream().map(t -> Map.of("type", t, "interaction",
                        t.equals("Patient") ? List.of(Map.of("code", "read"), Map.of("code", "search-type")) : List.of(Map.of("code", "search-type")),
                        "searchParam", t.equals("Patient")
                                ? List.of(Map.of("name", "identifier", "type", "token"), Map.of("name", "name", "type", "string"))
                                : List.of(Map.of("name", "patient", "type", "reference")))).toList(),
                "operation", List.of(Map.of("name", "everything", "definition", "http://hl7.org/fhir/OperationDefinition/Patient-everything")))));
        return c;
    }

    @GetMapping("/Patient/{id}")
    public Map<String, Object> patient(HttpServletRequest req, @PathVariable String id) {
        var c = ctx(req);
        var p = patients.get(c.tenant(), id);
        log(c, "Patient", id);
        return FhirMapper.patient(c.clinicId(), p);
    }

    @GetMapping("/Patient")
    public Map<String, Object> searchPatients(HttpServletRequest req, @RequestParam(required = false) String identifier,
                                              @RequestParam(required = false) String name, @RequestParam(name = "_count", defaultValue = "50") int count) {
        var c = ctx(req);
        String q = identifier != null ? identifier.substring(identifier.indexOf('|') + 1) : name == null ? "" : name;
        if (q.isBlank()) throw new BusinessException(com.smartclinic.common.error.ErrorCode.VALIDATION_FAILED, "Search by identifier or name.");
        var page = patients.search(c.tenant(), q, 0, Math.max(1, Math.min(count, 100)));
        List<Map<String, Object>> out = new ArrayList<>();
        for (var s : page.items()) out.add(FhirMapper.patient(c.clinicId(), patients.get(c.tenant(), s.id())));
        log(c, "Patient", "search");
        return FhirMapper.bundle(out, base(req));
    }

    @GetMapping("/{type}")
    public Map<String, Object> search(HttpServletRequest req, @PathVariable String type, @RequestParam String patient,
                                      @RequestParam(required = false) String category) {
        var c = ctx(req);
        String pid = patient.startsWith("Patient/") ? patient.substring(8) : patient;
        patients.assertLinked(c.tenant(), pid);
        List<Map<String, Object>> out = switch (type) {
            case "Encounter" -> visits(c, pid).stream().map(FhirMapper::encounter).toList();
            case "Observation" -> observations(c, pid, category);
            case "Condition" -> conditions(c, pid);
            case "AllergyIntolerance" -> history(c, pid).stream().filter(h -> h.getCategory() == HistoryCategory.ALLERGY).map(FhirMapper::allergy).toList();
            case "MedicationRequest" -> prescriptions(c, pid).stream().flatMap(p -> FhirMapper.medicationRequests(p).stream()).toList();
            case "Immunization" -> vaccinations(c, pid).stream().map(FhirMapper::immunization).toList();
            case "Appointment" -> appointments(c, pid).stream().map(FhirMapper::appointment).toList();
            default -> throw new FhirNotSupported(type);
        };
        log(c, type, pid);
        return FhirMapper.bundle(out, base(req));
    }

    @GetMapping("/Patient/{id}/$everything")
    public Map<String, Object> everything(HttpServletRequest req, @PathVariable String id) {
        var c = ctx(req);
        List<Map<String, Object>> out = new ArrayList<>();
        out.add(FhirMapper.patient(c.clinicId(), patients.get(c.tenant(), id)));
        visits(c, id).forEach(v -> out.add(FhirMapper.encounter(v)));
        out.addAll(conditions(c, id));
        history(c, id).stream().filter(h -> h.getCategory() == HistoryCategory.ALLERGY).forEach(h -> out.add(FhirMapper.allergy(h)));
        out.addAll(observations(c, id, null));
        prescriptions(c, id).forEach(p -> out.addAll(FhirMapper.medicationRequests(p)));
        vaccinations(c, id).forEach(v -> out.add(FhirMapper.immunization(v)));
        appointments(c, id).forEach(a -> out.add(FhirMapper.appointment(a)));
        log(c, "Patient/$everything", id);
        return FhirMapper.bundle(out, base(req));
    }

    // ── data ──

    private List<MedicalVisit> visits(IntegrationContext c, String pid) {
        return mongo.find(q(c, pid).with(Sort.by("visitDate")).limit(500), MedicalVisit.class);
    }

    private List<HistoryEntry> history(IntegrationContext c, String pid) {
        return mongo.find(q(c, pid).addCriteria(Criteria.where("status").ne(HistoryEntry.Status.ENTERED_IN_ERROR)), HistoryEntry.class);
    }

    private List<Map<String, Object>> conditions(IntegrationContext c, String pid) {
        List<Map<String, Object>> out = new ArrayList<>();
        history(c, pid).stream().filter(h -> h.getCategory() == HistoryCategory.CHRONIC_CONDITION).forEach(h -> out.add(FhirMapper.conditionFromHistory(h)));
        for (MedicalVisit v : visits(c, pid)) {
            if (v.getContent() == null) continue;
            for (int i = 0; i < v.getContent().getDiagnoses().size(); i++) out.add(FhirMapper.conditionFromVisit(v, i, v.getContent().getDiagnoses().get(i)));
        }
        return out;
    }

    private List<Map<String, Object>> observations(IntegrationContext c, String pid, String category) {
        List<Map<String, Object>> out = new ArrayList<>();
        if (category == null || category.endsWith("laboratory")) {
            for (ExamOrder o : mongo.find(q(c, pid).addCriteria(Criteria.where("status").is(ExamOrder.Status.RESULTED)).with(Sort.by("resultedAt")).limit(1000), ExamOrder.class)) {
                out.addAll(FhirMapper.labObservations(o));
            }
        }
        if (category == null || category.endsWith("vital-signs")) visits(c, pid).forEach(v -> out.addAll(FhirMapper.vitalObservations(v)));
        return out;
    }

    private List<Prescription> prescriptions(IntegrationContext c, String pid) {
        return mongo.find(q(c, pid).addCriteria(Criteria.where("status").ne(Prescription.Status.DRAFT)).with(Sort.by("createdAt")).limit(500), Prescription.class);
    }

    private List<Vaccination> vaccinations(IntegrationContext c, String pid) {
        return mongo.find(q(c, pid).addCriteria(Criteria.where("enteredInError").ne(true)), Vaccination.class);
    }

    private List<Appointment> appointments(IntegrationContext c, String pid) {
        return mongo.find(q(c, pid).with(Sort.by("startAt")).limit(500), Appointment.class);
    }

    private static Query q(IntegrationContext c, String pid) {
        return new Query(Criteria.where("clinicId").is(c.clinicId()).and("patientId").is(pid));
    }

    private void log(IntegrationContext c, String what, String id) {
        audit.record("FHIR_READ", what, id, AuditOutcome.SUCCESS, Map.of("apiKey", c.keyId()));
    }

    private static IntegrationContext ctx(HttpServletRequest req) {
        var c = (IntegrationContext) req.getAttribute(IntegrationContext.ATTR);
        if (c == null) throw new BusinessException(com.smartclinic.common.error.ErrorCode.UNAUTHENTICATED, "Send a valid API key.");
        if (!c.allows(Scopes.FHIR_READ)) throw new BusinessException(com.smartclinic.common.error.ErrorCode.PERMISSION_DENIED, "This API key may not read FHIR data (missing scope fhir.read).");
        return c;
    }

    private static String base(HttpServletRequest req) {
        String uri = req.getRequestURL().toString();
        int i = uri.indexOf("/fhir/r4");
        return i < 0 ? "/fhir/r4" : uri.substring(0, i + 8);
    }

    static class FhirNotSupported extends RuntimeException {
        FhirNotSupported(String type) { super(type); }
    }

    @ExceptionHandler(FhirNotSupported.class)
    ResponseEntity<Map<String, Object>> notSupported(FhirNotSupported e) {
        return fhir(HttpStatus.NOT_FOUND, FhirMapper.outcome("error", "not-supported", "Resource type " + e.getMessage() + " is not supported. Supported: " + String.join(", ", TYPES)));
    }

    @ExceptionHandler(BusinessException.class)
    ResponseEntity<Map<String, Object>> business(BusinessException e) {
        HttpStatus s = HttpStatus.resolve(e.code().status().value());
        if (s == null) s = HttpStatus.BAD_REQUEST;
        String code = s == HttpStatus.NOT_FOUND ? "not-found" : s == HttpStatus.FORBIDDEN ? "forbidden" : s == HttpStatus.UNAUTHORIZED ? "login" : "invalid";
        return fhir(s, FhirMapper.outcome("error", code, e.getMessage()));
    }

    private static ResponseEntity<Map<String, Object>> fhir(HttpStatus s, Map<String, Object> body) {
        return ResponseEntity.status(s).contentType(MediaType.parseMediaType("application/fhir+json")).body(body);
    }
}
