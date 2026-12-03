package com.smartclinic.ai.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.smartclinic.ai.AiTask;
import com.smartclinic.ai.context.PatientContext;
import com.smartclinic.ai.context.PatientContextBuilder;
import com.smartclinic.ai.provider.AiModelProvider;
import com.smartclinic.ai.provider.OutputParser;
import com.smartclinic.ai.provider.PromptLibrary;
import com.smartclinic.audit.AuditOutcome;
import com.smartclinic.audit.AuditService;
import com.smartclinic.authorization.TenantContext;
import com.smartclinic.clinical.domain.ExamOrder;
import com.smartclinic.clinical.domain.MedicalVisit;
import com.smartclinic.clinical.service.ClinicalAccess;
import com.smartclinic.clinical.service.ExamOrderService;
import com.smartclinic.clinical.service.VisitService;
import com.smartclinic.common.error.BusinessException;
import com.smartclinic.common.error.ErrorCode;
import com.smartclinic.common.ratelimit.AttemptLimiter;
import com.smartclinic.config.AppProperties;
import com.smartclinic.medications.Medication;
import com.smartclinic.medications.MedicationService;
import com.smartclinic.patients.consent.ConsentService;
import com.smartclinic.patients.consent.ConsentType;
import com.smartclinic.prescriptions.Prescription;
import com.smartclinic.prescriptions.PrescriptionSafetyService;
import com.smartclinic.prescriptions.PrescriptionService;
import com.smartclinic.tenancy.repo.ClinicRepository;
import com.smartclinic.tenancy.repo.OrganizationRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.time.Instant;
import java.util.*;

/** Epic 09: history summaries (SC-077/078), examination suggestions (SC-079–081), medication options (SC-100/101). */
@Service
public class AiService {
    public record Status(boolean orgEnabled, boolean orgAllowsExternal, List<String> configured, boolean aiConsent,
                         boolean externalConsent, String route, String blockedReason) {}
    public record AcceptInput(String testName, String category, String priority, String medicationId) {}

    private static final Logger log = LoggerFactory.getLogger(AiService.class);

    private final List<AiModelProvider> providers;
    private final PatientContextBuilder contexts;
    private final AiSuggestionRepository suggestions;
    private final OrganizationRepository orgs;
    private final ClinicRepository clinics;
    private final ConsentService consents;
    private final VisitService visits;
    private final ClinicalAccess access;
    private final ExamOrderService orders;
    private final PrescriptionService prescriptions;
    private final PrescriptionSafetyService safety;
    private final MedicationService medications;
    private final AttemptLimiter limiter;
    private final AuditService audit;
    private final ObjectMapper mapper;
    private final int perHour;
    @org.springframework.beans.factory.annotation.Autowired
    private com.smartclinic.billing.Entitlements entitlements;

    public AiService(List<AiModelProvider> providers, PatientContextBuilder contexts, AiSuggestionRepository suggestions,
                     OrganizationRepository orgs, ClinicRepository clinics, ConsentService consents, VisitService visits,
                     ClinicalAccess access, ExamOrderService orders, PrescriptionService prescriptions, PrescriptionSafetyService safety,
                     MedicationService medications, AttemptLimiter limiter, AuditService audit, ObjectMapper mapper, AppProperties props) {
        this.providers = providers;
        this.contexts = contexts;
        this.suggestions = suggestions;
        this.orgs = orgs;
        this.clinics = clinics;
        this.consents = consents;
        this.visits = visits;
        this.access = access;
        this.orders = orders;
        this.prescriptions = prescriptions;
        this.safety = safety;
        this.medications = medications;
        this.limiter = limiter;
        this.audit = audit;
        this.mapper = mapper;
        this.perHour = props.ai() == null ? 60 : props.ai().requestsPerHour();
    }

    /** What would happen for this patient, so the UI can explain before the doctor asks. */
    public Status status(TenantContext ctx, String patientId) {
        access.requirePatient(ctx, patientId);
        var in = inputs(ctx, patientId);
        String route = null, blocked = null;
        try {
            var r = AiRouter.route(providers, in);
            route = r.provider().location().name();
        } catch (BusinessException e) {
            blocked = e.code().name();
        }
        return new Status(in.orgAiEnabled(), in.orgAllowsExternal(), providers.stream().map(p -> p.location().name()).toList(),
                in.aiConsent(), in.externalConsent(), route, blocked);
    }

