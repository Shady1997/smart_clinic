package com.smartclinic.chat.web;

import com.smartclinic.authorization.Permission;
import com.smartclinic.authorization.RequiresPermission;
import com.smartclinic.authorization.TenantContexts;
import com.smartclinic.chat.service.CallService;
import com.smartclinic.common.api.ApiResponse;
import com.smartclinic.identity.service.CurrentUser;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/** WebRTC call set-up between the two people of an open urgent chat (see CallService). */
@RestController
@RequestMapping("/api/v1")
public class CallController {
    public record SignalRequest(@NotNull CallService.Signal type, Object data, Integer durationSeconds) {}

    private final CallService calls;

    public CallController(CallService calls) { this.calls = calls; }

    @GetMapping("/calls/ice-servers")
    public ApiResponse<List<CallService.IceServer>> iceServers() {
        return ApiResponse.ok(calls.iceServers(CurrentUser.require().userId()));
    }

    @PostMapping("/me/chat/sessions/{id}/call")
    public ApiResponse<Void> patientSignal(@PathVariable String id, @Valid @RequestBody SignalRequest r) {
        calls.fromPatient(CurrentUser.require().userId(), id, r.type(), r.data(), r.durationSeconds());
        return ApiResponse.ok(null);
    }

    @PostMapping("/chat/sessions/{id}/call")
    @RequiresPermission(Permission.CHAT_REPLY)
    public ApiResponse<Void> doctorSignal(@PathVariable String id, @Valid @RequestBody SignalRequest r) {
        calls.fromDoctor(TenantContexts.requireClinic(), id, r.type(), r.data(), r.durationSeconds());
        return ApiResponse.ok(null);
    }
}
