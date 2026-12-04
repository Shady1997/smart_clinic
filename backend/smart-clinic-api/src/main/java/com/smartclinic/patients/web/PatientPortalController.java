package com.smartclinic.patients.web;

import com.smartclinic.common.api.ApiResponse;
import com.smartclinic.identity.service.CurrentUser;
import com.smartclinic.patients.domain.Demographics;
import com.smartclinic.patients.domain.Gender;
import com.smartclinic.patients.service.PatientSelfService;
import com.smartclinic.patients.service.PatientSelfService.SelfProfile;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Past;
import jakarta.validation.constraints.Size;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/me")
public class PatientPortalController {
    public record SelfProfileRequest(@NotBlank @Size(max = 120) String fullName, @Size(max = 20) String phone,
                                     @Size(max = 80) String city, @Size(max = 300) String addressDetails,
                                     @Past java.time.LocalDate dateOfBirth, Gender gender,
                                     @Size(max = 120) String emergencyContactName,
                                     @Size(max = 20) String emergencyContactPhone) {}

    private final PatientSelfService service;
    private final com.smartclinic.privacy.DeletionGuard deletion;

    public PatientPortalController(PatientSelfService service, com.smartclinic.privacy.DeletionGuard deletion) {
        this.service = service;
        this.deletion = deletion;
    }

    public record ConsentChange(@jakarta.validation.constraints.NotNull com.smartclinic.patients.consent.ConsentType type,
                                boolean granted) {}

    @GetMapping("/patient-profile")
    public ApiResponse<SelfProfile> get() {
        return ApiResponse.ok(service.get(CurrentUser.require().userId()).orElse(null));
    }

    @PutMapping("/patient-profile")
    public ApiResponse<SelfProfile> save(@Valid @RequestBody SelfProfileRequest r) {
        deletion.requireNotPending(CurrentUser.require().userId());
        var d = new Demographics();
        d.setFullName(r.fullName().trim());
        d.setPhone(r.phone());
        d.setCity(r.city());
        d.setAddressDetails(r.addressDetails());
        d.setEmergencyContactName(r.emergencyContactName());
        d.setEmergencyContactPhone(r.emergencyContactPhone());
        return ApiResponse.ok(service.upsert(CurrentUser.require().userId(), d, r.dateOfBirth(), r.gender()));
    }

    /** One-time code the patient shows at reception to connect their profile to a clinic. */
    @PostMapping("/patient-profile/share-code")
    public ApiResponse<PatientSelfService.ShareCode> shareCode() {
        deletion.requireNotPending(CurrentUser.require().userId());
        return ApiResponse.ok(service.issueShareCode(CurrentUser.require().userId()));
    }

    @GetMapping("/clinic-connections")
    public ApiResponse<java.util.List<PatientSelfService.Connection>> connections() {
        return ApiResponse.ok(service.connections(CurrentUser.require().userId()));
    }

    @PutMapping("/clinic-connections/{clinicId}/consents")
    public ApiResponse<Void> consent(@PathVariable String clinicId, @Valid @RequestBody ConsentChange r) {
        // Withdrawing consent is always allowed; granting new access is not while deletion is pending.
        if (r.granted()) deletion.requireNotPending(CurrentUser.require().userId());
        service.setConsent(CurrentUser.require().userId(), clinicId, r.type(), r.granted());
        return ApiResponse.ok(null);
    }
}