    public AiSuggestion request(TenantContext ctx, AiTask task, String patientId, String visitId, String language) {
        access.requirePatient(ctx, patientId);
        MedicalVisit visit = null;
        if (visitId != null) {
            visit = visits.get(ctx, visitId);
            if (!visit.getPatientId().equals(patientId)) throw new BusinessException(ErrorCode.VALIDATION_FAILED, "Visit doesn't belong to this patient.");
        } else if (task != AiTask.HISTORY_SUMMARY) {
            throw new BusinessException(ErrorCode.VALIDATION_FAILED, "Suggestions need a visit.");
        }
        String limitKey = "ai:" + ctx.userId();
        if (limiter.isBlocked(limitKey, perHour)) {
            throw new BusinessException(ErrorCode.AI_RATE_LIMITED, "You've reached the hourly limit for AI requests. Try again later.");
        }
        var route = AiRouter.route(providers, inputs(ctx, patientId));
        entitlements.consumeAi(ctx.organizationId());          // plan feature + monthly quota (SC-152)
        limiter.recordFailure(limitKey, Duration.ofHours(1)); // counts requests

        PatientContext pc = contexts.build(ctx.organizationId(), ctx.clinicId(), patientId, visit, language, route.deidentify());
        var prompt = PromptLibrary.build(task, pc);

        var s = new AiSuggestion();
        s.setOrganizationId(ctx.organizationId());
        s.setClinicId(ctx.clinicId());
        s.setPatientId(patientId);
        s.setVisitId(visitId);
        s.setTask(task);
        s.setRouting(route.provider().location().name());
        s.setModel(route.provider().modelName());
        s.setPromptVersion(prompt.versionTag());
        s.setDeidentified(route.deidentify());
        s.setLanguage(pc.language());
        s.setRequestedBy(ctx.userId());
        s.setRequestedByName(access.displayName(ctx.userId()));
        s.setCreatedAt(Instant.now());
        pc.sources().forEach(src -> {
            var r = new AiSuggestion.SourceRef();
            r.setRef(src.ref());
            r.setType(src.type().name());
            r.setRecordId(src.recordId());
            r.setLabel(src.label());
            s.getSources().add(r);
        });

        long t0 = System.currentTimeMillis();
        try {
            var completion = route.provider().complete(prompt, task, pc);
            s.setLatencyMs(System.currentTimeMillis() - t0);
            s.setModel(completion.model());
            s.setInputTokens(completion.inputTokens());
            s.setOutputTokens(completion.outputTokens());
            var parsed = OutputParser.parse(task, completion.text(), pc, mapper);
            s.setSummary(parsed.summary());
            s.setGaps(parsed.gaps());
            s.setUnknownRefs(parsed.unknownRefs());
            for (var p : parsed.items()) s.getItems().add(toItem(p));
            if (task == AiTask.MEDICATION_SUGGESTIONS) checkMedications(ctx, s);
            s.setStatus(AiSuggestion.Status.PENDING_REVIEW);
        } catch (AiModelProvider.ProviderUnavailableException | OutputParser.InvalidOutputException e) {
            s.setLatencyMs(System.currentTimeMillis() - t0);
            s.setStatus(AiSuggestion.Status.FAILED);
            s.setError(e.getClass().getSimpleName() + ": " + e.getMessage());
            suggestions.save(s);
            auditRequest(s, AuditOutcome.FAILURE);
            log.warn("AI {} failed via {}: {}", task, s.getRouting(), e.getMessage());
            throw e instanceof OutputParser.InvalidOutputException
                    ? new BusinessException(ErrorCode.AI_OUTPUT_INVALID, "The AI response couldn't be used. Please try again.")
                    : new BusinessException(ErrorCode.AI_UNAVAILABLE, "The AI service isn't responding. Please try again later.");
        }
        var saved = suggestions.save(s);
        auditRequest(saved, AuditOutcome.SUCCESS);
        return saved;
    }

