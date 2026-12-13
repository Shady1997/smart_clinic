package com.smartclinic.ai.scribe;

import com.smartclinic.ai.AiTask;
import com.smartclinic.ai.context.PatientContext;
import com.smartclinic.ai.context.PatientContextBuilder;
import com.smartclinic.ai.provider.AiModelProvider;
import com.smartclinic.ai.provider.OutputParser;
import com.smartclinic.ai.provider.PromptLibrary;
import com.smartclinic.ai.service.AiRouter;
import com.smartclinic.audit.AuditOutcome;
import com.smartclinic.audit.AuditService;
import com.smartclinic.authorization.TenantContext;
import com.smartclinic.billing.Entitlements;
import com.smartclinic.clinical.domain.MedicalVisit;
import com.smartclinic.clinical.domain.VisitStatus;
import com.smartclinic.clinical.service.ClinicalAccess;
import com.smartclinic.clinical.service.VisitService;
import com.smartclinic.common.error.BusinessException;
import com.smartclinic.common.error.ErrorCode;
import com.smartclinic.common.ratelimit.AttemptLimiter;
import com.smartclinic.config.AppProperties;
import com.smartclinic.patients.consent.ConsentService;
import com.smartclinic.patients.consent.ConsentType;
import com.smartclinic.tenancy.repo.OrganizationRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Service;
import tools.jackson.databind.ObjectMapper;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Visit scribe: the conversation in the room (recorded with the patient's agreement and turned into text by the
 * clinic's own speech service) becomes a draft note — complaint, history, findings, impression, plan, possible
 * diagnoses with ICD-10 codes, questions still to ask and medicine ideas. The doctor applies what is right;
 * nothing changes in the record by itself. Only the clinic's own model is used (a conversation can't be reliably
 * de-identified for an outside service), and the conversation text is not stored.
 */
@Service
public class ScribeService {
    static final int MAX_CHARS = 30_000;
    static final Set<String> PARTS = Set.of("chiefComplaint", "subjective", "objective", "assessment", "plan", "diagnoses", "questions", "medications");
    private static final Logger log = LoggerFactory.getLogger(ScribeService.class);

    private final List<AiModelProvider> providers;
    private final PatientContextBuilder contexts;
    private final OrganizationRepository orgs;
    private final ConsentService consents;
    private final VisitService visits;
    private final ClinicalAccess access;
    private final AttemptLimiter limiter;
    private final AuditService audit;
    private final ObjectMapper mapper;
    private final ScribeRecordRepository records;
    private final ObjectProvider<Entitlements> entitlements;
    private final int perHour;

    public ScribeService(List<AiModelProvider> providers, PatientContextBuilder contexts, OrganizationRepository orgs, ConsentService consents,
                         VisitService visits, ClinicalAccess access, AttemptLimiter limiter, AuditService audit, ObjectMapper mapper,
                         ScribeRecordRepository records, ObjectProvider<Entitlements> entitlements, AppProperties props) {
        this.providers = providers;
        this.contexts = contexts;
        this.orgs = orgs;
        this.consents = consents;
        this.visits = visits;
        this.access = access;
        this.limiter = limiter;
        this.audit = audit;
        this.mapper = mapper;
        this.records = records;
        this.entitlements = entitlements;
        this.perHour = props.ai() == null ? 60 : props.ai().requestsPerHour();
    }

