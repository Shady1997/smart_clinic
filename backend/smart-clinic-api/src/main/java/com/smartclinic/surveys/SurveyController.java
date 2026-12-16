package com.smartclinic.surveys;

import com.smartclinic.authorization.Permission;
import com.smartclinic.authorization.RequiresPermission;
import com.smartclinic.authorization.TenantContexts;
import com.smartclinic.common.api.ApiResponse;
import com.smartclinic.messaging.PatientMessenger;
import org.springframework.web.bind.annotation.*;

import java.util.EnumSet;
import java.util.List;

@RestController
public class SurveyController {
    public record ModerateRequest(boolean publish, String reply) {}
    private final SurveyService surveys;

    public SurveyController(SurveyService surveys) { this.surveys = surveys; }

    @GetMapping("/api/v1/surveys")
    @RequiresPermission(Permission.APPOINTMENT_VIEW)
    public ApiResponse<List<SurveyResponse>> list(@RequestParam(defaultValue = "false") boolean low) {
        return ApiResponse.ok(surveys.list(TenantContexts.requireClinic(), low));
    }

    @GetMapping("/api/v1/surveys/stats")
    @RequiresPermission(Permission.APPOINTMENT_VIEW)
    public ApiResponse<SurveyService.Stats> stats() { return ApiResponse.ok(surveys.stats(TenantContexts.requireClinic())); }

    @PostMapping("/api/v1/surveys/{id}/moderate")
    @RequiresPermission(Permission.CLINIC_SETTINGS_UPDATE)
    public ApiResponse<SurveyResponse> moderate(@PathVariable String id, @RequestBody ModerateRequest r) {
        return ApiResponse.ok(surveys.moderate(TenantContexts.requireClinic(), id, r.publish(), r.reply()));
    }

    /** Reception sends the survey by hand for a completed appointment (also done by automations). */
    @PostMapping("/api/v1/appointments/{appointmentId}/survey")
    @RequiresPermission(Permission.APPOINTMENT_UPDATE)
    public ApiResponse<Boolean> send(@PathVariable String appointmentId) {
        var ctx = TenantContexts.requireClinic();
        return ApiResponse.ok(surveys.requestFor(ctx.organizationId(), ctx.clinicId(), appointmentId,
                EnumSet.of(PatientMessenger.Channel.IN_APP, PatientMessenger.Channel.WHATSAPP, PatientMessenger.Channel.SMS, PatientMessenger.Channel.EMAIL)));
    }

    @GetMapping("/api/v1/public/surveys/{token}")
    public ApiResponse<SurveyService.PublicSurvey> open(@PathVariable String token) { return ApiResponse.ok(surveys.open(token)); }

    @PostMapping("/api/v1/public/surveys/{token}")
    public ApiResponse<Void> answer(@PathVariable String token, @RequestBody SurveyService.Answer in) {
        surveys.answer(token, in);
        return ApiResponse.ok(null);
    }
}
