package com.smartclinic.knowledge;

import com.smartclinic.authorization.Permission;
import com.smartclinic.authorization.RequiresPermission;
import com.smartclinic.authorization.TenantContexts;
import com.smartclinic.common.api.ApiResponse;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/v1/knowledge")
public class KnowledgeController {
    private final KnowledgeService service;

    public KnowledgeController(KnowledgeService service) { this.service = service; }

    @GetMapping
    @RequiresPermission(Permission.APPOINTMENT_VIEW)
    public ApiResponse<List<KnowledgeArticle>> list(@RequestParam(required = false) String q, @RequestParam(required = false) KnowledgeArticle.Audience audience,
                                                    @RequestParam(defaultValue = "false") boolean drafts) {
        return ApiResponse.ok(service.list(TenantContexts.requireClinic(), q, audience, drafts));
    }

    @PostMapping
    @RequiresPermission(Permission.CLINIC_SETTINGS_UPDATE)
    public ApiResponse<KnowledgeArticle> create(@RequestBody KnowledgeService.ArticleInput in) {
        return ApiResponse.ok(service.save(TenantContexts.requireClinic(), null, in));
    }

    @PutMapping("/{id}")
    @RequiresPermission(Permission.CLINIC_SETTINGS_UPDATE)
    public ApiResponse<KnowledgeArticle> update(@PathVariable String id, @RequestBody KnowledgeService.ArticleInput in) {
        return ApiResponse.ok(service.save(TenantContexts.requireClinic(), id, in));
    }

    @DeleteMapping("/{id}")
    @RequiresPermission(Permission.CLINIC_SETTINGS_UPDATE)
    public ApiResponse<Void> delete(@PathVariable String id) {
        service.delete(TenantContexts.requireClinic(), id);
        return ApiResponse.ok(null);
    }
}
