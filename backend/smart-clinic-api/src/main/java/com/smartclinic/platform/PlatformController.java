package com.smartclinic.platform;

import com.smartclinic.admin.AdminGuard;
import com.smartclinic.authorization.RequiresTenant;
import com.smartclinic.authorization.TenantContexts;
import com.smartclinic.common.api.ApiResponse;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

/** Feature flags (read by every signed-in screen, changed by platform admins) and help tickets. */
@RestController
public class PlatformController {
    private final FeatureFlags flags;
    private final SupportService support;
    private final AdminGuard admin;

    public PlatformController(FeatureFlags flags, SupportService support, AdminGuard admin) {
        this.flags = flags;
        this.support = support;
        this.admin = admin;
    }

    @GetMapping("/api/v1/features")
    @RequiresTenant
    public ApiResponse<Map<String, Boolean>> features() { return ApiResponse.ok(flags.forOrganization(TenantContexts.require().organizationId())); }

    @GetMapping("/api/v1/admin/features")
    public ApiResponse<List<FeatureFlag>> allFlags() {
        admin.require();
        return ApiResponse.ok(flags.list());
    }

    @PutMapping("/api/v1/admin/features")
    public ApiResponse<FeatureFlag> saveFlag(@RequestBody FeatureFlags.FlagInput in) {
        admin.require();
        return ApiResponse.ok(flags.save(in));
    }

    // ── Help tickets: clinic side ──

    @GetMapping("/api/v1/support/tickets")
    @RequiresTenant
    public ApiResponse<List<SupportTicket>> mine() { return ApiResponse.ok(support.mine(TenantContexts.require())); }

    @PostMapping("/api/v1/support/tickets")
    @RequiresTenant
    public ApiResponse<SupportTicket> open(@RequestBody SupportService.TicketInput in) { return ApiResponse.ok(support.open(TenantContexts.require(), in)); }

    @GetMapping("/api/v1/support/tickets/{id}")
    @RequiresTenant
    public ApiResponse<SupportTicket> get(@PathVariable String id) { return ApiResponse.ok(support.get(TenantContexts.require(), id)); }

    @PostMapping("/api/v1/support/tickets/{id}/reply")
    @RequiresTenant
    public ApiResponse<SupportTicket> reply(@PathVariable String id, @RequestBody SupportService.ReplyInput in) {
        return ApiResponse.ok(support.replyAsClinic(TenantContexts.require(), id, in));
    }

    // ── Help tickets: platform team ──

    @GetMapping("/api/v1/admin/support/tickets")
    public ApiResponse<List<SupportTicket>> queue(@RequestParam(defaultValue = "false") boolean closed) {
        admin.require();
        return ApiResponse.ok(support.queue(closed));
    }

    @GetMapping("/api/v1/admin/support/tickets/{id}")
    public ApiResponse<SupportTicket> ticket(@PathVariable String id) {
        admin.require();
        return ApiResponse.ok(support.getAsSupport(id));
    }

    @PostMapping("/api/v1/admin/support/tickets/{id}/reply")
    public ApiResponse<SupportTicket> answer(@PathVariable String id, @RequestBody SupportService.ReplyInput in) {
        var u = admin.require();
        return ApiResponse.ok(support.replyAsSupport(u.userId(), id, in));
    }
}