    /** Each medication idea is mapped to catalogue products and run through the deterministic safety checks. */
    private void checkMedications(TenantContext ctx, AiSuggestion s) {
        String country = clinics.findById(ctx.clinicId()).map(c -> c.getCountryCode()).orElse(ctx.countryCode());
        for (var item : s.getItems()) {
            List<Medication> matches = medications.search(country, item.getText()).stream()
                    .filter(m -> m.getIngredients().stream().anyMatch(i -> i.getName().equals(item.getText())))
                    .sorted(Comparator.comparingInt((Medication m) -> m.getIngredients().size()).thenComparing(Medication::getBrandName))
                    .limit(4).toList();
            item.setInCatalog(!matches.isEmpty());
            for (var m : matches) {
                var o = new AiSuggestion.MedOption();
                o.setMedicationId(m.getId());
                o.setBrandName(m.getBrandName());
                o.setStrength(m.getStrength());
                o.setForm(m.getForm() == null ? null : m.getForm().name());
                item.getOptions().add(o);
            }
            if (matches.isEmpty()) continue;
            var probe = new Prescription.Item();
            probe.setId(item.getId());
            probe.setMedicationId(matches.get(0).getId());
            probe.setDisplayName(matches.get(0).getBrandName());
            probe.setIngredients(matches.get(0).getIngredients());
            probe.setVerified(true);
            var result = safety.check(country, ctx.clinicId(), s.getPatientId(), List.of(probe), null);
            item.setSafetyAlerts(result.getAlerts().stream().filter(a -> !"DEMO_DATA".equals(a.getType())).toList());
        }
    }

    // ---------------- review ----------------

    /** Doctor accepts an item. Exams become orders; medicines go to the visit's draft prescription without doses. */
    public AiSuggestion accept(TenantContext ctx, String id, String itemId, AcceptInput in) {
        var s = require(ctx, id);
        var item = pendingItem(s, itemId);
        if (item.isUnsupported() && !"POINT".equals(item.getKind())) {
            // Still allowed, but only by explicit doctor action — recorded in the audit with the flag.
            audit.record("AI_UNSUPPORTED_ITEM_ACCEPTED", "AiSuggestion", id, AuditOutcome.SUCCESS, Map.of("item", itemId));
        }
        switch (item.getKind()) {
            case "EXAM" -> {
                if (s.getVisitId() == null) throw new BusinessException(ErrorCode.VALIDATION_FAILED, "This suggestion isn't linked to a visit.");
                String name = in != null && in.testName() != null && !in.testName().isBlank() ? in.testName() : item.getText();
                var cat = ExamOrder.Category.valueOf(in != null && in.category() != null ? in.category() : item.getCategory());
                var pr = ExamOrder.Priority.valueOf(in != null && in.priority() != null ? in.priority() : item.getPriority());
                var order = orders.place(ctx, s.getVisitId(), new ExamOrderService.OrderInput(cat, name, pr, item.getRationale(), null), s.getId());
                item.setResult("ORDER:" + order.getId());
            }
            case "MEDICATION" -> {
                if (s.getVisitId() == null) throw new BusinessException(ErrorCode.VALIDATION_FAILED, "This suggestion isn't linked to a visit.");
                String medId = in != null && in.medicationId() != null ? in.medicationId()
                        : item.getOptions().isEmpty() ? null : item.getOptions().get(0).getMedicationId();
                if (medId == null || item.getOptions().stream().noneMatch(o -> o.getMedicationId().equals(medId))) {
                    throw new BusinessException(ErrorCode.VALIDATION_FAILED, "Choose one of the listed products.");
                }
                var draft = prescriptions.draftForVisit(ctx, s.getVisitId());
                var rx = prescriptions.addItem(ctx, draft.getId(), medId, s.getId());
                item.setResult("PRESCRIPTION:" + rx.getId());
            }
            default -> { /* POINT: acknowledged as reviewed, nothing is written to the record */ }
        }
        decide(ctx, s, item, AiSuggestion.Item.Decision.ACCEPTED, null);
        return suggestions.save(s);
    }

