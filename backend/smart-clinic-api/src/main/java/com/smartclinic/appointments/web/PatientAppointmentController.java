package com.smartclinic.appointments.web;

import com.smartclinic.appointments.domain.Appointment;
import com.smartclinic.appointments.service.PatientBookingService;
import com.smartclinic.appointments.service.ScheduleService;
import com.smartclinic.common.api.ApiResponse;
import com.smartclinic.identity.service.CurrentUser;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.*;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

/** Patient portal booking (SC-111 from the patient side). */
@RestController
@RequestMapping("/api/v1/me")
public class PatientAppointmentController {
    public record BookRequest(@NotBlank String clinicId, @NotBlank String doctorId, @NotNull Instant startAt, @Size(max = 300) String reason,
                              int redeemPoints, String forPatientId) {}

    private final PatientBookingService booking;
    private final com.smartclinic.privacy.DeletionGuard deletion;

    public PatientAppointmentController(PatientBookingService booking, com.smartclinic.privacy.DeletionGuard deletion) {
        this.booking = booking;
        this.deletion = deletion;
    }

    @GetMapping("/clinics/{clinicId}/doctors")
    public ApiResponse<List<ScheduleService.DoctorView>> doctors(@PathVariable String clinicId) {
        return ApiResponse.ok(booking.doctors(CurrentUser.require().userId(), clinicId));
    }

    @GetMapping("/clinics/{clinicId}/doctors/{doctorId}/availability")
    public ApiResponse<List<ScheduleService.Slot>> availability(@PathVariable String clinicId, @PathVariable String doctorId,
                                                                @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
                                                                @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        return ApiResponse.ok(booking.availability(CurrentUser.require().userId(), clinicId, doctorId, from, to));
    }

    @GetMapping("/appointments")
    public ApiResponse<List<Appointment>> mine() {
        return ApiResponse.ok(booking.mine(CurrentUser.require().userId()));
    }

    @PostMapping("/appointments")
    public ApiResponse<PatientBookingService.BookingResult> book(@Valid @RequestBody BookRequest r,
                                                                 @RequestHeader(value = "Idempotency-Key", required = false) String idempotencyKey) {
        deletion.requireNotPending(CurrentUser.require().userId()); // no new bookings for an account being deleted
        return ApiResponse.ok(booking.book(CurrentUser.require().userId(), r.clinicId(), r.doctorId(), r.startAt(), r.reason(), idempotencyKey, r.redeemPoints(), r.forPatientId()));
    }

    @PostMapping("/appointments/{id}/pay")
    public ApiResponse<PatientBookingService.BookingResult> pay(@PathVariable String id) {
        return ApiResponse.ok(booking.resumePayment(CurrentUser.require().userId(), id));
    }

    @PostMapping("/appointments/{id}/cancel")
    public ApiResponse<Appointment> cancel(@PathVariable String id) {
        return ApiResponse.ok(booking.cancel(CurrentUser.require().userId(), id));
    }
}
