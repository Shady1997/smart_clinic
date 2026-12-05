package com.smartclinic.profiles;

import com.smartclinic.authorization.Permission;
import com.smartclinic.authorization.RequiresPermission;
import com.smartclinic.authorization.TenantContexts;
import com.smartclinic.common.api.ApiResponse;
import com.smartclinic.identity.service.CurrentUser;
import com.smartclinic.profiles.PublicViews.*;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

/** Editing the doctor's own public profile and the current clinic's public page. */
@RestController
@RequestMapping("/api/v1/profiles")
public class ProfileController {
    public record SlugRequest(String slug) {}

    private final ProfileService profiles;

    public ProfileController(ProfileService profiles) { this.profiles = profiles; }

    // Doctor (the signed-in doctor's own profile; the same at all their clinics)

    @GetMapping("/doctor/me")
    public ApiResponse<DoctorProfileView> myDoctorProfile() {
        return ApiResponse.ok(profiles.doctorView(CurrentUser.require().userId()));
    }

    @PutMapping("/doctor/me")
    public ApiResponse<DoctorProfileView> saveDoctor(@RequestBody DoctorProfile.Content draft) {
        return ApiResponse.ok(profiles.saveDoctorDraft(CurrentUser.require().userId(), draft));
    }

    @PostMapping(value = "/doctor/me/photo", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ApiResponse<DoctorProfileView> doctorPhoto(@RequestPart("file") MultipartFile file) {
        return ApiResponse.ok(profiles.setDoctorPhoto(CurrentUser.require().userId(), file));
    }

    @DeleteMapping("/doctor/me/photo")
    public ApiResponse<DoctorProfileView> removeDoctorPhoto() {
        return ApiResponse.ok(profiles.removeDoctorPhoto(CurrentUser.require().userId()));
    }

    @PostMapping("/doctor/me/publish")
    public ApiResponse<DoctorProfileView> publishDoctor() {
        return ApiResponse.ok(profiles.publishDoctor(CurrentUser.require().userId()));
    }

    @GetMapping("/doctor/me/preview")
    public ApiResponse<PublicDoctor> previewDoctor(@RequestParam(required = false) String clinicId) {
        return ApiResponse.ok(profiles.previewDoctor(CurrentUser.require().userId(), clinicId));
    }

    // Clinic (the clinic chosen in the header)

    @GetMapping("/clinic")
    @RequiresPermission(Permission.CLINIC_SETTINGS_UPDATE)
    public ApiResponse<ClinicProfileView> clinic() {
        return ApiResponse.ok(profiles.clinicView(TenantContexts.require()));
    }

    @PutMapping("/clinic")
    @RequiresPermission(Permission.CLINIC_SETTINGS_UPDATE)
    public ApiResponse<ClinicProfileView> saveClinic(@RequestBody ClinicProfile.Content draft) {
        return ApiResponse.ok(profiles.saveClinicDraft(TenantContexts.require(), draft));
    }

    @PutMapping("/clinic/slug")
    @RequiresPermission(Permission.CLINIC_SETTINGS_UPDATE)
    public ApiResponse<ClinicProfileView> slug(@RequestBody SlugRequest r) {
        return ApiResponse.ok(profiles.setSlug(TenantContexts.require(), r.slug()));
    }

    @PostMapping(value = "/clinic/{kind:logo|cover}", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @RequiresPermission(Permission.CLINIC_SETTINGS_UPDATE)
    public ApiResponse<ClinicProfileView> clinicImage(@PathVariable String kind, @RequestPart("file") MultipartFile file) {
        return ApiResponse.ok(profiles.setClinicImage(TenantContexts.require(), kind, file));
    }

    @DeleteMapping("/clinic/{kind:logo|cover}")
    @RequiresPermission(Permission.CLINIC_SETTINGS_UPDATE)
    public ApiResponse<ClinicProfileView> removeClinicImage(@PathVariable String kind) {
        return ApiResponse.ok(profiles.removeClinicImage(TenantContexts.require(), kind));
    }

    @PostMapping("/clinic/publish")
    @RequiresPermission(Permission.CLINIC_SETTINGS_UPDATE)
    public ApiResponse<ClinicProfileView> publishClinic() {
        return ApiResponse.ok(profiles.publishClinic(TenantContexts.require()));
    }

    @GetMapping("/clinic/preview")
    @RequiresPermission(Permission.CLINIC_SETTINGS_UPDATE)
    public ApiResponse<PublicClinicPage> previewClinic() {
        return ApiResponse.ok(profiles.previewClinic(TenantContexts.require()));
    }
}
