package com.smartclinic.breakglass;

import com.smartclinic.authorization.Permission;
import com.smartclinic.authorization.RequiresPermission;
import com.smartclinic.authorization.RequiresTenant;
import com.smartclinic.authorization.TenantContexts;
import com.smartclinic.common.api.ApiResponse;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/v1/break-glass")
public class BreakGlassController {
    private final BreakGlassService service;

    public BreakGlassController(BreakGlassService service) { this.service = service; }

    @PostMapping
    @RequiresTenant(clinic = true)
    public ApiResponse<BreakGlassGrant> open(@RequestBody BreakGlassService.GrantInput in) {
        return ApiResponse.ok(service.open(TenantContexts.requireClinic(), in));
    }

    @GetMapping("/mine")
    @RequiresTenant(clinic = true)
    public ApiResponse<List<BreakGlassGrant>> mine() { return ApiResponse.ok(service.mine(TenantContexts.requireClinic())); }

    @PostMapping("/{id}/close")
    @RequiresTenant(clinic = true)
    public ApiResponse<BreakGlassGrant> close(@PathVariable String id) { return ApiResponse.ok(service.close(TenantContexts.requireClinic(), id)); }

    @GetMapping
    @RequiresPermission(Permission.AUDIT_VIEW)
    public ApiResponse<List<BreakGlassGrant>> review(@RequestParam(defaultValue = "false") boolean all) {
        return ApiResponse.ok(service.forReview(TenantContexts.require(), all));
    }

    @PostMapping("/{id}/review")
    @RequiresPermission(Permission.AUDIT_VIEW)
    public ApiResponse<BreakGlassGrant> reviewOne(@PathVariable String id, @RequestBody BreakGlassService.ReviewInput in) {
        return ApiResponse.ok(service.review(TenantContexts.require(), id, in));
    }
}
