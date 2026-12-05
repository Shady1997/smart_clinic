package com.smartclinic.admin;

import com.smartclinic.billing.Subscription;
import com.smartclinic.common.api.ApiResponse;
import com.smartclinic.common.api.PageResult;
import org.springframework.web.bind.annotation.*;

import java.time.Instant;
import java.util.List;
import java.util.Map;

/** Super-admin portal API. Every endpoint goes through AdminGuard; every change requires and audits a reason. */
@RestController
@RequestMapping("/api/v1/admin")
public class AdminController {
    public record ReasonRequest(String reason) {}
    public record ExtendTrialRequest(int days, String reason) {}
    public record GrantRequest(String planCode, Instant until, String reason) {}

    private final AdminService admin;
    private final AdminGuard guard;

    private com.smartclinic.ops.authguard.IpBlockService ipBlocks;

    @org.springframework.beans.factory.annotation.Autowired
    void setIpBlocks(com.smartclinic.ops.authguard.IpBlockService ipBlocks) { this.ipBlocks = ipBlocks; }

    public AdminController(AdminService admin, AdminGuard guard) {
        this.admin = admin;
        this.guard = guard;
    }

    /** Public IPs blocked after too many failed sign-ins / sign-ups. */
    @GetMapping("/blocked-ips")
    public ApiResponse<List<com.smartclinic.ops.authguard.IpBlockService.BlockedIp>> blockedIps() {
        guard.require();
        return ApiResponse.ok(ipBlocks.blocked());
    }

    @DeleteMapping("/blocked-ips/{ip}")
    public ApiResponse<Map<String, Boolean>> unblock(@PathVariable String ip) {
        guard.require();
        if (!ip.matches("[0-9a-fA-F.:]{2,45}")) throw new com.smartclinic.common.error.BusinessException(
                com.smartclinic.common.error.ErrorCode.VALIDATION_FAILED, "That isn't an IP address.");
        ipBlocks.unblock(ip);
        return ApiResponse.ok(Map.of("unblocked", true));
    }

    @GetMapping("/overview")
    public ApiResponse<AdminService.Overview> overview() {
        guard.require();
        return ApiResponse.ok(admin.overview());
    }

    @GetMapping("/organizations")
    public ApiResponse<PageResult<AdminService.OrgRow>> organizations(@RequestParam(required = false) String q, @RequestParam(required = false) String status,
                                                                     @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "25") int size) {
        guard.require();
        return ApiResponse.ok(admin.organizations(q, status, Math.max(0, page), Math.min(Math.max(size, 1), 100)));
    }

    @GetMapping("/organizations/{id}")
    public ApiResponse<AdminService.OrgDetail> organization(@PathVariable String id) {
        guard.require();
        return ApiResponse.ok(admin.organization(id));
    }

    @PostMapping("/organizations/{id}/suspend")
    public ApiResponse<Map<String, Boolean>> suspend(@PathVariable String id, @RequestBody ReasonRequest r) {
        admin.setSuspended(id, true, r.reason(), guard.require().userId());
        return ApiResponse.ok(Map.of("suspended", true));
    }

    @PostMapping("/organizations/{id}/reactivate")
    public ApiResponse<Map<String, Boolean>> reactivate(@PathVariable String id, @RequestBody ReasonRequest r) {
        admin.setSuspended(id, false, r.reason(), guard.require().userId());
        return ApiResponse.ok(Map.of("suspended", false));
    }

    @PostMapping("/organizations/{id}/extend-trial")
    public ApiResponse<Subscription> extendTrial(@PathVariable String id, @RequestBody ExtendTrialRequest r) {
        return ApiResponse.ok(admin.extendTrial(id, r.days(), r.reason(), guard.require().userId()));
    }

    @PostMapping("/organizations/{id}/grant-plan")
    public ApiResponse<Subscription> grant(@PathVariable String id, @RequestBody GrantRequest r) {
        return ApiResponse.ok(admin.grant(id, r.planCode(), r.until(), r.reason(), guard.require().userId()));
    }

    @GetMapping("/ai-quality")
    public ApiResponse<AdminService.AiQuality> aiQuality(@RequestParam(defaultValue = "30") int days) {
        guard.require();
        return ApiResponse.ok(admin.aiQuality(days));
    }

    @GetMapping("/jobs")
    public ApiResponse<AdminService.JobsView> jobs() {
        guard.require();
        return ApiResponse.ok(admin.jobs());
    }

    @PostMapping("/jobs/{id}/retry")
    public ApiResponse<Map<String, Boolean>> retry(@PathVariable String id) {
        admin.retryJob(id, guard.require().userId());
        return ApiResponse.ok(Map.of("retried", true));
    }

    @PostMapping("/jobs/{id}/dismiss")
    public ApiResponse<Map<String, Boolean>> dismiss(@PathVariable String id, @RequestBody ReasonRequest r) {
        admin.dismissJob(id, r.reason(), guard.require().userId());
        return ApiResponse.ok(Map.of("dismissed", true));
    }

    @GetMapping("/system")
    public ApiResponse<AdminService.SystemView> system() {
        guard.require();
        return ApiResponse.ok(admin.system());
    }

    @GetMapping("/audit")
    public ApiResponse<List<Map<String, Object>>> adminLog() {
        guard.require();
        return ApiResponse.ok(admin.adminLog());
    }
}
