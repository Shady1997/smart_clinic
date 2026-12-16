package com.smartclinic.intake;

import com.smartclinic.appointments.repo.AppointmentRepository;
import com.smartclinic.audit.AuditOutcome;
import com.smartclinic.audit.AuditService;
import com.smartclinic.authorization.TenantContext;
import com.smartclinic.common.crypto.Tokens;
import com.smartclinic.common.error.BusinessException;
import com.smartclinic.common.error.ErrorCode;
import com.smartclinic.patients.repo.PatientClinicLinkRepository;
import com.smartclinic.tenancy.repo.ClinicRepository;
import org.springframework.data.domain.Sort;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.*;

/** Intake forms: the clinic designs them, sends a link before the visit, the patient answers on the phone. */
@Service
public class IntakeService {
    static final Duration LINK_VALID = Duration.ofDays(7);
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private org.springframework.context.ApplicationEventPublisher events;
    static final int MAX_FIELDS = 60;

    public record TemplateInput(String name, Boolean active, List<IntakeField> fields) {}
    public record SendInput(String templateId, String patientId, String appointmentId) {}
    public record Sent(IntakeRequest request, String path) {}
    public record PublicForm(String clinicName, String formName, String patientFirstName, List<IntakeField> fields, boolean submitted, Instant expiresAt) {}

    private final MongoTemplate mongo;
    private final PatientClinicLinkRepository links;
    private final AppointmentRepository appointments;
    private final ClinicRepository clinics;
    private final AuditService audit;

    public IntakeService(MongoTemplate mongo, PatientClinicLinkRepository links, AppointmentRepository appointments,
                         ClinicRepository clinics, AuditService audit) {
        this.mongo = mongo;
        this.links = links;
        this.appointments = appointments;
        this.clinics = clinics;
        this.audit = audit;
    }

    public List<IntakeTemplate> templates(TenantContext ctx) {
        return mongo.find(new Query(Criteria.where("clinicId").is(ctx.clinicId())).with(Sort.by("name")), IntakeTemplate.class);
    }

    public IntakeTemplate saveTemplate(TenantContext ctx, String id, TemplateInput in) {
        IntakeTemplate t = id == null ? new IntakeTemplate() : requireTemplate(ctx, id);
        if (id == null) {
            t.setOrganizationId(ctx.organizationId());
            t.setClinicId(ctx.clinicId());
        }
        String name = in.name() == null ? "" : in.name().strip();
        if (name.isEmpty() || name.length() > 100) throw invalid("Give the form a name (up to 100 characters).");
        t.setName(name);
        t.setActive(in.active() == null || in.active());
        t.setFields(validFields(in.fields()));
        return mongo.save(t);
    }

    /** A ready-made general form the clinic can start from and edit. */
    public IntakeTemplate starter(TenantContext ctx) {
        return saveTemplate(ctx, null, new TemplateInput("General medical history", true, StarterForm.fields()));
    }

    public Sent send(TenantContext ctx, SendInput in) {
        IntakeTemplate t = requireTemplate(ctx, in.templateId());
        if (!t.isActive()) throw invalid("This form is switched off.");
        String patientId = in.patientId();
        if (in.appointmentId() != null && !in.appointmentId().isBlank()) {
            var a = appointments.findByIdAndClinicId(in.appointmentId(), ctx.clinicId())
                    .orElseThrow(() -> new BusinessException(ErrorCode.APPOINTMENT_NOT_FOUND, "Appointment not found."));
            patientId = a.getPatientId();
        }
        if (patientId == null) throw invalid("Choose the patient.");
        var link = links.findByClinicIdAndPatientIdAndStatus(ctx.clinicId(), patientId, "ACTIVE")
                .orElseThrow(() -> new BusinessException(ErrorCode.PATIENT_NOT_FOUND, "Patient not found."));
        String token = Tokens.newToken();
        var r = new IntakeRequest();
        r.setOrganizationId(ctx.organizationId());
        r.setClinicId(ctx.clinicId());
        r.setTemplateId(t.getId());
        r.setTemplateName(t.getName());
        r.setFields(t.getFields());
        r.setPatientId(patientId);
        r.setPatientName(link.getDemographics() == null ? null : link.getDemographics().getFullName());
        r.setAppointmentId(in.appointmentId());
        r.setTokenHash(Tokens.sha256(token));
        r.setExpiresAt(Instant.now().plus(LINK_VALID));
        r = mongo.save(r);
        audit.record("INTAKE_SENT", "IntakeRequest", r.getId(), AuditOutcome.SUCCESS, Map.of("templateId", t.getId()));
        return new Sent(r, "/intake/" + token);
    }

    public List<IntakeRequest> forPatient(TenantContext ctx, String patientId) {
        return mongo.find(new Query(Criteria.where("clinicId").is(ctx.clinicId()).and("patientId").is(patientId))
                .with(Sort.by(Sort.Direction.DESC, "createdAt")).limit(50), IntakeRequest.class);
    }

    public PublicForm open(String token) {
        IntakeRequest r = byToken(token);
        String clinic = clinics.findById(r.getClinicId()).map(c -> c.getName()).orElse("");
        String first = r.getPatientName() == null ? null : r.getPatientName().strip().split("\\s+")[0];
        return new PublicForm(clinic, r.getTemplateName(), first, r.getFields(), r.getStatus() == IntakeRequest.Status.SUBMITTED, r.getExpiresAt());
    }

