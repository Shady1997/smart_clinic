package com.smartclinic.tenancy.web;

import com.smartclinic.authorization.*;
import com.smartclinic.common.api.ApiResponse;
import com.smartclinic.identity.service.CurrentUser;
import com.smartclinic.tenancy.domain.Clinic;
import com.smartclinic.tenancy.domain.Organization;
import com.smartclinic.tenancy.domain.OrganizationType;
import com.smartclinic.tenancy.service.OrganizationService;
import com.smartclinic.tenancy.service.OrganizationService.*;
import com.smartclinic.tenancy.service.TenantGuard;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/v1")
public class OrganizationController {
    public record ClinicRequest(@NotBlank @Size(max = 120) String name, @Size(max = 80) String city,
                                @Size(max = 80) String area, @Size(max = 200) String street,
                                @Pattern(regexp = "^\\+[1-9]\\d{6,14}$", message = "Use international format") String phone,
                                @Email String email, String timezone, @Size(max = 40) String specialtyCode,
                                Boolean listedInDirectory) {
        ClinicInput toInput() { return new ClinicInput(name, city, area, street, phone, email, timezone, specialtyCode, listedInDirectory); }
    }
    public record CreateOrganizationRequest(@NotBlank @Size(max = 120) String name, @NotNull OrganizationType type,
                                            @NotBlank @Size(min = 2, max = 2) String countryCode,
                                            @Pattern(regexp = "ar|en") String defaultLanguage, String timezone,
                                            @NotNull @Valid ClinicRequest firstClinic) {}
    public record SettingsRequest(Boolean requireMfa, Boolean allowPatientSelfRegistration, Boolean aiEnabled, Boolean allowExternalAi) {}
    public record UpdateOrganizationRequest(@NotBlank @Size(max = 120) String name,
                                            @Pattern(regexp = "ar|en") String defaultLanguage,
                                            @Size(min = 2, max = 2) String countryCode, @Size(max = 60) String timezone) {}

    private final OrganizationService service;
    private final com.smartclinic.tenancy.service.OrganizationExportService exporter;

    public OrganizationController(OrganizationService service, com.smartclinic.tenancy.service.OrganizationExportService exporter) {
        this.service = service;
        this.exporter = exporter;
    }

    @PostMapping("/organizations")
    public ApiResponse<Workspace> create(@Valid @RequestBody CreateOrganizationRequest r) {
        return ApiResponse.ok(service.create(CurrentUser.require().userId(), new OrganizationInput(
                r.name(), r.type(), r.countryCode(), r.defaultLanguage(), r.timezone(), r.firstClinic().toInput())));
    }

    @GetMapping("/organizations/{id}")
    @RequiresTenant
    public ApiResponse<Organization> get(@PathVariable String id) {
        return ApiResponse.ok(service.get(TenantContexts.require(), id));
    }

    @PutMapping("/organizations/{id}")
    @RequiresPermission(Permission.ORG_SETTINGS_UPDATE)
    public ApiResponse<Organization> update(@PathVariable String id, @Valid @RequestBody UpdateOrganizationRequest r) {
        return ApiResponse.ok(service.updateDetails(TenantContexts.require(), id, r.name(), r.defaultLanguage(), r.countryCode(), r.timezone()));
    }

    @PutMapping("/organizations/{id}/settings")
    @RequiresPermission(Permission.ORG_SETTINGS_UPDATE)
    public ApiResponse<Organization> settings(@PathVariable String id, @RequestBody SettingsRequest r) {
        return ApiResponse.ok(service.updateSettings(TenantContexts.require(), id, CurrentUser.require().mfa(),
                r.requireMfa(), r.allowPatientSelfRegistration(), r.aiEnabled(), r.allowExternalAi()));
    }

    @PostMapping("/organizations/{id}/clinics")
    @RequiresPermission(Permission.CLINIC_CREATE)
    public ApiResponse<Clinic> createClinic(@PathVariable String id, @Valid @RequestBody ClinicRequest r) {
        var ctx = TenantContexts.require();
        TenantGuard.sameOrganization(ctx, id);
        return ApiResponse.ok(service.createClinic(ctx, r.toInput()));
    }

    @GetMapping("/organizations/{id}/clinics")
    @RequiresTenant
    public ApiResponse<List<WorkspaceClinic>> clinics(@PathVariable String id) {
        var ctx = TenantContexts.require();
        TenantGuard.sameOrganization(ctx, id);
        return ApiResponse.ok(service.visibleClinics(ctx));
    }

    /** All of the organization's data as a ZIP of JSON files (owner only). */
    @GetMapping("/organizations/{id}/export")
    @RequiresTenant
    public org.springframework.http.ResponseEntity<org.springframework.web.servlet.mvc.method.annotation.StreamingResponseBody> export(@PathVariable String id) {
        var ctx = TenantContexts.require();
        exporter.requireOwner(ctx, id);
        String name = "smart-clinic-data-" + java.time.LocalDate.now() + ".zip";
        return org.springframework.http.ResponseEntity.ok()
                .header("Content-Disposition", "attachment; filename=\"" + name + "\"")
                .header("Cache-Control", "no-store")
                .contentType(org.springframework.http.MediaType.parseMediaType("application/zip"))
                .body(out -> exporter.write(id, out));
    }

    public record VisibilityRequest(boolean listed) {}
    public record WhatsappRequest(boolean enabled) {}

    /** Quick hide/unhide from patients. */
    @PatchMapping("/clinics/{id}/visibility")
    @RequiresPermission(Permission.CLINIC_SETTINGS_UPDATE)
    public ApiResponse<Clinic> visibility(@PathVariable String id, @RequestBody VisibilityRequest r) {
        return ApiResponse.ok(service.setListed(TenantContexts.require(), id, r.listed()));
    }

    @PatchMapping("/clinics/{id}/whatsapp")
    @RequiresPermission(Permission.CLINIC_SETTINGS_UPDATE)
    public ApiResponse<Clinic> whatsapp(@PathVariable String id, @RequestBody WhatsappRequest r) {
        return ApiResponse.ok(service.setWhatsappReminders(TenantContexts.require(), id, r.enabled()));
    }

    @PutMapping("/clinics/{id}")
    @RequiresPermission(Permission.CLINIC_SETTINGS_UPDATE)
    public ApiResponse<Clinic> updateClinic(@PathVariable String id, @Valid @RequestBody ClinicRequest r) {
        return ApiResponse.ok(service.updateClinic(TenantContexts.require(), id, r.toInput()));
    }
}
