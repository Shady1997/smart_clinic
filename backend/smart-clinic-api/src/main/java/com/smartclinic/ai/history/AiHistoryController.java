package com.smartclinic.ai.history;

import com.smartclinic.ai.AiTask;
import com.smartclinic.authorization.Permission;
import com.smartclinic.authorization.RequiresPermission;
import com.smartclinic.authorization.TenantContexts;
import com.smartclinic.common.api.ApiResponse;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/ai/history")
public class AiHistoryController {
    private final AiHistoryService history;

    public AiHistoryController(AiHistoryService history) { this.history = history; }

    @GetMapping
    @RequiresPermission(Permission.AI_ANALYSIS_VIEW)
    public ApiResponse<AiHistoryService.History> history(@RequestParam(defaultValue = "30") int days, @RequestParam(required = false) AiTask task) {
        return ApiResponse.ok(history.history(TenantContexts.requireClinic(), days, task));
    }
}
