package com.smartclinic.directory;

import com.smartclinic.appointments.service.PatientBookingService;
import com.smartclinic.appointments.service.ScheduleService;
import com.smartclinic.common.api.ApiResponse;
import com.smartclinic.common.api.PageResult;
import com.smartclinic.identity.service.CurrentUser;
import com.smartclinic.privacy.DeletionGuard;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.*;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

/** Patients find clinics by city, area and specialty, and book directly (signed-in users only). */
@RestController
@RequestMapping("/api/v1/directory")
public class DirectoryController {
    public record BookRequest(@NotBlank String doctorId, @NotNull Instant startAt, @Size(max = 300) String reason,
                              boolean consentToShareProfile, boolean whatsappReminders, int redeemPoints) {}

    private final DirectoryService directory;
    private final DeletionGuard deletion;

    public DirectoryController(DirectoryService directory, DeletionGuard deletion) {
        this.directory = directory;
        this.deletion = deletion;
    }

    @GetMapping("/clinics")
    public ApiResponse<PageResult<DirectoryService.ClinicCard>> search(
            @RequestParam(required = false) String city, @RequestParam(required = false) String area,
            @RequestParam(required = false) String specialty, @RequestParam(required = false) String q,
            @RequestParam(defaultValue = "false") boolean bookableOnly, @RequestParam(defaultValue = "0") int page) {
        return ApiResponse.ok(directory.search(CurrentUser.require().userId(), city, area, specialty, q, bookableOnly, page));
    }

    @GetMapping("/cities")
    public ApiResponse<List<String>> cities() {
        CurrentUser.require();
        return ApiResponse.ok(directory.cities());
    }

    @GetMapping("/clinics/{clinicId}")
    public ApiResponse<DirectoryService.ClinicDetail> clinic(@PathVariable String clinicId) {
        return ApiResponse.ok(directory.clinic(CurrentUser.require().userId(), clinicId));
    }

    @GetMapping("/clinics/{clinicId}/doctors/{doctorId}/availability")
    public ApiResponse<List<ScheduleService.Slot>> availability(@PathVariable String clinicId, @PathVariable String doctorId,
                                                                @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
                                                                @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        CurrentUser.require();
        return ApiResponse.ok(directory.availability(clinicId, doctorId, from, to));
    }

    @PostMapping("/clinics/{clinicId}/appointments")
    public ApiResponse<PatientBookingService.BookingResult> book(@PathVariable String clinicId, @Valid @RequestBody BookRequest r,
                                                                 @RequestHeader(value = "Idempotency-Key", required = false) String idempotencyKey) {
        String userId = CurrentUser.require().userId();
        deletion.requireNotPending(userId);
        return ApiResponse.ok(directory.book(userId, clinicId, r.doctorId(), r.startAt(), r.reason(), r.consentToShareProfile(), r.whatsappReminders(), idempotencyKey, r.redeemPoints()));
    }
}
