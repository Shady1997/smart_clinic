package com.smartclinic.specialty;

import com.smartclinic.audit.AuditOutcome;
import com.smartclinic.audit.AuditService;
import com.smartclinic.authorization.TenantContext;
import com.smartclinic.common.error.BusinessException;
import com.smartclinic.common.error.ErrorCode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.util.*;
import java.util.stream.Collectors;

@Service
public class SpecialtyTemplateService {
    public static final String PLATFORM = "PLATFORM";

    public record Summary(String id, String ownerKey, String code, int version, SpecialtyTemplate.Text name, String specialtyCode,
                          boolean custom, SpecialtyTemplate.Status status) {}
    public record Ref(String ownerKey, String code, int version) {}

    private final SpecialtyTemplateRepository templates;
    private final AuditService audit;
    private final ObjectMapper mapper;

    public SpecialtyTemplateService(SpecialtyTemplateRepository templates, AuditService audit, ObjectMapper mapper) {
        this.templates = templates;
        this.audit = audit;
        this.mapper = mapper;
    }

    // ---------- use in visits ----------

    /** Latest published version per template the organization can use (its own and the platform's). */
    public List<Summary> available(String organizationId) {
        var all = templates.findByOwnerKeyInAndStatus(List.of(PLATFORM, organizationId), SpecialtyTemplate.Status.PUBLISHED);
        Map<String, SpecialtyTemplate> latest = new LinkedHashMap<>();
        for (var t : all) latest.merge(t.getOwnerKey() + "|" + t.getCode(), t, (a, b) -> a.getVersion() >= b.getVersion() ? a : b);
        Set<String> retired = templates.findByOwnerKeyIn(List.of(organizationId)).stream()
                .filter(t -> t.getStatus() == SpecialtyTemplate.Status.RETIRED).map(t -> t.getOwnerKey() + "|" + t.getCode()).collect(Collectors.toSet());
        return latest.values().stream().filter(t -> !retired.contains(t.getOwnerKey() + "|" + t.getCode()))
                .sorted(Comparator.comparing((SpecialtyTemplate t) -> !t.getOwnerKey().equals(PLATFORM)).reversed()
                        .thenComparing(t -> Objects.toString(t.getName().getEn(), t.getCode())))
                .map(SpecialtyTemplateService::summary).toList();
    }

    /** For a new visit: the organization's own template with that code first, then the platform's. */
    public Optional<SpecialtyTemplate> resolveLatest(String organizationId, String code) {
        if (code == null || code.isBlank()) return Optional.empty();
        for (String owner : List.of(organizationId, PLATFORM)) {
            var list = templates.findByOwnerKeyAndCodeOrderByVersionDesc(owner, code);
            if (list.stream().anyMatch(t -> t.getStatus() == SpecialtyTemplate.Status.RETIRED) && !owner.equals(PLATFORM)) continue;
            var found = list.stream().filter(t -> t.getStatus() == SpecialtyTemplate.Status.PUBLISHED).findFirst();
            if (found.isPresent()) return found;
        }
        return Optional.empty();
    }

    /** Exact version, used to show and validate a visit. Works for retired templates (history must still render). */
    public SpecialtyTemplate version(String organizationId, String ownerKey, String code, int version) {
        if (!PLATFORM.equals(ownerKey) && !Objects.equals(ownerKey, organizationId)) throw notFound();
        return templates.findByOwnerKeyAndCodeAndVersion(ownerKey, code, version).orElseThrow(SpecialtyTemplateService::notFound);
    }

    // ---------- organization template management (SC-074) ----------

    public List<Summary> manageable(TenantContext ctx) {
        var own = templates.findByOwnerKeyIn(List.of(ctx.organizationId())).stream().map(SpecialtyTemplateService::summary);
        var platform = available(ctx.organizationId()).stream().filter(s -> !s.custom());
        return java.util.stream.Stream.concat(own, platform)
                .sorted(Comparator.comparing(Summary::custom).reversed().thenComparing(Summary::code).thenComparing(Summary::version, Comparator.reverseOrder()))
                .toList();
    }

