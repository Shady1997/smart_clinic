package com.smartclinic.insurance;

import com.smartclinic.authorization.Permission;
import com.smartclinic.authorization.RequiresPermission;
import com.smartclinic.authorization.TenantContexts;
import com.smartclinic.common.api.ApiResponse;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/v1/insurance")
public class InsuranceController {
    private final InsuranceService insurance;

    public InsuranceController(InsuranceService insurance) { this.insurance = insurance; }

    @GetMapping("/companies")
    @RequiresPermission(Permission.INSURANCE_VIEW)
    public ApiResponse<List<InsuranceCompany>> companies() { return ApiResponse.ok(insurance.companies(TenantContexts.requireClinic())); }

    @PostMapping("/companies")
    @RequiresPermission(Permission.INSURANCE_MANAGE)
    public ApiResponse<InsuranceCompany> createCompany(@RequestBody InsuranceService.CompanyInput in) {
        return ApiResponse.ok(insurance.saveCompany(TenantContexts.requireClinic(), null, in));
    }

    @PutMapping("/companies/{id}")
    @RequiresPermission(Permission.INSURANCE_MANAGE)
    public ApiResponse<InsuranceCompany> updateCompany(@PathVariable String id, @RequestBody InsuranceService.CompanyInput in) {
        return ApiResponse.ok(insurance.saveCompany(TenantContexts.requireClinic(), id, in));
    }

    @GetMapping("/patients/{patientId}/coverage")
    @RequiresPermission(Permission.INSURANCE_VIEW)
    public ApiResponse<List<PatientCoverage>> coverage(@PathVariable String patientId) {
        return ApiResponse.ok(insurance.coverage(TenantContexts.requireClinic(), patientId));
    }

    @PostMapping("/patients/{patientId}/coverage")
    @RequiresPermission(Permission.INSURANCE_MANAGE)
    public ApiResponse<PatientCoverage> addCoverage(@PathVariable String patientId, @RequestBody InsuranceService.CoverageInput in) {
        return ApiResponse.ok(insurance.saveCoverage(TenantContexts.requireClinic(), patientId, null, in));
    }

    @PutMapping("/patients/{patientId}/coverage/{id}")
    @RequiresPermission(Permission.INSURANCE_MANAGE)
    public ApiResponse<PatientCoverage> updateCoverage(@PathVariable String patientId, @PathVariable String id, @RequestBody InsuranceService.CoverageInput in) {
        return ApiResponse.ok(insurance.saveCoverage(TenantContexts.requireClinic(), patientId, id, in));
    }

    @GetMapping("/claims")
    @RequiresPermission(Permission.INSURANCE_VIEW)
    public ApiResponse<List<InsuranceClaim>> claims(@RequestParam(required = false) InsuranceClaim.Status status, @RequestParam(required = false) String patientId) {
        return ApiResponse.ok(insurance.claims(TenantContexts.requireClinic(), status, patientId));
    }

    @GetMapping("/claims/{id}")
    @RequiresPermission(Permission.INSURANCE_VIEW)
    public ApiResponse<InsuranceClaim> claim(@PathVariable String id) { return ApiResponse.ok(insurance.claim(TenantContexts.requireClinic(), id)); }

    @PostMapping("/claims")
    @RequiresPermission(Permission.INSURANCE_MANAGE)
    public ApiResponse<InsuranceClaim> createClaim(@RequestBody InsuranceService.ClaimInput in) {
        return ApiResponse.ok(insurance.createClaim(TenantContexts.requireClinic(), in));
    }

    @PostMapping("/claims/{id}/status")
    @RequiresPermission(Permission.INSURANCE_MANAGE)
    public ApiResponse<InsuranceClaim> status(@PathVariable String id, @RequestBody InsuranceService.StatusInput in) {
        return ApiResponse.ok(insurance.changeStatus(TenantContexts.requireClinic(), id, in));
    }

    @GetMapping("/summary")
    @RequiresPermission(Permission.INSURANCE_VIEW)
    public ApiResponse<InsuranceService.Summary> summary() { return ApiResponse.ok(insurance.summary(TenantContexts.requireClinic())); }
}
