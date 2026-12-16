package com.smartclinic.intake;

import com.smartclinic.authorization.Permission;
import com.smartclinic.authorization.RequiresPermission;
import com.smartclinic.authorization.TenantContexts;
import com.smartclinic.common.api.ApiResponse;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

@RestController
public class IntakeController {
    private final IntakeService intake;

    public IntakeController(IntakeService intake) { this.intake = intake; }

    @GetMapping("/api/v1/intake/templates")
    @RequiresPermission(Permission.APPOINTMENT_VIEW)
    public ApiResponse<List<IntakeTemplate>> templates() { return ApiResponse.ok(intake.templates(TenantContexts.requireClinic())); }

    @PostMapping("/api/v1/intake/templates")
    @RequiresPermission(Permission.CLINIC_SETTINGS_UPDATE)
    public ApiResponse<IntakeTemplate> create(@RequestBody IntakeService.TemplateInput in) {
        return ApiResponse.ok(intake.saveTemplate(TenantContexts.requireClinic(), null, in));
    }

    @PostMapping("/api/v1/intake/templates/starter")
    @RequiresPermission(Permission.CLINIC_SETTINGS_UPDATE)
    public ApiResponse<IntakeTemplate> starter() { return ApiResponse.ok(intake.starter(TenantContexts.requireClinic())); }

    @PutMapping("/api/v1/intake/templates/{id}")
    @RequiresPermission(Permission.CLINIC_SETTINGS_UPDATE)
    public ApiResponse<IntakeTemplate> update(@PathVariable String id, @RequestBody IntakeService.TemplateInput in) {
        return ApiResponse.ok(intake.saveTemplate(TenantContexts.requireClinic(), id, in));
    }

    @PostMapping("/api/v1/intake/requests")
    @RequiresPermission(Permission.APPOINTMENT_UPDATE)
    public ApiResponse<IntakeService.Sent> send(@RequestBody IntakeService.SendInput in) {
        return ApiResponse.ok(intake.send(TenantContexts.requireClinic(), in));
    }

    @GetMapping("/api/v1/patients/{patientId}/intake")
    @RequiresPermission(Permission.MEDICAL_HISTORY_VIEW)
    public ApiResponse<List<IntakeRequest>> forPatient(@PathVariable String patientId) {
        return ApiResponse.ok(intake.forPatient(TenantContexts.requireClinic(), patientId));
    }

    @GetMapping("/api/v1/public/intake/{token}")
    public ApiResponse<IntakeService.PublicForm> open(@PathVariable String token) { return ApiResponse.ok(intake.open(token)); }

    @PostMapping("/api/v1/public/intake/{token}")
    public ApiResponse<Void> submit(@PathVariable String token, @RequestBody Map<String, Object> answers) {
        intake.submit(token, answers);
        return ApiResponse.ok(null);
    }
}