    public ScribeResult draft(TenantContext ctx, String visitId, String transcript, String language) {
        MedicalVisit visit = visits.get(ctx, visitId);
        access.requirePatient(ctx, visit.getPatientId());
        if (visit.getStatus() != VisitStatus.DRAFT) {
            throw new BusinessException(ErrorCode.VALIDATION_FAILED, "The scribe works on visits that are still open (draft).");
        }
        String text = transcript == null ? "" : transcript.strip();
        if (text.length() < 20) throw new BusinessException(ErrorCode.VALIDATION_FAILED, "Record or type more of the conversation first.");
        if (text.length() > MAX_CHARS) throw new BusinessException(ErrorCode.VALIDATION_FAILED, "The conversation is too long for one note. Keep it under 30,000 characters.");

        String limitKey = "ai:" + ctx.userId();
        if (limiter.isBlocked(limitKey, perHour)) {
            throw new BusinessException(ErrorCode.AI_RATE_LIMITED, "You've reached the hourly limit for AI requests. Try again later.");
        }
        var settings = orgs.findById(ctx.organizationId()).map(o -> o.getSettings()).orElseThrow();
        var route = AiRouter.route(providers, new AiRouter.Inputs(settings.isAiEnabled(), settings.isAllowExternalAi(),
                consents.hasActive(visit.getPatientId(), ctx.clinicId(), ConsentType.AI_PROCESSING),
                consents.hasActive(visit.getPatientId(), ctx.clinicId(), ConsentType.EXTERNAL_AI_PROCESSING)));
        if (route.deidentify()) {
            throw new BusinessException(ErrorCode.AI_UNAVAILABLE,
                    "The visit scribe works only with the clinic's own AI model, because a conversation can't be reliably made anonymous.");
        }
        Entitlements e = entitlements.getIfAvailable();
        if (e != null) e.consumeAi(ctx.organizationId());
        limiter.recordFailure(limitKey, Duration.ofHours(1));

        PatientContext base = contexts.build(ctx.organizationId(), ctx.clinicId(), visit.getPatientId(), visit, language, false);
        List<PatientContext.Source> sources = new ArrayList<>(base.sources());
        sources.add(new PatientContext.Source("T", PatientContext.SourceType.TRANSCRIPT, null, "Conversation", text));
        PatientContext pc = new PatientContext(base.ageText(), base.sex(), base.language(), false, base.specialtyGuidance(), List.copyOf(sources));
        var prompt = PromptLibrary.build(AiTask.VISIT_SCRIBE, pc);

        var rec = new ScribeRecord();
        rec.setOrganizationId(ctx.organizationId());
        rec.setClinicId(ctx.clinicId());
        rec.setPatientId(visit.getPatientId());
        rec.setVisitId(visitId);
        rec.setRequestedBy(ctx.userId());
        rec.setRouting(route.provider().location().name());
        rec.setModel(route.provider().modelName());
        rec.setPromptVersion(prompt.versionTag());
        rec.setTranscriptChars(text.length());
        rec.setCreatedAt(Instant.now());
        rec = records.save(rec);

        long t0 = System.currentTimeMillis();
        try {
            var completion = route.provider().complete(prompt, AiTask.VISIT_SCRIBE, pc);
            boolean demo = route.provider().location() == AiModelProvider.Location.DEMO;
            ScribeResult result = ScribeParser.parse(completion.text(), mapper, rec.getId(), completion.model(), demo);
            rec.setModel(completion.model());
            rec.setLatencyMs(System.currentTimeMillis() - t0);
            rec.setResult(result);
            records.save(rec);
            audit.record("AI_SCRIBE_DRAFTED", "VISIT", visitId, AuditOutcome.SUCCESS,
                    Map.of("scribeId", rec.getId(), "model", rec.getModel(), "prompt", rec.getPromptVersion(), "chars", text.length()));
            return result;
        } catch (AiModelProvider.ProviderUnavailableException | OutputParser.InvalidOutputException ex) {
            rec.setLatencyMs(System.currentTimeMillis() - t0);
            rec.setError(ex.getClass().getSimpleName() + ": " + ex.getMessage());
            records.save(rec);
            audit.record("AI_SCRIBE_DRAFTED", "VISIT", visitId, AuditOutcome.FAILURE, Map.of("scribeId", rec.getId()));
            log.warn("AI scribe failed via {}: {}", rec.getRouting(), ex.getMessage());
            throw ex instanceof OutputParser.InvalidOutputException
                    ? new BusinessException(ErrorCode.AI_OUTPUT_INVALID, "The AI response couldn't be used. Please try again.")
                    : new BusinessException(ErrorCode.AI_UNAVAILABLE, "The AI service isn't responding. Please try again later.");
        }
    }

    /** Records which parts of the draft the doctor put into the visit (for the AI audit trail). */
    public void applied(TenantContext ctx, String scribeId, List<String> parts) {
        ScribeRecord rec = records.findByIdAndClinicId(scribeId, ctx.clinicId())
                .orElseThrow(() -> new BusinessException(ErrorCode.RECORD_NOT_FOUND, "Scribe draft not found."));
        List<String> ok = parts == null ? List.of() : parts.stream().filter(PARTS::contains).distinct().toList();
        ok.forEach(p -> { if (!rec.getApplied().contains(p)) rec.getApplied().add(p); });
        records.save(rec);
        audit.record("AI_SCRIBE_APPLIED", "VISIT", rec.getVisitId(), AuditOutcome.SUCCESS, Map.of("scribeId", scribeId, "parts", ok));
    }
}
