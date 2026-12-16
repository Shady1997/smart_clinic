package com.smartclinic.intelligence;

import com.smartclinic.authorization.Permission;
import com.smartclinic.authorization.RequiresPermission;
import com.smartclinic.authorization.TenantContexts;
import com.smartclinic.common.api.ApiResponse;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/intelligence")
public class IntelligenceController {
    private final IntelligenceService service;
    private final com.smartclinic.platform.FeatureFlags flags;

    public IntelligenceController(IntelligenceService service, com.smartclinic.platform.FeatureFlags flags) {
        this.service = service;
        this.flags = flags;
    }

    @GetMapping
    @RequiresPermission(Permission.REPORTS_VIEW)
    public ApiResponse<IntelligenceService.Report> report(@RequestParam(defaultValue = "90") int days) {
        var ctx = TenantContexts.requireClinic();
        if (!flags.isOn("clinic-intelligence", ctx.organizationId())) {
            throw new com.smartclinic.common.error.BusinessException(com.smartclinic.common.error.ErrorCode.PERMISSION_DENIED, "This feature isn't available for your organization yet.");
        }
        return ApiResponse.ok(service.report(ctx, days));
    }
}
