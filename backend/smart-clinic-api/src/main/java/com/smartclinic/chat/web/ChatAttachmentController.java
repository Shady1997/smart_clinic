package com.smartclinic.chat.web;

import com.smartclinic.chat.service.ChatService;
import com.smartclinic.identity.service.CurrentUser;
import org.springframework.core.io.InputStreamResource;
import org.springframework.http.*;
import org.springframework.web.bind.annotation.*;

import java.nio.charset.StandardCharsets;

/** Streams a chat attachment to one of the two participants only (checked in ChatService). */
@RestController
@RequestMapping("/api/v1/chat-attachments")
public class ChatAttachmentController {
    private final ChatService chats;

    public ChatAttachmentController(ChatService chats) { this.chats = chats; }

    @GetMapping("/{id}/content")
    public ResponseEntity<InputStreamResource> content(@PathVariable String id) {
        var c = chats.attachmentContent(CurrentUser.require().userId(), id);
        var a = c.attachment();
        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType(a.getContentType()))
                .contentLength(a.getSizeBytes())
                .cacheControl(CacheControl.noStore())
                .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.inline().filename(a.getFileName(), StandardCharsets.UTF_8).build().toString())
                .header("X-Content-Type-Options", "nosniff")
                .body(new InputStreamResource(c.stream()));
    }
}
