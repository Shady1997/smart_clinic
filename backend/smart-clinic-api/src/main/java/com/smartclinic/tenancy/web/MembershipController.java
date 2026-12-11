package com.smartclinic.tenancy.web;

import com.smartclinic.authorization.RequiresTenant;
import com.smartclinic.authorization.TenantContexts;
import com.smartclinic.common.api.ApiResponse;
import com.smartclinic.identity.service.CurrentUser;
import com.smartclinic.tenancy.domain.MembershipStatus;
import com.smartclinic.tenancy.service.MembershipService;
import com.smartclinic.tenancy.service.MembershipService.*;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Set;

@RestController
@RequestMapping("/api/v1")
public class MembershipController {
    public record InviteRequest(@NotBlank @Email String email, @NotEmpty Set<String> roles, String position) {}
    public record PositionRequest(String position) {}
    public record RolesRequest(@NotEmpty Set<String> roles) {}
    public record StatusRequest(@NotNull MembershipStatus status) {}
    public record TokenRequest(@NotBlank String token) {}

    private final MembershipService service;

    public MembershipController(MembershipService service) { this.service = service; }

    @PostMapping("/clinics/{clinicId}/members")
    @RequiresTenant(clinic = true)
    public ApiResponse<Void> invite(@PathVariable String clinicId, @Valid @RequestBody InviteRequest r) {
        service.invite(TenantContexts.requireClinic(), clinicId, r.email(), r.roles(), r.position());
        return ApiResponse.ok(null);
    }

    /** A doctor's position (Consultant, Specialist…), shown to patients. */
    @PutMapping("/clinics/{clinicId}/doctors/{userId}/position")
    @RequiresTenant(clinic = true)
    public ApiResponse<Void> position(@PathVariable String clinicId, @PathVariable String userId, @RequestBody PositionRequest r) {
        var ctx = TenantContexts.requireClinic();
        com.smartclinic.tenancy.service.TenantGuard.sameClinic(ctx, clinicId);
        service.setDoctorPosition(ctx, userId, r.position());
        return ApiResponse.ok(null);
    }

    @GetMapping("/clinics/{clinicId}/members")
    @RequiresTenant(clinic = true)
    public ApiResponse<List<MemberView>> members(@PathVariable String clinicId) {
        return ApiResponse.ok(service.members(TenantContexts.requireClinic(), clinicId));
    }

    @PutMapping("/clinics/{clinicId}/members/{membershipId}/roles")
    @RequiresTenant(clinic = true)
    public ApiResponse<Void> roles(@PathVariable String clinicId, @PathVariable String membershipId,
                                   @Valid @RequestBody RolesRequest r) {
        service.updateRoles(TenantContexts.requireClinic(), clinicId, membershipId, r.roles());
        return ApiResponse.ok(null);
    }

    @PutMapping("/clinics/{clinicId}/members/{membershipId}/status")
    @RequiresTenant(clinic = true)
    public ApiResponse<Void> status(@PathVariable String clinicId, @PathVariable String membershipId,
                                    @Valid @RequestBody StatusRequest r) {
        service.setStatus(TenantContexts.requireClinic(), clinicId, membershipId, r.status());
        return ApiResponse.ok(null);
    }

    @GetMapping("/clinics/{clinicId}/invitations")
    @RequiresTenant(clinic = true)
    public ApiResponse<List<InvitationView>> invitations(@PathVariable String clinicId) {
        return ApiResponse.ok(service.pendingInvitations(TenantContexts.requireClinic(), clinicId));
    }

    @DeleteMapping("/clinics/{clinicId}/invitations/{invitationId}")
    @RequiresTenant(clinic = true)
    public ApiResponse<Void> revoke(@PathVariable String clinicId, @PathVariable String invitationId) {
        service.revokeInvitation(TenantContexts.requireClinic(), clinicId, invitationId);
        return ApiResponse.ok(null);
    }

    /** Public: lets an invitee see which clinic invited them before signing up. */
    @PostMapping("/invitations/preview")
    public ApiResponse<InvitationPreview> preview(@Valid @RequestBody TokenRequest r) {
        return ApiResponse.ok(service.preview(r.token()));
    }

    @PostMapping("/invitations/accept")
    public ApiResponse<Void> accept(@Valid @RequestBody TokenRequest r) {
        service.accept(CurrentUser.require().userId(), r.token());
        return ApiResponse.ok(null);
    }
}
