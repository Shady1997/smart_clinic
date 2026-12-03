package com.smartclinic.audit;

import com.smartclinic.authorization.Permission;
import com.smartclinic.authorization.RequiresPermission;
import com.smartclinic.authorization.TenantContexts;
import com.smartclinic.common.api.ApiResponse;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/v1/audit-events")
public class AuditController {
    private final AuditService audit;

    public AuditController(AuditService audit) { this.audit = audit; }

    @GetMapping
    @RequiresPermission(Permission.AUDIT_VIEW)
    public ApiResponse<List<AuditEvent>> list(@RequestParam(defaultValue = "0") int page,
                                              @RequestParam(defaultValue = "50") int size) {
        int s = Math.min(Math.max(size, 1), 200);
        return ApiResponse.ok(audit.listForOrganization(TenantContexts.require().organizationId(), Math.max(page, 0), s));
    }
}
