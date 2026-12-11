package com.smartclinic.chat.service;

import com.smartclinic.audit.AuditOutcome;
import com.smartclinic.audit.AuditService;
import com.smartclinic.authorization.TenantContext;
import com.smartclinic.chat.domain.ChatMessage;
import com.smartclinic.chat.domain.ChatSession;
import com.smartclinic.chat.domain.ChatSessionRepository;
import com.smartclinic.chat.domain.ChatStatus;
import com.smartclinic.common.error.BusinessException;
import com.smartclinic.common.error.ErrorCode;
import com.smartclinic.realtime.RealtimePublisher;
import org.springframework.stereotype.Service;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.*;

/**
 * Video calls inside an open urgent chat. The server only passes call set-up messages between the doctor and the
 * patient (WebRTC signalling over the existing WebSocket); audio and video go directly between the two browsers,
 * encrypted end to end (DTLS-SRTP), and are never recorded or stored.
 */
@Service
public class CallService {
    public enum Signal { RING, ACCEPT, DECLINE, BUSY, OFFER, ANSWER, ICE, END }
    public record IceServer(List<String> urls, String username, String credential) {}

    static final int MAX_PAYLOAD_CHARS = 20_000;

    private final ChatSessionRepository sessions;
    private final ChatService chats;
    private final RealtimePublisher realtime;
    private final AuditService audit;
    private final CallProperties props;

    public CallService(ChatSessionRepository sessions, ChatService chats, RealtimePublisher realtime, AuditService audit, CallProperties props) {
        this.sessions = sessions;
        this.chats = chats;
        this.realtime = realtime;
        this.audit = audit;
        this.props = props;
    }

    public void fromPatient(String userId, String sessionId, Signal type, Object data, Integer durationSeconds) {
        var cs = sessions.findByIdAndPatientUserId(sessionId, userId)
                .orElseThrow(() -> new BusinessException(ErrorCode.CHAT_NOT_FOUND, "Chat not found."));
        relay(cs, false, type, data, durationSeconds, userId);
    }

    public void fromDoctor(TenantContext ctx, String sessionId, Signal type, Object data, Integer durationSeconds) {
        var cs = sessions.findByIdAndClinicIdAndDoctorId(sessionId, ctx.clinicId(), ctx.userId())
                .orElseThrow(() -> new BusinessException(ErrorCode.CHAT_NOT_FOUND, "Chat not found."));
        relay(cs, true, type, data, durationSeconds, ctx.userId());
    }

    private void relay(ChatSession cs, boolean fromDoctor, Signal type, Object data, Integer durationSeconds, String actorId) {
        if (type == null) throw new BusinessException(ErrorCode.VALIDATION_FAILED, "Unknown call message.");
        boolean open = cs.getStatus() == ChatStatus.ACTIVE && (cs.getExpiresAt() == null || cs.getExpiresAt().isAfter(Instant.now()));
        if (!open && type != Signal.END && type != Signal.DECLINE) {
            throw new BusinessException(ErrorCode.CALL_NOT_ALLOWED, "Video calls are possible only while the chat is open.");
        }
        if (data != null && String.valueOf(data).length() > MAX_PAYLOAD_CHARS) {
            throw new BusinessException(ErrorCode.VALIDATION_FAILED, "The call message is too large.");
        }
        String to = fromDoctor ? cs.getPatientUserId() : cs.getDoctorId();
        Map<String, Object> payload = new HashMap<>();
        payload.put("sessionId", cs.getId());
        payload.put("type", type.name());
        payload.put("from", fromDoctor ? "DOCTOR" : "PATIENT");
        payload.put("name", fromDoctor ? cs.getDoctorName() : cs.getPatientName());
        if (data != null) payload.put("data", data);
        realtime.toUser(to, "call", payload);
        if (type == Signal.RING) {
            audit.recordScoped(actorId, cs.getOrganizationId(), cs.getClinicId(), "VIDEO_CALL_STARTED", "ChatSession", cs.getId(),
                    AuditOutcome.SUCCESS, Map.of("by", fromDoctor ? "DOCTOR" : "PATIENT"));
        }
        if (type == Signal.END && durationSeconds != null && durationSeconds > 0 && durationSeconds < 24 * 3600) {
            chats.recordSystemMessage(cs, "VIDEO_CALL", String.valueOf(durationSeconds));
            audit.recordScoped(actorId, cs.getOrganizationId(), cs.getClinicId(), "VIDEO_CALL_ENDED", "ChatSession", cs.getId(),
                    AuditOutcome.SUCCESS, Map.of("seconds", durationSeconds));
        }
    }

    /** STUN servers, plus short-lived TURN credentials when a TURN server is configured. */
    public List<IceServer> iceServers(String userId) {
        List<IceServer> out = new ArrayList<>();
        if (!props.stun().isEmpty()) out.add(new IceServer(props.stun(), null, null));
        if (!props.turn().isEmpty() && props.turnSecret() != null && !props.turnSecret().isBlank()) {
            long expires = Instant.now().plus(props.ttl()).getEpochSecond();
            String username = expires + ":" + userId;
            out.add(new IceServer(props.turn(), username, turnPassword(props.turnSecret(), username)));
        }
        return out;
    }

    static String turnPassword(String secret, String username) {
        try {
            Mac mac = Mac.getInstance("HmacSHA1");
            mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA1"));
            return Base64.getEncoder().encodeToString(mac.doFinal(username.getBytes(StandardCharsets.UTF_8)));
        } catch (java.security.GeneralSecurityException e) {
            throw new IllegalStateException(e);
        }
    }
}
