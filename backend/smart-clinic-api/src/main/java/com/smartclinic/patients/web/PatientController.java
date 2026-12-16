package com.smartclinic.patients.web;

import com.smartclinic.authorization.Permission;
import com.smartclinic.authorization.RequiresPermission;
import com.smartclinic.authorization.TenantContexts;
import com.smartclinic.common.api.ApiResponse;
import com.smartclinic.common.api.PageResult;
import com.smartclinic.patients.domain.Gender;
import com.smartclinic.patients.service.PatientService;
import com.smartclinic.patients.service.PatientService.*;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDate;

@RestController
@RequestMapping("/api/v1/patients")
public class PatientController {
    private static final String PHONE = "^\\+?[0-9\\u0660-\\u0669\\u06F0-\\u06F9 ]{7,16}$";

    public record PatientRequest(
            @NotBlank @Size(max = 120) String fullName,
            @Pattern(regexp = PHONE, message = "Enter a valid phone number") String phone,
            @Email @Size(max = 254) String email,
            @Past LocalDate dateOfBirth,
            Gender gender,
            @Size(max = 32) String nationalId,
            @Size(max = 80) String city,
            @Size(max = 300) String addressDetails,
            @Pattern(regexp = "ar|en") String preferredLanguage,
            @Size(max = 120) String emergencyContactName,
            @Pattern(regexp = PHONE, message = "Enter a valid phone number") String emergencyContactPhone,
            boolean confirmNotDuplicate,
            Long version,
            Boolean whatsappOptIn) {
        PatientInput toInput() {
            return new PatientInput(fullName, phone, email, dateOfBirth, gender, nationalId, city, addressDetails,
                    preferredLanguage, emergencyContactName, emergencyContactPhone, confirmNotDuplicate, whatsappOptIn);
        }
    }

    public record NationalIdLookupRequest(@NotBlank @Size(max = 32) String nationalId) {}

    private final PatientService service;

    public PatientController(PatientService service) { this.service = service; }

    @PostMapping
    @RequiresPermission(Permission.PATIENT_CREATE)
    public ApiResponse<PatientView> create(@Valid @RequestBody PatientRequest r) {
        return ApiResponse.ok(service.register(TenantContexts.requireClinic(), r.toInput()));
    }

    @GetMapping
    @RequiresPermission(Permission.PATIENT_VIEW)
    public ApiResponse<PageResult<PatientSummary>> search(@RequestParam(required = false) String query,
                                                          @RequestParam(required = false) String tag,
                                                          @RequestParam(defaultValue = "0") int page,
                                                          @RequestParam(defaultValue = "20") int size) {
        return ApiResponse.ok(service.search(TenantContexts.requireClinic(), query, tag, Math.max(page, 0),
                Math.min(Math.max(size, 1), 100)));
    }

    public record TagsRequest(java.util.List<String> tags) {}

    @PutMapping("/{id}/tags")
    @RequiresPermission(Permission.PATIENT_UPDATE)
    public ApiResponse<PatientView> tags(@PathVariable String id, @RequestBody TagsRequest r) {
        return ApiResponse.ok(service.setTags(TenantContexts.requireClinic(), id, r.tags()));
    }

    @GetMapping("/tags")
    @RequiresPermission(Permission.PATIENT_VIEW)
    public ApiResponse<java.util.List<String>> clinicTags() {
        return ApiResponse.ok(service.clinicTags(TenantContexts.requireClinic()));
    }

    @GetMapping("/{id}")
    @RequiresPermission(Permission.PATIENT_VIEW)
    public ApiResponse<PatientView> get(@PathVariable String id) {
        return ApiResponse.ok(service.get(TenantContexts.requireClinic(), id));
    }

    @PutMapping("/{id}")
    @RequiresPermission(Permission.PATIENT_UPDATE)
    public ApiResponse<PatientView> update(@PathVariable String id, @Valid @RequestBody PatientRequest r) {
        return ApiResponse.ok(service.update(TenantContexts.requireClinic(), id, r.toInput(), r.version()));
    }

    @PostMapping("/identity/lookup")
    @RequiresPermission(Permission.PATIENT_VIEW)
    public ApiResponse<LookupResult> lookup(@Valid @RequestBody NationalIdLookupRequest r) {
        return ApiResponse.ok(service.lookupByNationalId(TenantContexts.requireClinic(), r.nationalId()));
    }
}
