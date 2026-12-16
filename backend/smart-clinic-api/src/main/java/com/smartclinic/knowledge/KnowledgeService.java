package com.smartclinic.knowledge;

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

import java.text.Normalizer;
import java.util.*;
import java.util.stream.Collectors;

@Service
public class KnowledgeService {
    public record ArticleInput(String title, String body, List<String> tags, KnowledgeArticle.Audience audience, Boolean allClinics,
                               Boolean published, Integer sortOrder) {}
    public record Faq(String title, String body) {}

    private final MongoTemplate mongo;
    private final ClinicalAccess names;
    private final AuditService audit;

    public KnowledgeService(MongoTemplate mongo, ClinicalAccess names, AuditService audit) {
        this.mongo = mongo;
        this.names = names;
        this.audit = audit;
    }

    /** Everything staff of this clinic can read, optionally filtered by words. */
    public List<KnowledgeArticle> list(TenantContext ctx, String q, KnowledgeArticle.Audience audience, boolean includeDrafts) {
        Criteria c = visible(ctx.organizationId(), ctx.clinicId());
        if (audience != null) c = c.and("audience").is(audience);
        if (!includeDrafts) c = c.and("published").is(true);
        List<KnowledgeArticle> all = mongo.find(new Query(c).with(Sort.by("sortOrder", "title")).limit(1000), KnowledgeArticle.class);
        if (q == null || q.isBlank()) return all;
        List<String> words = words(q);
        return all.stream().map(a -> Map.entry(a, score(a, words))).filter(e -> e.getValue() > 0)
                .sorted((x, y) -> y.getValue() - x.getValue()).map(Map.Entry::getKey).toList();
    }

    public KnowledgeArticle save(TenantContext ctx, String id, ArticleInput in) {
        KnowledgeArticle a = id == null ? new KnowledgeArticle() : require(ctx, id);
        String title = in == null || in.title() == null ? "" : in.title().strip();
        String body = in == null || in.body() == null ? "" : in.body().strip();
        if (title.isEmpty() || title.length() > 200) throw invalid("Write a title (up to 200 characters).");
        if (body.isEmpty() || body.length() > 20000) throw invalid("Write the text (up to 20,000 characters).");
        a.setOrganizationId(ctx.organizationId());
        a.setClinicId(Boolean.TRUE.equals(in.allClinics()) ? null : ctx.clinicId());
        a.setTitle(title);
        a.setBody(body);
        a.setTags(in.tags() == null ? List.of() : in.tags().stream().filter(Objects::nonNull).map(String::strip).filter(s -> !s.isEmpty() && s.length() <= 40).distinct().limit(15).toList());
        a.setAudience(in.audience() == null ? KnowledgeArticle.Audience.STAFF : in.audience());
        a.setPublished(in.published() == null || in.published());
        a.setSortOrder(in.sortOrder() == null ? 0 : in.sortOrder());
        a.setUpdatedByName(names.displayName(ctx.userId()));
        a = mongo.save(a);
        audit.record(id == null ? "KNOWLEDGE_ARTICLE_CREATED" : "KNOWLEDGE_ARTICLE_UPDATED", "KnowledgeArticle", a.getId(), AuditOutcome.SUCCESS, Map.of());
        return a;
    }

    public void delete(TenantContext ctx, String id) {
        mongo.remove(require(ctx, id));
        audit.record("KNOWLEDGE_ARTICLE_DELETED", "KnowledgeArticle", id, AuditOutcome.SUCCESS, Map.of());
    }

    /** Published patient questions for the clinic website. */
    public List<Faq> faq(String organizationId, String clinicId) {
        return mongo.find(new Query(visible(organizationId, clinicId).and("audience").is(KnowledgeArticle.Audience.PATIENTS).and("published").is(true))
                .with(Sort.by("sortOrder", "title")).limit(100), KnowledgeArticle.class).stream().map(a -> new Faq(a.getTitle(), a.getBody())).toList();
    }

    /** The best patient-facing answer for a website question, if one matches well enough. */
    public Optional<Faq> answer(String organizationId, String clinicId, String question) {
        List<String> words = words(question);
        if (words.isEmpty()) return Optional.empty();
        return mongo.find(new Query(visible(organizationId, clinicId).and("audience").is(KnowledgeArticle.Audience.PATIENTS).and("published").is(true)).limit(300),
                        KnowledgeArticle.class).stream()
                .map(a -> Map.entry(a, score(a, words))).filter(e -> e.getValue() >= 3).max(Comparator.comparingInt(Map.Entry::getValue))
                .map(e -> new Faq(e.getKey().getTitle(), e.getKey().getBody().length() > 600 ? e.getKey().getBody().substring(0, 600) + "…" : e.getKey().getBody()));
    }

    /** Title words count 3, tags 2, body 1. */
    static int score(KnowledgeArticle a, List<String> words) {
        Set<String> title = new HashSet<>(words(a.getTitle())), body = new HashSet<>(words(a.getBody()));
        Set<String> tags = a.getTags().stream().flatMap(t -> words(t).stream()).collect(Collectors.toSet());
        int s = 0;
        for (String w : words) s += (title.contains(w) ? 3 : 0) + (tags.contains(w) ? 2 : 0) + (body.contains(w) ? 1 : 0);
        return s;
    }

    static final Set<String> STOP = Set.of("the", "and", "for", "you", "your", "are", "can", "what", "how", "when", "does", "with", "have",
            "هل", "ما", "ماذا", "كيف", "متى", "في", "من", "على", "عن", "الى", "إلى", "انا", "أنا", "يوجد", "عندكم");

    /** Arabic "the" with the prepositions joined to it: wal-, bil-, kal-, fal-, lil-, al-. */
    static final List<String> PREFIXES = List.of("وال", "بال", "كال", "فال", "لل", "ال");

    /** Lowercase words of 3+ letters; Arabic without diacritics and with one form of alef, yaa and taa marbuta. */
    static List<String> words(String s) {
        if (s == null) return List.of();
        String n = Normalizer.normalize(s.toLowerCase(Locale.ROOT), Normalizer.Form.NFKC)
                .replaceAll("[\\u064B-\\u0652\\u0640]", "").replaceAll("[أإآ]", "ا").replace('ى', 'ي').replace('ة', 'ه');
        List<String> out = new ArrayList<>();
        for (String w : n.split("[^\\p{L}\\p{Nd}]+")) {
            String x = w;
            for (String pre : PREFIXES) if (x.startsWith(pre) && x.length() - pre.length() >= 3) { x = x.substring(pre.length()); break; }
            if (x.length() >= 3 && !STOP.contains(w) && !STOP.contains(x)) out.add(x);
        }
        return out.stream().distinct().toList();
    }

    private static Criteria visible(String organizationId, String clinicId) {
        return Criteria.where("organizationId").is(organizationId).orOperator(Criteria.where("clinicId").is(clinicId), Criteria.where("clinicId").isNull());
    }

    private KnowledgeArticle require(TenantContext ctx, String id) {
        var a = mongo.findOne(new Query(Criteria.where("_id").is(id).and("organizationId").is(ctx.organizationId())), KnowledgeArticle.class);
        if (a == null || (a.getClinicId() != null && !a.getClinicId().equals(ctx.clinicId()))) {
            throw new BusinessException(ErrorCode.RECORD_NOT_FOUND, "This article was not found.");
        }
        return a;
    }

    private static BusinessException invalid(String m) { return new BusinessException(ErrorCode.VALIDATION_FAILED, m); }
}
