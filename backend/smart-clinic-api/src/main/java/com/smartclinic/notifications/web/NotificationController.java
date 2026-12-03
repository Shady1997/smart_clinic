package com.smartclinic.notifications.web;

import com.smartclinic.common.api.ApiResponse;
import com.smartclinic.common.api.PageResult;
import com.smartclinic.identity.service.CurrentUser;
import com.smartclinic.notifications.Notification;
import com.smartclinic.notifications.NotificationPreference;
import com.smartclinic.notifications.NotificationService;
import com.smartclinic.notifications.NotificationType;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import org.springframework.web.bind.annotation.*;

import java.util.Map;
import java.util.Set;

/** The signed-in user's own notifications (staff and patients alike). No tenant header needed. */
@RestController
@RequestMapping("/api/v1/notifications")
public class NotificationController {
    public record PreferenceRequest(@NotNull Set<NotificationType.Category> emailCategories) {}

    private final NotificationService notifications;

    public NotificationController(NotificationService notifications) { this.notifications = notifications; }

    @GetMapping
    public ApiResponse<PageResult<Notification>> list(@RequestParam(defaultValue = "false") boolean unreadOnly,
                                                      @RequestParam(defaultValue = "0") int page,
                                                      @RequestParam(defaultValue = "20") int size) {
        return ApiResponse.ok(notifications.list(CurrentUser.require().userId(), unreadOnly, Math.max(page, 0), Math.min(Math.max(size, 1), 100)));
    }

    @GetMapping("/unread-count")
    public ApiResponse<Map<String, Long>> unread() {
        return ApiResponse.ok(Map.of("count", notifications.unreadCount(CurrentUser.require().userId())));
    }

    @PostMapping("/{id}/read")
    public ApiResponse<Notification> read(@PathVariable String id) {
        return ApiResponse.ok(notifications.markRead(CurrentUser.require().userId(), id));
    }

    @PostMapping("/read-all")
    public ApiResponse<Map<String, Long>> readAll() {
        return ApiResponse.ok(Map.of("updated", notifications.markAllRead(CurrentUser.require().userId())));
    }

    @GetMapping("/preferences")
    public ApiResponse<NotificationPreference> preferences() {
        return ApiResponse.ok(notifications.preference(CurrentUser.require().userId()));
    }

    @PutMapping("/preferences")
    public ApiResponse<NotificationPreference> savePreferences(@Valid @RequestBody PreferenceRequest r) {
        return ApiResponse.ok(notifications.savePreference(CurrentUser.require().userId(), r.emailCategories()));
    }
}
