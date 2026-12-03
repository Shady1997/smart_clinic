package com.smartclinic.chat.web;

import com.smartclinic.authorization.Permission;
import com.smartclinic.authorization.RequiresPermission;
import com.smartclinic.authorization.RequiresTenant;
import com.smartclinic.authorization.TenantContexts;
import com.smartclinic.chat.domain.ChatBlock;
import com.smartclinic.chat.domain.ChatMessage;
import com.smartclinic.chat.domain.ChatSession;
import com.smartclinic.chat.domain.ChatSettings;
import com.smartclinic.chat.service.ChatService;
import com.smartclinic.common.api.ApiResponse;
import com.smartclinic.tenancy.service.TenantGuard;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Size;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.time.Instant;
import java.util.List;
import java.util.Map;

/** Doctor side of urgent chat. Only the session's own doctor can read or reply. */
@RestController
@RequestMapping("/api/v1")
public class DoctorChatController {
    public record MessageRequest(@Size(max = 4000) String text) {}
    public record CloseRequest(@Size(max = 2000) String summary) {}
    public record BlockRequest(@Size(max = 300) String reason) {}

    private final ChatService chats;

    public DoctorChatController(ChatService chats) { this.chats = chats; }

    @GetMapping("/clinics/{clinicId}/doctors/{doctorId}/chat-settings")
    @RequiresTenant(clinic = true)
    public ApiResponse<ChatSettings> settings(@PathVariable String clinicId, @PathVariable String doctorId) {
        var ctx = TenantContexts.requireClinic();
        TenantGuard.sameClinic(ctx, clinicId);
        return ApiResponse.ok(chats.getSettings(ctx, doctorId));
    }

    @PutMapping("/clinics/{clinicId}/doctors/{doctorId}/chat-settings")
    @RequiresTenant(clinic = true)
    public ApiResponse<ChatSettings> saveSettings(@PathVariable String clinicId, @PathVariable String doctorId, @RequestBody ChatSettings body) {
        var ctx = TenantContexts.requireClinic();
        TenantGuard.sameClinic(ctx, clinicId);
        return ApiResponse.ok(chats.saveSettings(ctx, doctorId, body));
    }

    @GetMapping("/chat/sessions")
    @RequiresPermission(Permission.CHAT_VIEW)
    public ApiResponse<List<ChatSession>> sessions() {
        return ApiResponse.ok(chats.doctorSessions(TenantContexts.requireClinic()));
    }

    @GetMapping("/chat/sessions/{id}")
    @RequiresPermission(Permission.CHAT_VIEW)
    public ApiResponse<ChatService.SessionView> session(@PathVariable String id, @RequestParam(required = false) Instant before) {
        return ApiResponse.ok(chats.doctorView(TenantContexts.requireClinic(), id, before));
    }

    @PostMapping("/chat/sessions/{id}/messages")
    @RequiresPermission(Permission.CHAT_REPLY)
    public ApiResponse<ChatMessage> send(@PathVariable String id, @Valid @RequestBody MessageRequest r) {
        return ApiResponse.ok(chats.sendAsDoctor(TenantContexts.requireClinic(), id, r.text()));
    }

    @PostMapping(value = "/chat/sessions/{id}/attachments", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @RequiresPermission(Permission.CHAT_REPLY)
    public ApiResponse<ChatMessage> attach(@PathVariable String id, @RequestPart("file") MultipartFile file,
                                           @RequestParam(required = false) String text) {
        return ApiResponse.ok(chats.attachAsDoctor(TenantContexts.requireClinic(), id, file, text));
    }

    @PostMapping("/chat/sessions/{id}/read")
    @RequiresPermission(Permission.CHAT_VIEW)
    public ApiResponse<Void> read(@PathVariable String id) {
        chats.markReadByDoctor(TenantContexts.requireClinic(), id);
        return ApiResponse.ok(null);
    }

    @PostMapping("/chat/sessions/{id}/close")
    @RequiresPermission(Permission.CHAT_REPLY)
    public ApiResponse<ChatSession> close(@PathVariable String id, @Valid @RequestBody(required = false) CloseRequest r) {
        return ApiResponse.ok(chats.closeByDoctor(TenantContexts.requireClinic(), id, r == null ? null : r.summary()));
    }

    @PostMapping("/chat/sessions/{id}/mute")
    @RequiresPermission(Permission.CHAT_MUTE)
    public ApiResponse<ChatSession> mute(@PathVariable String id) {
        return ApiResponse.ok(chats.setMuted(TenantContexts.requireClinic(), id, true));
    }

    @PostMapping("/chat/sessions/{id}/unmute")
    @RequiresPermission(Permission.CHAT_MUTE)
    public ApiResponse<ChatSession> unmute(@PathVariable String id) {
        return ApiResponse.ok(chats.setMuted(TenantContexts.requireClinic(), id, false));
    }

    @GetMapping("/chat/blocks")
    @RequiresPermission(Permission.CHAT_BLOCK)
    public ApiResponse<List<ChatBlock>> blocks() {
        return ApiResponse.ok(chats.blocks(TenantContexts.requireClinic()));
    }

    @PostMapping("/chat/patients/{patientId}/block")
    @RequiresPermission(Permission.CHAT_BLOCK)
    public ApiResponse<ChatBlock> block(@PathVariable String patientId, @Valid @RequestBody(required = false) BlockRequest r) {
        return ApiResponse.ok(chats.block(TenantContexts.requireClinic(), patientId, r == null ? null : r.reason()));
    }

    @DeleteMapping("/chat/patients/{patientId}/block")
    @RequiresPermission(Permission.CHAT_BLOCK)
    public ApiResponse<Map<String, Boolean>> unblock(@PathVariable String patientId) {
        chats.unblock(TenantContexts.requireClinic(), patientId);
        return ApiResponse.ok(Map.of("unblocked", true));
    }
}
