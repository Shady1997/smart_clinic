package com.smartclinic.followup.web;

import com.smartclinic.authorization.Permission;
import com.smartclinic.authorization.RequiresPermission;
import com.smartclinic.authorization.TenantContexts;
import com.smartclinic.common.api.ApiResponse;
import com.smartclinic.followup.FollowUpPlan;
import com.smartclinic.followup.FollowUpService;
import com.smartclinic.identity.service.CurrentUser;
import jakarta.validation.constraints.Size;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/v1")
public class FollowUpController {
    public record StartRequest(@Size(max = 5000) String instructions, List<Integer> checkInDays, List<String> questionKeys) {}
    public record TextRequest(@Size(max = 4000) String text) {}
    public record CheckInRequest(Map<String, Object> answers, @Size(max = 2000) String note) {}
    public record NoteRequest(@Size(max = 1000) String note) {}

    private final FollowUpService followUps;

    public FollowUpController(FollowUpService followUps) { this.followUps = followUps; }

    // ---- care team ----

    @GetMapping("/follow-ups/question-library")
    @RequiresPermission(Permission.FOLLOWUP_VIEW)
    public ApiResponse<List<FollowUpService.QuestionInfo>> library() {
        return ApiResponse.ok(followUps.library());
    }

    @PostMapping("/visits/{visitId}/follow-ups")
    @RequiresPermission(Permission.FOLLOWUP_MANAGE)
    public ApiResponse<FollowUpPlan> start(@PathVariable String visitId, @RequestBody StartRequest r) {
        return ApiResponse.ok(followUps.start(TenantContexts.requireClinic(), visitId,
                new FollowUpService.StartInput(r.instructions(), r.checkInDays(), r.questionKeys())));
    }

    @GetMapping("/follow-ups")
    @RequiresPermission(Permission.FOLLOWUP_VIEW)
    public ApiResponse<List<FollowUpPlan>> list(@RequestParam(defaultValue = "false") boolean includeFinished) {
        return ApiResponse.ok(followUps.clinicPlans(TenantContexts.requireClinic(), includeFinished));
    }

    @GetMapping("/patients/{patientId}/follow-ups")
    @RequiresPermission(Permission.FOLLOWUP_VIEW)
    public ApiResponse<List<FollowUpPlan>> forPatient(@PathVariable String patientId) {
        return ApiResponse.ok(followUps.forPatient(TenantContexts.requireClinic(), patientId));
    }

    @GetMapping("/follow-ups/{id}")
    @RequiresPermission(Permission.FOLLOWUP_VIEW)
    public ApiResponse<FollowUpService.View> get(@PathVariable String id) {
        return ApiResponse.ok(followUps.doctorView(TenantContexts.requireClinic(), id));
    }

    @PostMapping("/follow-ups/{id}/read")
    @RequiresPermission(Permission.FOLLOWUP_VIEW)
    public ApiResponse<Void> read(@PathVariable String id) {
        followUps.doctorRead(TenantContexts.requireClinic(), id);
        return ApiResponse.ok(null);
    }

    @PostMapping("/follow-ups/{id}/messages")
    @RequiresPermission(Permission.FOLLOWUP_MANAGE)
    public ApiResponse<FollowUpService.View> reply(@PathVariable String id, @RequestBody TextRequest r) {
        return ApiResponse.ok(followUps.reply(TenantContexts.requireClinic(), id, r.text()));
    }

    @PostMapping("/follow-ups/{id}/escalations/{escalationId}/acknowledge")
    @RequiresPermission(Permission.FOLLOWUP_MANAGE)
    public ApiResponse<FollowUpService.View> acknowledge(@PathVariable String id, @PathVariable String escalationId, @RequestBody(required = false) NoteRequest r) {
        return ApiResponse.ok(followUps.updateEscalation(TenantContexts.requireClinic(), id, escalationId, false, r == null ? null : r.note()));
    }

    @PostMapping("/follow-ups/{id}/escalations/{escalationId}/resolve")
    @RequiresPermission(Permission.FOLLOWUP_MANAGE)
    public ApiResponse<FollowUpService.View> resolve(@PathVariable String id, @PathVariable String escalationId, @RequestBody(required = false) NoteRequest r) {
        return ApiResponse.ok(followUps.updateEscalation(TenantContexts.requireClinic(), id, escalationId, true, r == null ? null : r.note()));
    }

    @PostMapping("/follow-ups/{id}/end")
    @RequiresPermission(Permission.FOLLOWUP_MANAGE)
    public ApiResponse<FollowUpService.View> end(@PathVariable String id) {
        return ApiResponse.ok(followUps.end(TenantContexts.requireClinic(), id));
    }

    // ---- patient portal ----

    @GetMapping("/me/follow-ups")
    public ApiResponse<List<FollowUpPlan>> mine() {
        return ApiResponse.ok(followUps.patientPlans(CurrentUser.require().userId()));
    }

    @GetMapping("/me/follow-ups/{id}")
    public ApiResponse<FollowUpService.View> mine(@PathVariable String id) {
        return ApiResponse.ok(followUps.patientView(CurrentUser.require().userId(), id));
    }

    @PostMapping("/me/follow-ups/{id}/read")
    public ApiResponse<Void> myRead(@PathVariable String id) {
        followUps.patientRead(CurrentUser.require().userId(), id);
        return ApiResponse.ok(null);
    }

    @PostMapping("/me/follow-ups/{id}/check-ins/{checkInId}")
    public ApiResponse<FollowUpService.View> checkIn(@PathVariable String id, @PathVariable String checkInId, @RequestBody CheckInRequest r) {
        return ApiResponse.ok(followUps.submitCheckIn(CurrentUser.require().userId(), id, checkInId, r.answers(), r.note()));
    }

    @PostMapping("/me/follow-ups/{id}/questions")
    public ApiResponse<FollowUpService.View> ask(@PathVariable String id, @RequestBody TextRequest r) {
        return ApiResponse.ok(followUps.ask(CurrentUser.require().userId(), id, r.text()));
    }
}
