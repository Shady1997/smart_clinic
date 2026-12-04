package com.smartclinic.authorization;

import com.smartclinic.common.api.ApiResponse;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.Size;
import org.springframework.web.bind.annotation.*;

import java.util.Arrays;
import java.util.List;
import java.util.Set;

@RestController
@RequestMapping("/api/v1/roles")
public class RoleController {
    public record RoleRequest(@NotBlank @Size(max = 60) String name, @Size(max = 300) String description,
                              @NotEmpty Set<Permission> permissions, boolean clinicOnly) {}
    public record SystemRoleView(String code, PermissionScope scope, Set<Permission> permissions) {}
    public record Catalog(List<SystemRoleView> systemRoles, List<Permission> clinicPermissions) {}

    private final RoleService roles;

    public RoleController(RoleService roles) { this.roles = roles; }

    @GetMapping("/catalog")
    @RequiresTenant
    public ApiResponse<Catalog> catalog() {
        var sys = Arrays.stream(SystemRole.values())
                .map(r -> new SystemRoleView(r.name(), r.scope(), r.permissions())).toList();
        var perms = Arrays.stream(Permission.values())
                .filter(p -> p.scope() == PermissionScope.CLINIC && !SystemRole.DOCTOR_ONLY.contains(p)).toList();
        return ApiResponse.ok(new Catalog(sys, perms));
    }

    @GetMapping
    @RequiresTenant(clinic = true)
    public ApiResponse<List<CustomRole>> list() {
        return ApiResponse.ok(roles.list(TenantContexts.requireClinic()));
    }

    @PostMapping
    @RequiresPermission(Permission.ROLE_MANAGE)
    public ApiResponse<CustomRole> create(@Valid @RequestBody RoleRequest r) {
        return ApiResponse.ok(roles.create(TenantContexts.requireClinic(), r.name(), r.description(),
                r.permissions(), r.clinicOnly()));
    }

    @DeleteMapping("/{id}")
    @RequiresPermission(Permission.ROLE_MANAGE)
    public ApiResponse<Void> delete(@PathVariable String id) {
        roles.delete(TenantContexts.requireClinic(), id);
        return ApiResponse.ok(null);
    }

    @PutMapping("/{id}")
    @RequiresPermission(Permission.ROLE_MANAGE)
    public ApiResponse<CustomRole> update(@PathVariable String id, @Valid @RequestBody RoleRequest r) {
        return ApiResponse.ok(roles.update(TenantContexts.requireClinic(), id, r.name(), r.description(), r.permissions()));
    }
}