    public SpecialtyTemplate get(TenantContext ctx, String id) {
        var t = templates.findById(id).orElseThrow(SpecialtyTemplateService::notFound);
        if (!PLATFORM.equals(t.getOwnerKey()) && !ctx.organizationId().equals(t.getOwnerKey())) throw notFound();
        return t;
    }

    /** New organization template, empty or copied from any template the organization can see. */
    public SpecialtyTemplate create(TenantContext ctx, String code, SpecialtyTemplate.Text name, String cloneFromId) {
        String c = code == null ? "" : code.trim().toUpperCase(Locale.ROOT);
        if (!templates.findByOwnerKeyAndCodeOrderByVersionDesc(ctx.organizationId(), c).isEmpty()) {
            throw new BusinessException(ErrorCode.TEMPLATE_INVALID, "Your organization already has a template with this code.");
        }
        SpecialtyTemplate t;
        if (cloneFromId != null && !cloneFromId.isBlank()) {
            var src = get(ctx, cloneFromId);
            t = mapper.convertValue(src, SpecialtyTemplate.class);
            t.setBasedOn(src.getOwnerKey() + ":" + src.getCode() + ":v" + src.getVersion());
        } else {
            t = new SpecialtyTemplate();
        }
        t.setId(null);
        t.setVersion(1);
        t.setOwnerKey(ctx.organizationId());
        t.setOrganizationId(ctx.organizationId());
        t.setCode(c);
        if (name != null && (name.getEn() != null || name.getAr() != null)) t.setName(name);
        t.setStatus(SpecialtyTemplate.Status.DRAFT);
        t.setPublishedAt(null);
        t.setPublishedBy(null);
        t.setCreatedAt(null);
        t.setUpdatedAt(null);
        t.setCreatedBy(null);
        if (t.getSpecialtyCode() == null) t.setSpecialtyCode(c);
        if (!java.util.regex.Pattern.matches("^[A-Z][A-Z0-9_]{1,39}$", c)) {
            throw new BusinessException(ErrorCode.TEMPLATE_INVALID, "Code must be UPPER_CASE letters, digits and _.");
        }
        t = templates.insert(t);
        audit.record("TEMPLATE_CREATED", "SpecialtyTemplate", t.getId(), AuditOutcome.SUCCESS, Map.of("code", c, "basedOn", Objects.toString(t.getBasedOn(), "")));
        return t;
    }

    public SpecialtyTemplate update(TenantContext ctx, String id, SpecialtyTemplate in) {
        var t = ownDraft(ctx, id);
        t.setName(in.getName() == null ? new SpecialtyTemplate.Text() : in.getName());
        t.setSections(in.getSections() == null ? new ArrayList<>() : in.getSections());
        t.setAiGuidance(in.getAiGuidance() == null || in.getAiGuidance().isBlank() ? null : in.getAiGuidance().trim());
        if (in.getSpecialtyCode() != null && !in.getSpecialtyCode().isBlank()) t.setSpecialtyCode(in.getSpecialtyCode().trim());
        var problems = TemplateValidator.definitionProblems(t);
        // Saving a draft allows an incomplete template, but never structurally broken keys.
        var blocking = problems.stream().filter(p -> p.startsWith("Invalid") || p.startsWith("Duplicate") || p.startsWith("Field keys") || p.startsWith("Too many")).toList();
        if (!blocking.isEmpty()) throw new BusinessException(ErrorCode.TEMPLATE_INVALID, blocking.get(0), Map.of("problems", blocking));
        return templates.save(t);
    }