    public AiSuggestion reject(TenantContext ctx, String id, String itemId, String reason) {
        var s = require(ctx, id);
        var item = pendingItem(s, itemId);
        decide(ctx, s, item, AiSuggestion.Item.Decision.REJECTED, reason == null || reason.isBlank() ? null : reason.trim());
        return suggestions.save(s);
    }

    public AiSuggestion get(TenantContext ctx, String id) {
        var s = require(ctx, id);
        access.requirePatient(ctx, s.getPatientId());
        return s;
    }

    public List<AiSuggestion> forPatient(TenantContext ctx, String patientId, String visitId) {
        access.requirePatient(ctx, patientId);
        if (visitId != null) return suggestions.findByClinicIdAndVisitIdOrderByCreatedAtDesc(ctx.clinicId(), visitId);
        return suggestions.findTop30ByClinicIdAndPatientIdOrderByCreatedAtDesc(ctx.clinicId(), patientId);
    }

    // ---------------- helpers ----------------

    private void decide(TenantContext ctx, AiSuggestion s, AiSuggestion.Item item, AiSuggestion.Item.Decision d, String reason) {
        item.setDecision(d);
        item.setDecisionReason(reason);
        item.setDecidedBy(ctx.userId());
        item.setDecidedAt(Instant.now());
        if (s.getItems().stream().noneMatch(i -> i.getDecision() == AiSuggestion.Item.Decision.PENDING)) s.setStatus(AiSuggestion.Status.REVIEWED);
        audit.record("AI_SUGGESTION_" + d.name(), "AiSuggestion", s.getId(), AuditOutcome.SUCCESS,
                Map.of("task", s.getTask().name(), "itemKind", item.getKind(), "result", Objects.toString(item.getResult(), ""),
                        "unsupported", item.isUnsupported()));
    }

    private AiSuggestion.Item pendingItem(AiSuggestion s, String itemId) {
        var item = s.getItems().stream().filter(i -> i.getId().equals(itemId)).findFirst()
                .orElseThrow(() -> new BusinessException(ErrorCode.AI_SUGGESTION_NOT_FOUND, "Suggestion item not found."));
        if (item.getDecision() != AiSuggestion.Item.Decision.PENDING) {
            throw new BusinessException(ErrorCode.VALIDATION_FAILED, "This item has already been reviewed.");
        }
        return item;
    }

    private AiSuggestion require(TenantContext ctx, String id) {
        return suggestions.findByIdAndClinicId(id, ctx.clinicId())
                .orElseThrow(() -> new BusinessException(ErrorCode.AI_SUGGESTION_NOT_FOUND, "AI suggestion not found."));
    }

    private AiRouter.Inputs inputs(TenantContext ctx, String patientId) {
        var settings = orgs.findById(ctx.organizationId()).map(o -> o.getSettings()).orElseThrow();
        return new AiRouter.Inputs(settings.isAiEnabled(), settings.isAllowExternalAi(),
                consents.hasActive(patientId, ctx.clinicId(), ConsentType.AI_PROCESSING),
                consents.hasActive(patientId, ctx.clinicId(), ConsentType.EXTERNAL_AI_PROCESSING));
    }

    private static AiSuggestion.Item toItem(OutputParser.Item p) {
        var i = new AiSuggestion.Item();
        i.setId(UUID.randomUUID().toString());
        i.setKind(p.kind());
        i.setText(p.text());
        i.setCategory(p.category());
        i.setPriority(p.priority());
        i.setRationale(p.rationale());
        i.setSources(p.sources());
        i.setUnsupported(p.unsupported());
        return i;
    }

    private void auditRequest(AiSuggestion s, AuditOutcome outcome) {
        Map<String, Object> d = new LinkedHashMap<>();
        d.put("task", s.getTask().name());
        d.put("routing", s.getRouting());
        d.put("model", Objects.toString(s.getModel(), ""));
        d.put("promptVersion", s.getPromptVersion());
        d.put("deidentified", s.isDeidentified());
        d.put("sources", s.getSources().size());
        d.put("items", s.getItems().size());
        d.put("latencyMs", s.getLatencyMs());
        d.put("patientId", s.getPatientId());
        audit.record("AI_REQUESTED", "AiSuggestion", s.getId(), outcome, d);
    }
}
