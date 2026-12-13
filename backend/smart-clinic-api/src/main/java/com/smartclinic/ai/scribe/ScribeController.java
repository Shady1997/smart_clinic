package com.smartclinic.ai.scribe;

import com.smartclinic.authorization.Permission;
import com.smartclinic.authorization.RequiresPermission;
import com.smartclinic.authorization.TenantContexts;
import com.smartclinic.common.api.ApiResponse;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/v1")
public class ScribeController {
    public record DraftRequest(String transcript, String language) {}
    public record AppliedRequest(List<String> parts) {}

    private final ScribeService scribe;

    public ScribeController(ScribeService scribe) { this.scribe = scribe; }

    @PostMapping("/visits/{visitId}/scribe")
    @RequiresPermission({Permission.AI_ANALYSIS_REQUEST, Permission.MEDICAL_HISTORY_UPDATE})
    public ApiResponse<ScribeResult> draft(@PathVariable String visitId, @RequestBody DraftRequest r) {
        return ApiResponse.ok(scribe.draft(TenantContexts.requireClinic(), visitId, r.transcript(), r.language()));
    }

    @PostMapping("/scribe/{id}/applied")
    @RequiresPermission(Permission.MEDICAL_HISTORY_UPDATE)
    public ApiResponse<Void> applied(@PathVariable String id, @RequestBody AppliedRequest r) {
        scribe.applied(TenantContexts.requireClinic(), id, r.parts());
        return ApiResponse.ok(null);
    }
}
