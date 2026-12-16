package com.smartclinic.website;

import com.smartclinic.audit.AuditOutcome;
import com.smartclinic.audit.AuditService;
import com.smartclinic.authorization.TenantContext;
import com.smartclinic.catalog.ServiceItem;
import com.smartclinic.catalog.ServiceItemRepository;
import com.smartclinic.common.crypto.Tokens;
import com.smartclinic.common.error.BusinessException;
import com.smartclinic.common.error.ErrorCode;
import com.smartclinic.profiles.ClinicProfile;
import com.smartclinic.surveys.SurveyService;
import com.smartclinic.tenancy.repo.ClinicRepository;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.stereotype.Service;

import javax.naming.directory.InitialDirContext;
import java.time.Instant;
import java.util.*;

@Service
public class WebsiteService {
    public record SettingsInput(String primaryColor, String heroTitle, String seoTitle, String seoDescription, Boolean showPrices,
                                Boolean showReviews, Boolean showAssistant, String customDomain) {}
    public record PublicService(String code, String name, String nameAr, String category, Long priceMinor) {}
    public record PublicSite(String slug, String primaryColor, String heroTitle, String seoTitle, String seoDescription, boolean showAssistant, boolean showPrices,
                             List<PublicService> services, SurveyService.PublicReviews reviews, String currency) {}

    private final MongoTemplate mongo;
    private final ServiceItemRepository services;
    private final SurveyService surveys;
    private final ClinicRepository clinics;
    private final AuditService audit;

    public WebsiteService(MongoTemplate mongo, ServiceItemRepository services, SurveyService surveys, ClinicRepository clinics, AuditService audit) {
        this.mongo = mongo;
        this.services = services;
        this.surveys = surveys;
        this.clinics = clinics;
        this.audit = audit;
    }

    public ClinicWebsite get(TenantContext ctx) {
        ClinicWebsite w = mongo.findById(ctx.clinicId(), ClinicWebsite.class);
        if (w == null) {
            w = new ClinicWebsite();
            w.setClinicId(ctx.clinicId());
            w.setOrganizationId(ctx.organizationId());
        }
        return w;
    }

    public ClinicWebsite save(TenantContext ctx, SettingsInput in) {
        ClinicWebsite w = get(ctx);
        String color = in.primaryColor() == null || in.primaryColor().isBlank() ? null : in.primaryColor().trim();
        if (color != null && !color.matches("#[0-9a-fA-F]{6}")) throw invalid("Choose a colour like #0B6E99.");
        w.setPrimaryColor(color);
        w.setHeroTitle(clip(in.heroTitle(), 120));
        w.setSeoTitle(clip(in.seoTitle(), 70));
        w.setSeoDescription(clip(in.seoDescription(), 160));
        w.setShowPrices(Boolean.TRUE.equals(in.showPrices()));
        w.setShowReviews(in.showReviews() == null || in.showReviews());
        w.setShowAssistant(in.showAssistant() == null || in.showAssistant());
        String domain = normalizeDomain(in.customDomain());
        if (!Objects.equals(domain, w.getCustomDomain())) {
            w.setCustomDomain(domain);
            w.setDomainVerified(false);
            w.setDomainVerifiedAt(null);
            w.setDomainToken(domain == null ? null : "sc-" + Tokens.newToken().substring(0, 24));
        }
        w.setUpdatedAt(Instant.now());
        try {
            w = mongo.save(w);
        } catch (DuplicateKeyException e) {
            throw invalid("This domain is already used by another clinic.");
        }
        audit.record("WEBSITE_UPDATED", "ClinicWebsite", ctx.clinicId(), AuditOutcome.SUCCESS, Map.of("domain", Objects.toString(domain, "")));
        return w;
    }

    /** Checks the DNS TXT record _smartclinic.<domain> for the clinic's token. */
    public ClinicWebsite verifyDomain(TenantContext ctx) {
        ClinicWebsite w = get(ctx);
        if (w.getCustomDomain() == null) throw invalid("Enter your domain first.");
        List<String> txt = txtRecords("_smartclinic." + w.getCustomDomain());
        if (txt.stream().noneMatch(t -> t.contains(w.getDomainToken()))) {
            throw invalid("The DNS record was not found yet. Add the TXT record, wait a few minutes and try again.");
        }
        w.setDomainVerified(true);
        w.setDomainVerifiedAt(Instant.now());
        audit.record("WEBSITE_DOMAIN_VERIFIED", "ClinicWebsite", ctx.clinicId(), AuditOutcome.SUCCESS, Map.of("domain", w.getCustomDomain()));
        return mongo.save(w);
    }

