package com.smartclinic.chat.web;

import com.smartclinic.chat.domain.ChatMessage;
import com.smartclinic.chat.domain.ChatSession;
import com.smartclinic.chat.service.ChatService;
import com.smartclinic.common.api.ApiResponse;
import com.smartclinic.identity.service.CurrentUser;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.time.Instant;
import java.util.List;

/** Patient side of urgent chat (portal). Authority = own account + active clinic connection. */
@RestController
@RequestMapping("/api/v1/me")
public class PatientChatController {
    public record ChatRequest(@NotBlank String clinicId, @NotBlank String doctorId, @NotBlank @Size(max = 4000) String message) {}
    public record MessageRequest(@Size(max = 4000) String text) {}

    private final ChatService chats;

    public PatientChatController(ChatService chats) { this.chats = chats; }

    @GetMapping("/clinics/{clinicId}/chat-offers")
    public ApiResponse<List<ChatService.Offer>> offers(@PathVariable String clinicId) {
        return ApiResponse.ok(chats.offers(CurrentUser.require().userId(), clinicId));
    }

    @PostMapping("/chat/requests")
    public ApiResponse<ChatService.RequestResult> request(@Valid @RequestBody ChatRequest r,
                                                          @RequestHeader(value = "Idempotency-Key", required = false) String key) {
        return ApiResponse.ok(chats.request(CurrentUser.require().userId(), r.clinicId(), r.doctorId(), r.message(), key));
    }

    @GetMapping("/chat/sessions")
    public ApiResponse<List<ChatSession>> sessions() {
        return ApiResponse.ok(chats.patientSessions(CurrentUser.require().userId()));
    }

    @GetMapping("/chat/sessions/{id}")
    public ApiResponse<ChatService.SessionView> session(@PathVariable String id, @RequestParam(required = false) Instant before) {
        return ApiResponse.ok(chats.patientView(CurrentUser.require().userId(), id, before));
    }

    @PostMapping("/chat/sessions/{id}/messages")
    public ApiResponse<ChatMessage> send(@PathVariable String id, @Valid @RequestBody MessageRequest r) {
        return ApiResponse.ok(chats.sendAsPatient(CurrentUser.require().userId(), id, r.text()));
    }

    @PostMapping(value = "/chat/sessions/{id}/attachments", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ApiResponse<ChatMessage> attach(@PathVariable String id, @RequestPart("file") MultipartFile file,
                                           @RequestParam(required = false) String text) {
        return ApiResponse.ok(chats.attachAsPatient(CurrentUser.require().userId(), id, file, text));
    }

    @PostMapping("/chat/sessions/{id}/read")
    public ApiResponse<Void> read(@PathVariable String id) {
        chats.markReadByPatient(CurrentUser.require().userId(), id);
        return ApiResponse.ok(null);
    }

    @PostMapping("/chat/sessions/{id}/close")
    public ApiResponse<ChatSession> close(@PathVariable String id) {
        return ApiResponse.ok(chats.closeByPatient(CurrentUser.require().userId(), id));
    }
}