    public SpecialtyTemplate publish(TenantContext ctx, String id) {
        var t = ownDraft(ctx, id);
        var problems = TemplateValidator.definitionProblems(t);
        if (!problems.isEmpty()) throw new BusinessException(ErrorCode.TEMPLATE_INVALID, problems.get(0), Map.of("problems", problems));
        t.setStatus(SpecialtyTemplate.Status.PUBLISHED);
        t.setPublishedAt(Instant.now());
        t.setPublishedBy(ctx.userId());
        t = templates.save(t);
        // Re-publishing a code un-retires it.
        templates.findByOwnerKeyAndCodeOrderByVersionDesc(ctx.organizationId(), t.getCode()).stream()
                .filter(x -> x.getStatus() == SpecialtyTemplate.Status.RETIRED).forEach(x -> {
                    x.setStatus(SpecialtyTemplate.Status.PUBLISHED);
                    templates.save(x);
                });
        audit.record("TEMPLATE_PUBLISHED", "SpecialtyTemplate", id, AuditOutcome.SUCCESS, Map.of("code", t.getCode(), "version", t.getVersion()));
        return t;
    }

    /** Starts the next version as a draft copy of the latest one (published versions are never edited). */
    public SpecialtyTemplate newVersion(TenantContext ctx, String id) {
        var t = get(ctx, id);
        if (!ctx.organizationId().equals(t.getOwnerKey())) throw new BusinessException(ErrorCode.TEMPLATE_NOT_EDITABLE, "Copy a platform template to customise it.");
        var versions = templates.findByOwnerKeyAndCodeOrderByVersionDesc(ctx.organizationId(), t.getCode());
        var existingDraft = versions.stream().filter(v -> v.getStatus() == SpecialtyTemplate.Status.DRAFT).findFirst();
        if (existingDraft.isPresent()) return existingDraft.get();
        var latest = versions.get(0);
        var next = mapper.convertValue(latest, SpecialtyTemplate.class);
        next.setId(null);
        next.setVersion(latest.getVersion() + 1);
        next.setStatus(SpecialtyTemplate.Status.DRAFT);
        next.setPublishedAt(null);
        next.setPublishedBy(null);
        next.setCreatedAt(null);
        next.setUpdatedAt(null);
        next.setCreatedBy(null);
        next.setBasedOn(latest.getOwnerKey() + ":" + latest.getCode() + ":v" + latest.getVersion());
        return templates.insert(next);
    }

    /** Stops offering the template for new visits. Visits already recorded with it still display it. */
    public void retire(TenantContext ctx, String id) {
        var t = get(ctx, id);
        if (!ctx.organizationId().equals(t.getOwnerKey())) throw new BusinessException(ErrorCode.TEMPLATE_NOT_EDITABLE, "Platform templates can't be retired.");
        templates.findByOwnerKeyAndCodeOrderByVersionDesc(ctx.organizationId(), t.getCode()).stream()
                .filter(x -> x.getStatus() == SpecialtyTemplate.Status.PUBLISHED).forEach(x -> {
                    x.setStatus(SpecialtyTemplate.Status.RETIRED);
                    templates.save(x);
                });
        audit.record("TEMPLATE_RETIRED", "SpecialtyTemplate", id, AuditOutcome.SUCCESS, Map.of("code", t.getCode()));
    }

    public void discardDraft(TenantContext ctx, String id) {
        var t = ownDraft(ctx, id);
        templates.delete(t);
        audit.record("TEMPLATE_DRAFT_DISCARDED", "SpecialtyTemplate", id, AuditOutcome.SUCCESS, Map.of("code", t.getCode()));
    }

    private SpecialtyTemplate ownDraft(TenantContext ctx, String id) {
        var t = get(ctx, id);
        if (!ctx.organizationId().equals(t.getOwnerKey()) || t.getStatus() != SpecialtyTemplate.Status.DRAFT) {
            throw new BusinessException(ErrorCode.TEMPLATE_NOT_EDITABLE, "Only your organization's draft templates can be edited. Start a new version instead.");
        }
        return t;
    }

    static Summary summary(SpecialtyTemplate t) {
        return new Summary(t.getId(), t.getOwnerKey(), t.getCode(), t.getVersion(), t.getName(), t.getSpecialtyCode(),
                !PLATFORM.equals(t.getOwnerKey()), t.getStatus());
    }

    private static BusinessException notFound() { return new BusinessException(ErrorCode.TEMPLATE_NOT_FOUND, "Template not found."); }
}