    public PublicSite publicSite(String slug) {
        ClinicProfile p = profileBySlug(slug);
        ClinicWebsite w = mongo.findById(p.getClinicId(), ClinicWebsite.class);
        if (w == null) w = new ClinicWebsite();
        String currency = clinics.findById(p.getClinicId()).map(c -> c.getCurrency()).orElse(null);
        List<PublicService> list = services.findByClinicIdOrderByCategoryAscNameAsc(p.getClinicId()).stream().filter(ServiceItem::isActive)
                .map(s -> new PublicService(s.getCode(), s.getName(), s.getNameAr(), s.getCategory(), null)).toList();
        boolean prices = w.isShowPrices();
        if (prices) {
            list = services.findByClinicIdOrderByCategoryAscNameAsc(p.getClinicId()).stream().filter(ServiceItem::isActive)
                    .map(s -> new PublicService(s.getCode(), s.getName(), s.getNameAr(), s.getCategory(), s.getPriceMinor())).toList();
        }
        return new PublicSite(p.getSlug(), w.getPrimaryColor(), w.getHeroTitle(), w.getSeoTitle(), w.getSeoDescription(), w.isShowAssistant(), prices,
                list, w.isShowReviews() ? surveys.publicReviews(p.getClinicId()) : null, currency);
    }

    /** For own domains: which clinic's site is at this host name (only verified domains). */
    public Optional<String> slugForHost(String host) {
        String domain = normalizeDomain(host);
        if (domain == null) return Optional.empty();
        ClinicWebsite w = mongo.findOne(new Query(Criteria.where("customDomain").in(domain, domain.startsWith("www.") ? domain.substring(4) : "www." + domain)
                .and("domainVerified").is(true)), ClinicWebsite.class);
        if (w == null) return Optional.empty();
        ClinicProfile p = mongo.findOne(new Query(Criteria.where("clinicId").is(w.getClinicId())), ClinicProfile.class);
        return p == null || p.getPublished() == null ? Optional.empty() : Optional.ofNullable(p.getSlug());
    }

    public ClinicProfile profileBySlug(String slug) {
        ClinicProfile p = slug == null ? null : mongo.findOne(new Query(Criteria.where("slug").is(slug.trim().toLowerCase(Locale.ROOT))), ClinicProfile.class);
        if (p == null || p.getPublished() == null) throw new BusinessException(ErrorCode.CLINIC_NOT_FOUND, "Clinic not found.");
        return p;
    }

    static String normalizeDomain(String d) {
        if (d == null || d.isBlank()) return null;
        String v = d.trim().toLowerCase(Locale.ROOT).replaceFirst("^https?://", "");
        int slash = v.indexOf('/');
        if (slash >= 0) v = v.substring(0, slash);
        int colon = v.indexOf(':');
        if (colon >= 0) v = v.substring(0, colon);
        if (!v.matches("([a-z0-9]([a-z0-9-]{0,61}[a-z0-9])?\\.)+[a-z]{2,}")) throw invalid("Enter a domain like www.myclinic.com.");
        return v;
    }

    static List<String> txtRecords(String name) {
        try {
            var env = new Hashtable<String, String>();
            env.put("java.naming.factory.initial", "com.sun.jndi.dns.DnsContextFactory");
            var attrs = new InitialDirContext(env).getAttributes(name, new String[]{"TXT"});
            var a = attrs.get("TXT");
            List<String> out = new ArrayList<>();
            if (a != null) for (int i = 0; i < a.size(); i++) out.add(String.valueOf(a.get(i)).replace("\"", ""));
            return out;
        } catch (Exception e) {
            return List.of();
        }
    }

    private static String clip(String s, int max) {
        if (s == null || s.isBlank()) return null;
        String t = s.strip();
        if (t.length() > max) throw invalid("Some text is too long. Shorten it and try again.");
        return t;
    }

    static BusinessException invalid(String m) { return new BusinessException(ErrorCode.VALIDATION_FAILED, m); }
}
