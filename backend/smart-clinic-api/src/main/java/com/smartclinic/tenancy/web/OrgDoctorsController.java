package com.smartclinic.tenancy.web;

import com.smartclinic.authorization.Permission;
import com.smartclinic.authorization.RequiresPermission;
import com.smartclinic.authorization.TenantContexts;
import com.smartclinic.common.api.ApiResponse;
import com.smartclinic.tenancy.service.MembershipService;
import com.smartclinic.tenancy.service.OrgDoctorsService;
import com.smartclinic.tenancy.service.TenantGuard;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/** The organization's doctors: list, add a doctor to one or more clinics with a position, change a position. */
@RestController
@RequestMapping("/api/v1/organizations/{orgId}/doctors")
public class OrgDoctorsController {
    public record AddDoctorRequest(@NotBlank @Email String email, @NotEmpty List<String> clinicIds, String position) {}
    public record PositionRequest(String position) {}

    private final OrgDoctorsService doctors;
    private final MembershipService members;

    public OrgDoctorsController(OrgDoctorsService doctors, MembershipService members) {
        this.doctors = doctors;
        this.members = members;
    }

    @GetMapping
    @RequiresPermission(Permission.ORG_MEMBER_MANAGE)
    public ApiResponse<OrgDoctorsService.OrgDoctors> list(@PathVariable String orgId) {
        var ctx = TenantContexts.require();
        TenantGuard.sameOrganization(ctx, orgId);
        return ApiResponse.ok(doctors.list(ctx));
    }

    @PostMapping
    @RequiresPermission(Permission.ORG_MEMBER_MANAGE)
    public ApiResponse<Void> add(@PathVariable String orgId, @Valid @RequestBody AddDoctorRequest r) {
        var ctx = TenantContexts.require();
        TenantGuard.sameOrganization(ctx, orgId);
        members.inviteDoctor(ctx, r.email(), r.clinicIds(), r.position());
        return ApiResponse.ok(null);
    }

    @PutMapping("/{userId}/position")
    @RequiresPermission(Permission.ORG_MEMBER_MANAGE)
    public ApiResponse<Void> position(@PathVariable String orgId, @PathVariable String userId, @RequestBody PositionRequest r) {
        var ctx = TenantContexts.require();
        TenantGuard.sameOrganization(ctx, orgId);
        members.setDoctorPosition(ctx, userId, r.position());
        return ApiResponse.ok(null);
    }
}
