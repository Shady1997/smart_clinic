package com.smartclinic.automation;

import com.smartclinic.authorization.Permission;
import com.smartclinic.authorization.RequiresPermission;
import com.smartclinic.authorization.TenantContexts;
import com.smartclinic.common.api.ApiResponse;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/v1/automations")
public class AutomationController {
    public record ActiveRequest(boolean active) {}
    private final AutomationService automations;

    public AutomationController(AutomationService automations) { this.automations = automations; }

    @GetMapping
    @RequiresPermission(Permission.CLINIC_SETTINGS_UPDATE)
    public ApiResponse<List<AutomationRule>> list() { return ApiResponse.ok(automations.rules(TenantContexts.requireClinic())); }

    @GetMapping("/runs")
    @RequiresPermission(Permission.CLINIC_SETTINGS_UPDATE)
    public ApiResponse<List<AutomationRun>> runs(@RequestParam(required = false) String ruleId) {
        return ApiResponse.ok(automations.runs(TenantContexts.requireClinic(), ruleId));
    }

    @PostMapping
    @RequiresPermission(Permission.CLINIC_SETTINGS_UPDATE)
    public ApiResponse<AutomationRule> create(@RequestBody AutomationService.RuleInput in) {
        return ApiResponse.ok(automations.save(TenantContexts.requireClinic(), null, in));
    }

    @PostMapping("/recommended")
    @RequiresPermission(Permission.CLINIC_SETTINGS_UPDATE)
    public ApiResponse<List<AutomationRule>> recommended(@RequestParam(defaultValue = "ar") String lang) {
        return ApiResponse.ok(automations.addRecommended(TenantContexts.requireClinic(), !"en".equals(lang)));
    }

    @PutMapping("/{id}")
    @RequiresPermission(Permission.CLINIC_SETTINGS_UPDATE)
    public ApiResponse<AutomationRule> update(@PathVariable String id, @RequestBody AutomationService.RuleInput in) {
        return ApiResponse.ok(automations.save(TenantContexts.requireClinic(), id, in));
    }

    @PostMapping("/{id}/active")
    @RequiresPermission(Permission.CLINIC_SETTINGS_UPDATE)
    public ApiResponse<AutomationRule> active(@PathVariable String id, @RequestBody ActiveRequest r) {
        return ApiResponse.ok(automations.setActive(TenantContexts.requireClinic(), id, r.active()));
    }

    @DeleteMapping("/{id}")
    @RequiresPermission(Permission.CLINIC_SETTINGS_UPDATE)
    public ApiResponse<Void> delete(@PathVariable String id) {
        automations.delete(TenantContexts.requireClinic(), id);
        return ApiResponse.ok(null);
    }
}
