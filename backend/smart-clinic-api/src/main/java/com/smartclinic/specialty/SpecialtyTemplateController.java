package com.smartclinic.specialty;

import com.smartclinic.authorization.Permission;
import com.smartclinic.authorization.RequiresPermission;
import com.smartclinic.authorization.TenantContexts;
import com.smartclinic.common.api.ApiResponse;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/v1/specialty-templates")
public class SpecialtyTemplateController {
    public record CreateRequest(String code, SpecialtyTemplate.Text name, String cloneFromId) {}

    private final SpecialtyTemplateService templates;

    public SpecialtyTemplateController(SpecialtyTemplateService templates) { this.templates = templates; }

    /** Templates that can be used for new visits in this organization. */
    @GetMapping
    @RequiresPermission(Permission.MEDICAL_HISTORY_VIEW)
    public ApiResponse<List<SpecialtyTemplateService.Summary>> available() {
        return ApiResponse.ok(templates.available(TenantContexts.require().organizationId()));
    }

    /** A specific version — how visits recorded with it are displayed. */
    @GetMapping("/{ownerKey}/{code}/versions/{version}")
    @RequiresPermission(Permission.MEDICAL_HISTORY_VIEW)
    public ApiResponse<SpecialtyTemplate> version(@PathVariable String ownerKey, @PathVariable String code, @PathVariable int version) {
        return ApiResponse.ok(templates.version(TenantContexts.require().organizationId(), ownerKey, code, version));
    }

    // ---- management (organization owners/admins) ----

    @GetMapping("/manage")
    @RequiresPermission(Permission.ORG_SETTINGS_UPDATE)
    public ApiResponse<List<SpecialtyTemplateService.Summary>> manageable() {
        return ApiResponse.ok(templates.manageable(TenantContexts.require()));
    }

    @GetMapping("/manage/{id}")
    @RequiresPermission(Permission.ORG_SETTINGS_UPDATE)
    public ApiResponse<SpecialtyTemplate> get(@PathVariable String id) {
        return ApiResponse.ok(templates.get(TenantContexts.require(), id));
    }

    @PostMapping("/manage")
    @RequiresPermission(Permission.ORG_SETTINGS_UPDATE)
    public ApiResponse<SpecialtyTemplate> create(@RequestBody CreateRequest r) {
        return ApiResponse.ok(templates.create(TenantContexts.require(), r.code(), r.name(), r.cloneFromId()));
    }

    @PutMapping("/manage/{id}")
    @RequiresPermission(Permission.ORG_SETTINGS_UPDATE)
    public ApiResponse<SpecialtyTemplate> update(@PathVariable String id, @RequestBody SpecialtyTemplate body) {
        return ApiResponse.ok(templates.update(TenantContexts.require(), id, body));
    }

    @PostMapping("/manage/{id}/publish")
    @RequiresPermission(Permission.ORG_SETTINGS_UPDATE)
    public ApiResponse<SpecialtyTemplate> publish(@PathVariable String id) {
        return ApiResponse.ok(templates.publish(TenantContexts.require(), id));
    }

    @PostMapping("/manage/{id}/new-version")
    @RequiresPermission(Permission.ORG_SETTINGS_UPDATE)
    public ApiResponse<SpecialtyTemplate> newVersion(@PathVariable String id) {
        return ApiResponse.ok(templates.newVersion(TenantContexts.require(), id));
    }

    @PostMapping("/manage/{id}/retire")
    @RequiresPermission(Permission.ORG_SETTINGS_UPDATE)
    public ApiResponse<Map<String, Boolean>> retire(@PathVariable String id) {
        templates.retire(TenantContexts.require(), id);
        return ApiResponse.ok(Map.of("retired", true));
    }

    @DeleteMapping("/manage/{id}")
    @RequiresPermission(Permission.ORG_SETTINGS_UPDATE)
    public ApiResponse<Map<String, Boolean>> discard(@PathVariable String id) {
        templates.discardDraft(TenantContexts.require(), id);
        return ApiResponse.ok(Map.of("discarded", true));
    }
}
