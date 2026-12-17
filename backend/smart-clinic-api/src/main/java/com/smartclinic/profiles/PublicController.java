package com.smartclinic.profiles;

import com.smartclinic.appointments.service.ScheduleService;
import com.smartclinic.common.api.ApiResponse;
import com.smartclinic.common.error.BusinessException;
import com.smartclinic.common.error.ErrorCode;
import com.smartclinic.profiles.PublicViews.PublicClinicPage;
import org.springframework.core.io.InputStreamResource;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.time.Duration;
import java.time.LocalDate;
import java.util.List;

/**
 * No sign-in needed: the clinic's public page, its free times and profile photos. Booking itself
 * needs a patient account (the directory API).
 */
@RestController
@RequestMapping("/api/v1/public")
public class PublicController {
    private final ProfileService profiles;
    private final ScheduleService schedules;
    private final com.smartclinic.ops.authguard.AuthProtectionProperties protection;
    private final List<String> hiddenPages;

    public PublicController(ProfileService profiles, ScheduleService schedules,
                            com.smartclinic.ops.authguard.AuthProtectionProperties protection,
                            @org.springframework.beans.factory.annotation.Value("${app.ui.hidden-pages:}") String hiddenPages) {
        this.profiles = profiles;
        this.schedules = schedules;
        this.protection = protection;
        this.hiddenPages = parsePages(hiddenPages);
    }

    /** "Lab, /settings/loyalty/ ,inventory" → ["lab", "settings/loyalty", "inventory"]. */
    static List<String> parsePages(String raw) {
        if (raw == null || raw.isBlank()) return List.of();
        return java.util.Arrays.stream(raw.split("[,;\\s]+"))
                .map(s -> s.strip().toLowerCase(java.util.Locale.ROOT).replaceAll("^/+|/+$", ""))
                .filter(s -> !s.isEmpty())
                .distinct().toList();
    }

    public record CaptchaConfig(boolean enabled, String provider, String siteKey) {}
    /** hiddenPages: staff menu pages switched off in .env (HIDDEN_PAGES). */
    public record PublicConfig(CaptchaConfig captcha, List<String> hiddenPages) {}

    /** Settings the sign-in and sign-up pages need (only public values: the reCAPTCHA site key, never the secret). */
    @GetMapping("/config")
    public ApiResponse<PublicConfig> config() {
        boolean on = protection.captchaOn();
        return ApiResponse.ok(new PublicConfig(new CaptchaConfig(on, "recaptcha", on ? protection.captcha().siteKey() : null), hiddenPages));
    }

    @GetMapping("/clinics/{slug}")
    public ApiResponse<PublicClinicPage> clinic(@PathVariable String slug) {
        return ApiResponse.ok(profiles.publicPage(slug));
    }

    @GetMapping("/clinics/{slug}/doctors/{doctorId}/availability")
    public ApiResponse<List<ScheduleService.Slot>> availability(@PathVariable String slug, @PathVariable String doctorId,
                                                                @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
                                                                @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        var page = profiles.publicPage(slug);
        if (page.doctors().stream().noneMatch(d -> d.userId().equals(doctorId) && d.bookable())) {
            throw new BusinessException(ErrorCode.DOCTOR_NOT_IN_CLINIC, "This doctor doesn't take online bookings at this clinic.");
        }
        return ApiResponse.ok(schedules.availability(page.clinicId(), doctorId, from, to, true));
    }

    /** Letterhead for printouts: only what the clinic and doctor published (plus the clinic's name, address and phone). */
    @GetMapping("/print-header")
    public ApiResponse<PublicViews.PrintHeader> printHeader(@RequestParam String clinicId, @RequestParam(required = false) String doctorId) {
        return ApiResponse.ok(profiles.printHeader(clinicId, doctorId));
    }

    @GetMapping("/images/{id}")
    public ResponseEntity<InputStreamResource> image(@PathVariable String id) {
        var img = profiles.publicImage(id).orElseThrow(() -> new BusinessException(ErrorCode.DOCUMENT_NOT_FOUND, "Image not found."));
        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType(img.getContentType()))
                .contentLength(img.getSizeBytes())
                // Ids change whenever a photo is replaced, so a long cache is safe.
                .cacheControl(CacheControl.maxAge(Duration.ofDays(30)).cachePublic())
                .header("X-Content-Type-Options", "nosniff")
                .header("Content-Security-Policy", "default-src 'none'; sandbox")
                .body(new InputStreamResource(profiles.openImage(img)));
    }
}