    public void submit(String token, Map<String, Object> answers) {
        IntakeRequest r = byToken(token);
        if (r.getStatus() == IntakeRequest.Status.SUBMITTED) throw invalid("This form was already sent. Thank you!");
        r.setAnswers(validAnswers(r.getFields(), answers == null ? Map.of() : answers));
        r.setStatus(IntakeRequest.Status.SUBMITTED);
        r.setSubmittedAt(Instant.now());
        mongo.save(r);
        audit.recordScoped(null, r.getOrganizationId(), r.getClinicId(), "INTAKE_SUBMITTED", "IntakeRequest", r.getId(), AuditOutcome.SUCCESS, Map.of());
        if (events != null) events.publishEvent(new com.smartclinic.automation.ClinicEvent(com.smartclinic.automation.AutomationTrigger.INTAKE_SUBMITTED,
                r.getOrganizationId(), r.getClinicId(), r.getPatientId(), "intake:" + r.getId(), Map.of()));
    }

    static Map<String, Object> validAnswers(List<IntakeField> fields, Map<String, Object> in) {
        Map<String, Object> out = new LinkedHashMap<>();
        for (IntakeField f : fields) {
            Object v = in.get(f.getKey());
            boolean empty = v == null || (v instanceof String s && s.isBlank()) || (v instanceof Collection<?> c && c.isEmpty());
            if (empty) {
                if (f.isRequired() || f.getType() == IntakeField.Type.CONSENT && f.isRequired()) throw invalid("Please answer: " + f.getLabel());
                continue;
            }
            switch (f.getType()) {
                case TEXT, LONG_TEXT -> {
                    String s = String.valueOf(v).strip();
                    if (s.length() > (f.getType() == IntakeField.Type.TEXT ? 300 : 3000)) throw invalid("The answer to \"" + f.getLabel() + "\" is too long.");
                    out.put(f.getKey(), s);
                }
                case NUMBER -> {
                    try { out.put(f.getKey(), Double.parseDouble(com.smartclinic.common.model.Digits.toAscii(String.valueOf(v)).trim())); }
                    catch (NumberFormatException e) { throw invalid("Enter a number for \"" + f.getLabel() + "\"."); }
                }
                case DATE -> {
                    try { out.put(f.getKey(), LocalDate.parse(String.valueOf(v)).toString()); }
                    catch (DateTimeParseException e) { throw invalid("Enter a date for \"" + f.getLabel() + "\"."); }
                }
                case YES_NO, CONSENT -> {
                    boolean b = v instanceof Boolean x ? x : "true".equalsIgnoreCase(String.valueOf(v));
                    if (f.getType() == IntakeField.Type.CONSENT && f.isRequired() && !b) throw invalid("Please tick: " + f.getLabel());
                    out.put(f.getKey(), b);
                }
                case CHOICE -> {
                    String s = String.valueOf(v);
                    if (!f.getOptions().contains(s)) throw invalid("Choose an answer from the list for \"" + f.getLabel() + "\".");
                    out.put(f.getKey(), s);
                }
                case MULTI_CHOICE -> {
                    List<String> picked = v instanceof Collection<?> c ? c.stream().map(String::valueOf).toList() : List.of(String.valueOf(v));
                    if (!f.getOptions().containsAll(picked)) throw invalid("Choose answers from the list for \"" + f.getLabel() + "\".");
                    out.put(f.getKey(), picked);
                }
            }
        }
        return out;
    }

    static List<IntakeField> validFields(List<IntakeField> fields) {
        if (fields == null || fields.isEmpty()) throw invalid("Add at least one question.");
        if (fields.size() > MAX_FIELDS) throw invalid("A form can have up to " + MAX_FIELDS + " questions.");
        Set<String> keys = new HashSet<>();
        int i = 0;
        for (IntakeField f : fields) {
            i++;
            if (f.getLabel() == null || f.getLabel().isBlank() || f.getLabel().length() > 200) throw invalid("Question " + i + " needs a text (up to 200 characters).");
            if (f.getType() == null) f.setType(IntakeField.Type.TEXT);
            if (f.getKey() == null || f.getKey().isBlank()) f.setKey("q" + i);
            if (!f.getKey().matches("[A-Za-z0-9_]{1,40}") || !keys.add(f.getKey())) throw invalid("Question " + i + " has an invalid or repeated key.");
            if ((f.getType() == IntakeField.Type.CHOICE || f.getType() == IntakeField.Type.MULTI_CHOICE)
                    && (f.getOptions() == null || f.getOptions().size() < 2)) throw invalid("Question " + i + " needs at least two answers to choose from.");
            if (f.getOptions() == null) f.setOptions(new ArrayList<>());
        }
        return fields;
    }

    private IntakeRequest byToken(String token) {
        IntakeRequest r = token == null ? null : mongo.findOne(new Query(Criteria.where("tokenHash").is(Tokens.sha256(token))), IntakeRequest.class);
        if (r == null || r.getStatus() == IntakeRequest.Status.CANCELLED || r.getExpiresAt().isBefore(Instant.now()) && r.getStatus() != IntakeRequest.Status.SUBMITTED) {
            throw new BusinessException(ErrorCode.RECORD_NOT_FOUND, "This form link has expired. Ask the clinic to send a new one.");
        }
        return r;
    }

    private IntakeTemplate requireTemplate(TenantContext ctx, String id) {
        IntakeTemplate t = id == null ? null : mongo.findOne(new Query(Criteria.where("_id").is(id).and("clinicId").is(ctx.clinicId())), IntakeTemplate.class);
        if (t == null) throw new BusinessException(ErrorCode.RECORD_NOT_FOUND, "This form was not found.");
        return t;
    }

    static BusinessException invalid(String m) { return new BusinessException(ErrorCode.VALIDATION_FAILED, m); }
}
