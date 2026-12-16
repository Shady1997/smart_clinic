package com.smartclinic.reception;

import com.smartclinic.authorization.Permission;
import com.smartclinic.authorization.RequiresPermission;
import com.smartclinic.authorization.TenantContexts;
import com.smartclinic.common.api.ApiResponse;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
public class QueueController {
    public record CallRequest(String doctorId, String room) {}
    public record CheckInRequest(String phone) {}

    private final QueueService queue;

    public QueueController(QueueService queue) { this.queue = queue; }

    @GetMapping("/api/v1/reception/queue")
    @RequiresPermission(Permission.APPOINTMENT_VIEW)
    public ApiResponse<List<QueueService.Entry>> today() { return ApiResponse.ok(queue.today(TenantContexts.requireClinic())); }

    @PostMapping("/api/v1/reception/queue/call-next")
    @RequiresPermission(Permission.APPOINTMENT_UPDATE)
    public ApiResponse<QueueService.Entry> callNext(@RequestBody CallRequest r) {
        return ApiResponse.ok(queue.callNext(TenantContexts.requireClinic(), r.doctorId(), r.room()));
    }

    @PostMapping("/api/v1/reception/queue/{appointmentId}/call")
    @RequiresPermission(Permission.APPOINTMENT_UPDATE)
    public ApiResponse<QueueService.Entry> call(@PathVariable String appointmentId, @RequestBody CallRequest r) {
        return ApiResponse.ok(queue.call(TenantContexts.requireClinic(), appointmentId, r.room()));
    }

    @GetMapping("/api/v1/reception/display")
    @RequiresPermission(Permission.APPOINTMENT_VIEW)
    public ApiResponse<QueueService.DisplayInfo> display() { return ApiResponse.ok(queue.display(TenantContexts.requireClinic(), false)); }

    @PostMapping("/api/v1/reception/display/replace")
    @RequiresPermission(Permission.CLINIC_SETTINGS_UPDATE)
    public ApiResponse<QueueService.DisplayInfo> replace() { return ApiResponse.ok(queue.display(TenantContexts.requireClinic(), true)); }

    /** Public: the waiting-room TV (numbers and doctors only). */
    @GetMapping("/api/v1/public/display/{token}/board")
    public ApiResponse<QueueService.Board> board(@PathVariable String token) { return ApiResponse.ok(queue.board(token)); }

    /** Public, rate-limited: self check-in from the QR code at the door. */
    @PostMapping("/api/v1/public/display/{token}/check-in")
    public ApiResponse<QueueService.SelfCheckIn> checkIn(@PathVariable String token, @RequestBody CheckInRequest r) {
        return ApiResponse.ok(queue.selfCheckIn(token, r.phone()));
    }
}
