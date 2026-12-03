package com.smartclinic.appointments.web;

import com.smartclinic.appointments.domain.DoctorSchedule;
import com.smartclinic.appointments.service.ScheduleService;
import com.smartclinic.authorization.Permission;
import com.smartclinic.authorization.RequiresPermission;
import com.smartclinic.authorization.RequiresTenant;
import com.smartclinic.authorization.TenantContexts;
import com.smartclinic.common.api.ApiResponse;
import com.smartclinic.tenancy.service.TenantGuard;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDate;
import java.util.List;

@RestController
@RequestMapping("/api/v1/clinics/{clinicId}/doctors")
public class ScheduleController {
    private final ScheduleService schedules;

    public ScheduleController(ScheduleService schedules) { this.schedules = schedules; }

    @GetMapping
    @RequiresPermission(Permission.APPOINTMENT_VIEW)
    public ApiResponse<List<ScheduleService.DoctorView>> doctors(@PathVariable String clinicId) {
        TenantGuard.sameClinic(TenantContexts.requireClinic(), clinicId);
        return ApiResponse.ok(schedules.doctors(clinicId));
    }

    @GetMapping("/{doctorId}/schedule")
    @RequiresPermission(Permission.APPOINTMENT_VIEW)
    public ApiResponse<DoctorSchedule> get(@PathVariable String clinicId, @PathVariable String doctorId) {
        var ctx = TenantContexts.requireClinic();
        TenantGuard.sameClinic(ctx, clinicId);
        return ApiResponse.ok(schedules.get(ctx, doctorId));
    }

    @PutMapping("/{doctorId}/schedule")
    @RequiresTenant(clinic = true)
    public ApiResponse<DoctorSchedule> save(@PathVariable String clinicId, @PathVariable String doctorId, @RequestBody DoctorSchedule body) {
        var ctx = TenantContexts.requireClinic();
        TenantGuard.sameClinic(ctx, clinicId);
        return ApiResponse.ok(schedules.save(ctx, doctorId, body));
    }

    @GetMapping("/{doctorId}/availability")
    @RequiresPermission(Permission.APPOINTMENT_VIEW)
    public ApiResponse<List<ScheduleService.Slot>> availability(@PathVariable String clinicId, @PathVariable String doctorId,
                                                                @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
                                                                @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        TenantGuard.sameClinic(TenantContexts.requireClinic(), clinicId);
        return ApiResponse.ok(schedules.availability(clinicId, doctorId, from, to, false));
    }
}
