package com.smartclinic.tenancy.web;

import com.smartclinic.authorization.Permission;
import com.smartclinic.authorization.RequiresTenant;
import com.smartclinic.authorization.TenantContexts;
import com.smartclinic.common.api.ApiResponse;
import com.smartclinic.country.CountryProfile;
import com.smartclinic.country.CountryRegistry;
import com.smartclinic.identity.service.CurrentUser;
import com.smartclinic.tenancy.service.OrganizationService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Collection;
import java.util.List;
import java.util.Set;

@RestController
@RequestMapping("/api/v1/tenancy")
public class TenancyController {
    public record ContextView(String organizationId, String clinicId, String countryCode, Set<Permission> permissions,
                              Set<String> organizationRoles, Set<String> clinicRoles) {}

    private final OrganizationService orgs;
    private final CountryRegistry countries;

    public TenancyController(OrganizationService orgs, CountryRegistry countries) {
        this.orgs = orgs;
        this.countries = countries;
    }

    /** Organizations and clinics the user can switch into. */
    @GetMapping("/workspaces")
    public ApiResponse<List<OrganizationService.Workspace>> workspaces() {
        return ApiResponse.ok(orgs.workspaces(CurrentUser.require().userId()));
    }

    /** Effective permissions for the selected workspace. The UI uses this to show/hide; the API still enforces. */
    @GetMapping("/context")
    @RequiresTenant
    public ApiResponse<ContextView> context() {
        var c = TenantContexts.require();
        return ApiResponse.ok(new ContextView(c.organizationId(), c.clinicId(), c.countryCode(), c.permissions(),
                c.organizationRoles(), c.clinicRoles()));
    }

    @GetMapping("/countries")
    public ApiResponse<Collection<CountryProfile>> countries() {
        return ApiResponse.ok(countries.all());
    }
}
