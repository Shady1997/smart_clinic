package com.smartclinic.appointments.web;

import com.smartclinic.appointments.domain.Appointment;
import com.smartclinic.appointments.service.AppointmentService;
import com.smartclinic.authorization.Permission;
import com.smartclinic.authorization.RequiresPermission;
import com.smartclinic.authorization.TenantContexts;
import com.smartclinic.common.api.ApiResponse;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.*;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

@RestController
@RequestMapping("/api/v1")
public class AppointmentController {
    public record BookRequest(@NotBlank String patientId, @NotBlank String doctorId, @NotNull Instant startAt, @Size(max = 300) String reason) {}
    public record RescheduleRequest(@NotNull Instant startAt) {}
    public record CancelRequest(@Size(max = 300) String reason) {}

    private final AppointmentService appointments;

    public AppointmentController(AppointmentService appointments) { this.appointments = appointments; }

    @GetMapping("/appointments")
    @RequiresPermission(Permission.APPOINTMENT_VIEW)
    public ApiResponse<List<Appointment>> agenda(@RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
                                                 @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
                                                 @RequestParam(required = false) String doctorId) {
        return ApiResponse.ok(appointments.agenda(TenantContexts.requireClinic(), from, to, doctorId));
    }

    @PostMapping("/appointments")
    @RequiresPermission(Permission.APPOINTMENT_CREATE)
    public ApiResponse<Appointment> book(@Valid @RequestBody BookRequest r) {
        return ApiResponse.ok(appointments.bookByStaff(TenantContexts.requireClinic(), r.patientId(), r.doctorId(), r.startAt(), r.reason()));
    }

    @GetMapping("/patients/{patientId}/appointments")
    @RequiresPermission(Permission.APPOINTMENT_VIEW)
    public ApiResponse<List<Appointment>> forPatient(@PathVariable String patientId) {
        return ApiResponse.ok(appointments.forPatient(TenantContexts.requireClinic(), patientId));
    }

    @PostMapping("/appointments/{id}/reschedule")
    @RequiresPermission(Permission.APPOINTMENT_UPDATE)
    public ApiResponse<Appointment> reschedule(@PathVariable String id, @Valid @RequestBody RescheduleRequest r) {
        return ApiResponse.ok(appointments.reschedule(TenantContexts.requireClinic(), id, r.startAt()));
    }

    @PostMapping("/appointments/{id}/cancel")
    @RequiresPermission(Permission.APPOINTMENT_UPDATE)
    public ApiResponse<Appointment> cancel(@PathVariable String id, @Valid @RequestBody(required = false) CancelRequest r) {
        return ApiResponse.ok(appointments.cancelByStaff(TenantContexts.requireClinic(), id, r == null ? null : r.reason()));
    }

    @PostMapping("/appointments/{id}/check-in")
    @RequiresPermission(Permission.APPOINTMENT_UPDATE)
    public ApiResponse<Appointment> checkIn(@PathVariable String id) {
        return ApiResponse.ok(appointments.checkIn(TenantContexts.requireClinic(), id));
    }

    @PostMapping("/appointments/{id}/no-show")
    @RequiresPermission(Permission.APPOINTMENT_UPDATE)
    public ApiResponse<Appointment> noShow(@PathVariable String id) {
        return ApiResponse.ok(appointments.noShow(TenantContexts.requireClinic(), id));
    }

    @PostMapping("/appointments/{id}/start-visit")
    @RequiresPermission(Permission.MEDICAL_HISTORY_CREATE)
    public ApiResponse<AppointmentService.StartedVisit> startVisit(@PathVariable String id) {
        return ApiResponse.ok(appointments.startVisit(TenantContexts.requireClinic(), id));
    }
}
