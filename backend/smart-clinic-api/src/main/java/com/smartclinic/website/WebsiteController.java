package com.smartclinic.website;

import com.smartclinic.audit.AuditOutcome;
import com.smartclinic.audit.AuditService;
import com.smartclinic.authorization.Permission;
import com.smartclinic.authorization.RequiresPermission;
import com.smartclinic.authorization.TenantContexts;
import com.smartclinic.catalog.ServiceItemRepository;
import com.smartclinic.common.api.ApiResponse;
import com.smartclinic.common.error.BusinessException;
import com.smartclinic.common.error.ErrorCode;
import com.smartclinic.common.model.Digits;
import com.smartclinic.profiles.ProfileService;
import com.smartclinic.tasks.StaffTask;
import com.smartclinic.tasks.StaffTaskService;
import org.springframework.web.bind.annotation.*;

import java.time.Duration;
import java.time.Instant;
import java.util.Map;

@RestController
public class WebsiteController {
    public record AssistantRequest(String message, String name, String phone) {}

    private final WebsiteService websites;
    private final ProfileService profiles;
    private final ServiceItemRepository services;
    private final StaffTaskService tasks;
    private final AuditService audit;

    public WebsiteController(WebsiteService websites, ProfileService profiles, ServiceItemRepository services, StaffTaskService tasks, AuditService audit) {
        this.websites = websites;
        this.profiles = profiles;
        this.services = services;
        this.tasks = tasks;
        this.audit = audit;
    }

    @GetMapping("/api/v1/website")
    @RequiresPermission(Permission.CLINIC_SETTINGS_UPDATE)
    public ApiResponse<ClinicWebsite> get() { return ApiResponse.ok(websites.get(TenantContexts.requireClinic())); }

    @PutMapping("/api/v1/website")
    @RequiresPermission(Permission.CLINIC_SETTINGS_UPDATE)
    public ApiResponse<ClinicWebsite> save(@RequestBody WebsiteService.SettingsInput in) { return ApiResponse.ok(websites.save(TenantContexts.requireClinic(), in)); }

    @PostMapping("/api/v1/website/verify-domain")
    @RequiresPermission(Permission.CLINIC_SETTINGS_UPDATE)
    public ApiResponse<ClinicWebsite> verify() { return ApiResponse.ok(websites.verifyDomain(TenantContexts.requireClinic())); }

    @GetMapping("/api/v1/public/sites/{slug}")
    public ApiResponse<WebsiteService.PublicSite> site(@PathVariable String slug) { return ApiResponse.ok(websites.publicSite(slug)); }

    @GetMapping("/api/v1/public/sites/by-host")
    public ApiResponse<String> byHost(@RequestParam String host) { return ApiResponse.ok(websites.slugForHost(host).orElse(null)); }

    /** The website assistant. With a phone number it records a call-back request for reception instead of answering. */
    @PostMapping("/api/v1/public/sites/{slug}/assistant")
    public ApiResponse<Receptionist.Reply> assistant(@PathVariable String slug, @RequestBody AssistantRequest r) {
        var profile = websites.profileBySlug(slug);
        var page = profiles.publicPage(slug);
        var site = websites.publicSite(slug);
        if (!site.showAssistant()) throw new BusinessException(ErrorCode.VALIDATION_FAILED, "The assistant is switched off for this clinic.");
        String message = r.message() == null ? "" : r.message().strip();
        if (message.length() > 500) message = message.substring(0, 500);
        boolean ar = Receptionist.arabic(message) || Receptionist.arabic(r.name());
        if (r.phone() != null && !r.phone().isBlank()) {
            String phone = Digits.toAscii(r.phone()).replaceAll("[^0-9+]", "");
            if (phone.replace("+", "").length() < 9) throw new BusinessException(ErrorCode.VALIDATION_FAILED, "Enter a mobile number we can call.");
            String name = r.name() == null || r.name().isBlank() ? null : r.name().strip().length() > 80 ? r.name().strip().substring(0, 80) : r.name().strip();
            tasks.system(org(profile), profile.getClinicId(), StaffTask.Source.WEBSITE_ASSISTANT,
                    "Call back " + (name == null ? "a website visitor" : name), message.isEmpty() ? null : "Asked on the website: " + message,
                    null, name, Instant.now().plus(Duration.ofHours(4)), StaffTask.Priority.HIGH, null, phone);
            audit.recordScoped(null, org(profile), profile.getClinicId(), "WEBSITE_CALLBACK_REQUESTED", "Clinic", profile.getClinicId(), AuditOutcome.SUCCESS, Map.of());
            return ApiResponse.ok(new Receptionist.Reply(Receptionist.Intent.UNKNOWN, ar ? "شكرًا! سيتصل بك فريق العيادة قريبًا." : "Thank you! The clinic team will call you soon.",
                    Receptionist.Action.NONE, java.util.List.of()));
        }
        var reply = Receptionist.answer(message, page, services.findByClinicIdOrderByCategoryAscNameAsc(profile.getClinicId()), site.showPrices());
        if (reply.intent() == Receptionist.Intent.UNKNOWN && knowledge != null) {
            // Questions the rules don't cover can be answered from the clinic's published patient FAQ (never medical ones).
            var faq = knowledge.answer(org(profile), profile.getClinicId(), message);
            if (faq.isPresent()) return ApiResponse.ok(new Receptionist.Reply(Receptionist.Intent.FAQ, faq.get().title() + "\n" + faq.get().body(),
                    Receptionist.Action.NONE, reply.suggestions()));
        }
        return ApiResponse.ok(reply);
    }

    @GetMapping("/api/v1/public/sites/{slug}/faq")
    public ApiResponse<java.util.List<com.smartclinic.knowledge.KnowledgeService.Faq>> faq(@PathVariable String slug) {
        var profile = websites.profileBySlug(slug);
        return ApiResponse.ok(knowledge == null ? java.util.List.of() : knowledge.faq(org(profile), profile.getClinicId()));
    }

    private com.smartclinic.knowledge.KnowledgeService knowledge;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    void setKnowledge(com.smartclinic.knowledge.KnowledgeService k) { this.knowledge = k; }

    private static String org(com.smartclinic.profiles.ClinicProfile p) { return p.getOrganizationId(); }
}
