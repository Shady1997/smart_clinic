package com.smartclinic.chat.service;

import com.smartclinic.audit.AuditOutcome;
import com.smartclinic.audit.AuditService;
import com.smartclinic.authorization.Permission;
import com.smartclinic.authorization.SystemRole;
import com.smartclinic.authorization.TenantContext;
import com.smartclinic.chat.domain.*;
import com.smartclinic.common.error.BusinessException;
import com.smartclinic.common.error.ErrorCode;
import com.smartclinic.country.CountryRegistry;
import com.smartclinic.documents.domain.MediaKind;
import com.smartclinic.documents.service.FileTypeDetector;
import com.smartclinic.documents.service.MalwareScanner;
import com.smartclinic.documents.storage.DocumentStorage;
import com.smartclinic.identity.repo.PlatformUserRepository;
import com.smartclinic.jobs.JobQueue;
import com.smartclinic.notifications.NotificationService;
import com.smartclinic.notifications.NotificationType;
import com.smartclinic.patients.repo.PatientClinicLinkRepository;
import com.smartclinic.patients.repo.PatientRepository;
import com.smartclinic.payments.domain.PaymentPurpose;
import com.smartclinic.payments.domain.PaymentStatus;
import com.smartclinic.payments.service.PaymentService;
import com.smartclinic.realtime.RealtimePublisher;
import com.smartclinic.tenancy.domain.MembershipStatus;
import com.smartclinic.tenancy.repo.ClinicMembershipRepository;
import com.smartclinic.tenancy.repo.ClinicRepository;
import org.bson.types.ObjectId;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.mongodb.core.FindAndModifyOptions;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import java.io.BufferedInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.security.DigestInputStream;
import java.security.MessageDigest;
import java.time.Duration;
import java.time.Instant;
import java.util.*;

/**
 * Paid urgent chat (Epic 12). Access rule: a session is visible only to its doctor (through the clinic
 * workspace) and its patient (through their own account). Messages are always stored and delivered;
 * muting only suppresses the doctor's notifications and sound.
 */
@Service
public class ChatService {
    public record RequestResult(ChatSession session, String paymentId, String checkoutUrl) {}
    public record Offer(String doctorId, String doctorName, long priceMinor, String currency, boolean acceptingNow,
                        int expectedReplyMinutes, int maxDurationHours) {}
    public record SessionView(ChatSession session, List<ChatMessage> messages, Map<String, ChatAttachment> attachments) {}

    static final long MAX_ATTACHMENT_BYTES = 10L * 1024 * 1024;
    private static final Set<ChatStatus> OPEN = EnumSet.of(ChatStatus.PENDING_PAYMENT, ChatStatus.ACTIVE);

    private final ChatSettingsRepository settings;
    private final ChatSessionRepository sessions;
    private final ChatMessageRepository messages;
    private final ChatAttachmentRepository attachments;
    private final ChatBlockRepository blocks;
    private final PatientRepository patients;
    private final PatientClinicLinkRepository links;
    private final ClinicRepository clinics;
    private final ClinicMembershipRepository members;
    private final PlatformUserRepository users;
    private final CountryRegistry countries;
    private final ObjectProvider<PaymentService> payments;
    private final NotificationService notifications;
    private final RealtimePublisher realtime;
    private final JobQueue jobs;
    private final MongoTemplate mongo;
    private final DocumentStorage storage;
    private final MalwareScanner scanner;
    private final AuditService audit;
    @org.springframework.beans.factory.annotation.Autowired
    private com.smartclinic.billing.Entitlements entitlements;

    public ChatService(ChatSettingsRepository settings, ChatSessionRepository sessions, ChatMessageRepository messages,
                       ChatAttachmentRepository attachments, ChatBlockRepository blocks, PatientRepository patients,
                       PatientClinicLinkRepository links, ClinicRepository clinics, ClinicMembershipRepository members,
                       PlatformUserRepository users, CountryRegistry countries, ObjectProvider<PaymentService> payments,
                       NotificationService notifications, RealtimePublisher realtime, JobQueue jobs, MongoTemplate mongo,
                       DocumentStorage storage, MalwareScanner scanner, AuditService audit) {
        this.settings = settings;
        this.sessions = sessions;
        this.messages = messages;
        this.attachments = attachments;
        this.blocks = blocks;
        this.patients = patients;
        this.links = links;
        this.clinics = clinics;
        this.members = members;
        this.users = users;
        this.countries = countries;
        this.payments = payments;
        this.notifications = notifications;
        this.realtime = realtime;
        this.jobs = jobs;
        this.mongo = mongo;
        this.storage = storage;
        this.scanner = scanner;
        this.audit = audit;
    }

    // ===================== settings =====================

    public ChatSettings getSettings(TenantContext ctx, String doctorId) {
        requireDoctorMember(ctx.clinicId(), doctorId);
        return settings.findByClinicIdAndDoctorId(ctx.clinicId(), doctorId).orElseGet(() -> {
            var s = new ChatSettings();
            s.setClinicId(ctx.clinicId());
            s.setDoctorId(doctorId);
            return s;
        });
    }

    public ChatSettings saveSettings(TenantContext ctx, String doctorId, ChatSettings in) {
        requireDoctorMember(ctx.clinicId(), doctorId);
        boolean own = doctorId.equals(ctx.userId()) && ctx.has(Permission.CHAT_REPLY);
        if (!own && !ctx.has(Permission.CLINIC_SETTINGS_UPDATE)) {
            throw new BusinessException(ErrorCode.PERMISSION_DENIED, "Only the doctor or a clinic manager can change chat settings.");
        }
        if (in.isEnabled()) entitlements.requireFeature(ctx.organizationId(), com.smartclinic.billing.PlanCatalog.Feature.URGENT_CHAT);
        if (in.getPriceMinor() < 0 || in.getPriceMinor() > 100_000_000L) bad("Enter a valid price.");
        if (in.getMaxDurationHours() < 1 || in.getMaxDurationHours() > 168) bad("Session length must be 1–168 hours.");
        if (in.getExpectedReplyMinutes() < 5 || in.getExpectedReplyMinutes() > 2880) bad("Expected reply time must be 5–2880 minutes.");
        var s = settings.findByClinicIdAndDoctorId(ctx.clinicId(), doctorId).orElseGet(ChatSettings::new);
        s.setOrganizationId(ctx.organizationId());
        s.setClinicId(ctx.clinicId());
        s.setDoctorId(doctorId);
        s.setEnabled(in.isEnabled());
        s.setAcceptingNow(in.isAcceptingNow());
        s.setPriceMinor(in.getPriceMinor());
        s.setMaxDurationHours(in.getMaxDurationHours());
        s.setExpectedReplyMinutes(in.getExpectedReplyMinutes());
        s = settings.save(s);
        audit.record("CHAT_SETTINGS_UPDATED", "ChatSettings", s.getId(), AuditOutcome.SUCCESS, Map.of("doctorId", doctorId));
        return s;
    }

    /** Doctors at a clinic the patient is connected to who offer urgent chat. */
    public List<Offer> offers(String patientUserId, String clinicId) {
        requireConnection(patientUserId, clinicId);
        String currency = clinics.findById(clinicId).map(c -> c.getCurrency()).orElse(null);
        return settings.findByClinicIdAndEnabledTrue(clinicId).stream()
                .filter(s -> isActiveDoctor(clinicId, s.getDoctorId()))
                .map(s -> new Offer(s.getDoctorId(), users.findById(s.getDoctorId()).map(u -> u.getDisplayName()).orElse(""),
                        s.getPriceMinor(), currency, s.isAcceptingNow(), s.getExpectedReplyMinutes(), s.getMaxDurationHours()))
                .toList();
    }

    // ===================== request & activation =====================

    public RequestResult request(String patientUserId, String clinicId, String doctorId, String firstMessage, String idempotencyKey) {
        var patient = requireConnection(patientUserId, clinicId);
        var link = links.findByClinicIdAndPatientIdAndStatus(clinicId, patient.getId(), "ACTIVE").orElseThrow();
        var s = settings.findByClinicIdAndDoctorId(clinicId, doctorId).filter(ChatSettings::isEnabled)
                .filter(x -> isActiveDoctor(clinicId, doctorId))
                .filter(x -> entitlements.hasFeature(x.getOrganizationId(), com.smartclinic.billing.PlanCatalog.Feature.URGENT_CHAT))
                .orElseThrow(ChatService::unavailable);
        if (!s.isAcceptingNow()) throw new BusinessException(ErrorCode.CHAT_UNAVAILABLE, "The doctor isn't taking urgent chats right now.");
        if (blocks.findFirstByClinicIdAndDoctorIdAndPatientIdAndActiveTrue(clinicId, doctorId, patient.getId()).isPresent()) {
            audit.recordScoped(patientUserId, null, clinicId, "CHAT_REQUEST", "ChatSession", null, AuditOutcome.DENIED, Map.of("reason", "BLOCKED"));
            throw unavailable(); // deliberately generic
        }
        var open = sessions.findByClinicIdAndDoctorIdAndPatientIdAndStatusIn(clinicId, doctorId, patient.getId(), OPEN);
        if (!open.isEmpty()) {
            throw new BusinessException(ErrorCode.CHAT_ALREADY_OPEN, "You already have an open chat with this doctor.",
                    Map.of("sessionId", open.get(0).getId()));
        }
        String text = cleanText(firstMessage);
        if (text == null) bad("Describe your question to the doctor.");

        var clinic = clinics.findById(clinicId).orElseThrow();
        var cs = new ChatSession();
        cs.setOrganizationId(clinic.getOrganizationId());
        cs.setClinicId(clinicId);
        cs.setClinicName(clinic.getName());
        cs.setDoctorId(doctorId);
        cs.setDoctorName(users.findById(doctorId).map(u -> u.getDisplayName()).orElse(""));
        cs.setPatientId(patient.getId());
        cs.setPatientUserId(patientUserId);
        cs.setPatientName(link.getDemographics().getFullName());
        cs.setPriceMinor(s.getPriceMinor());
        cs.setCurrency(clinic.getCurrency());
        cs.setEmergencyNumber(countries.require(clinic.getCountryCode()).emergencyNumber());
        cs.setStatus(s.getPriceMinor() > 0 ? ChatStatus.PENDING_PAYMENT : ChatStatus.ACTIVE);
        cs.setLastMessageAt(Instant.now());
        cs = sessions.insert(cs);
        insertMessage(cs, ChatMessage.Sender.PATIENT, patientUserId, text, null, null);
        audit.recordScoped(patientUserId, cs.getOrganizationId(), clinicId, "CHAT_REQUESTED", "ChatSession", cs.getId(),
                AuditOutcome.SUCCESS, Map.of("doctorId", doctorId, "paid", s.getPriceMinor() > 0));

        if (s.getPriceMinor() == 0) {
            activate(cs.getId());
            return new RequestResult(sessions.findById(cs.getId()).orElseThrow(), null, null);
        }
        var user = users.findById(patientUserId).orElseThrow();
        try {
            var payment = payments.getObject().create(new PaymentService.CreateRequest(
                    cs.getOrganizationId(), clinicId, clinic.getName(), clinic.getCountryCode(), patientUserId, patient.getId(),
                    cs.getPatientName(), user.getEmail(), user.getPhone(), PaymentPurpose.URGENT_CHAT, cs.getId(),
                    "Urgent consultation — " + cs.getDoctorName() + " — " + clinic.getName(),
                    s.getPriceMinor(), clinic.getCurrency(), java.util.Currency.getInstance(clinic.getCurrency()).getDefaultFractionDigits(),
                    idempotencyKey));
            cs.setPaymentId(payment.getId());
            cs = sessions.save(cs);
            return new RequestResult(cs, payment.getId(), payment.getCheckoutUrl());
        } catch (RuntimeException e) {
            cancelUnpaid(cs.getId());
            throw e;
        }
    }

    /** Called when the chat's payment is confirmed (or immediately for free chats). Idempotent. */
    public boolean activate(String sessionId) {
        var cs = sessions.findById(sessionId).orElse(null);
        if (cs == null) return false;
        if (blocks.findFirstByClinicIdAndDoctorIdAndPatientIdAndActiveTrue(cs.getClinicId(), cs.getDoctorId(), cs.getPatientId()).isPresent()) {
            return false;
        }
        int hours = settings.findByClinicIdAndDoctorId(cs.getClinicId(), cs.getDoctorId()).map(ChatSettings::getMaxDurationHours).orElse(24);
        Instant now = Instant.now();
        var updated = mongo.findAndModify(
                new Query(Criteria.where("_id").is(sessionId).and("status").in(ChatStatus.PENDING_PAYMENT, ChatStatus.CANCELLED, ChatStatus.ACTIVE)
                        .and("openedAt").is(null)),
                new Update().set("status", ChatStatus.ACTIVE).set("openedAt", now).set("expiresAt", now.plus(Duration.ofHours(hours)))
                        .set("lastMessageAt", now).set("unreadForDoctor", 1),
                FindAndModifyOptions.options().returnNew(true), ChatSession.class);
        if (updated == null) {
            var current = sessions.findById(sessionId);
            return current.isPresent() && current.get().getStatus() == ChatStatus.ACTIVE;
        }
        insertMessage(updated, ChatMessage.Sender.SYSTEM, null, null, "CHAT_OPENED", null);
        jobs.enqueueAt(ChatExpiryJob.TYPE, updated.getOrganizationId(), updated.getClinicId(), Map.of("sessionId", sessionId), updated.getExpiresAt());
        notifications.notify(updated.getDoctorId(), NotificationType.CHAT_REQUEST_RECEIVED, updated.getOrganizationId(), updated.getClinicId(),
                Map.of("patient", updated.getPatientName()), "/chat?session=" + sessionId);
        push(updated, updated.getDoctorId(), "SESSION", null, false);
        push(updated, updated.getPatientUserId(), "SESSION", null, false);
        audit.recordScoped(null, updated.getOrganizationId(), updated.getClinicId(), "CHAT_ACTIVATED", "ChatSession", sessionId,
                AuditOutcome.SUCCESS, Map.of());
        return true;
    }

    /** Payment failed or expired before the chat opened. */
    public void cancelUnpaid(String sessionId) {
        mongo.updateFirst(new Query(Criteria.where("_id").is(sessionId).and("status").is(ChatStatus.PENDING_PAYMENT)),
                new Update().set("status", ChatStatus.CANCELLED).set("closedAt", Instant.now()), ChatSession.class);
    }

    // ===================== messaging =====================

    public ChatMessage sendAsPatient(String userId, String sessionId, String text) {
        var cs = patientSession(userId, sessionId);
        return send(cs, ChatMessage.Sender.PATIENT, userId, cleanRequired(text), null);
    }

    public ChatMessage sendAsDoctor(TenantContext ctx, String sessionId, String text) {
        var cs = doctorSession(ctx, sessionId);
        return send(cs, ChatMessage.Sender.DOCTOR, ctx.userId(), cleanRequired(text), null);
    }

    public ChatMessage attachAsPatient(String userId, String sessionId, MultipartFile file, String text) {
        var cs = patientSession(userId, sessionId);
        return send(cs, ChatMessage.Sender.PATIENT, userId, cleanText(text), storeAttachment(cs, userId, file));
    }

    public ChatMessage attachAsDoctor(TenantContext ctx, String sessionId, MultipartFile file, String text) {
        var cs = doctorSession(ctx, sessionId);
        return send(cs, ChatMessage.Sender.DOCTOR, ctx.userId(), cleanText(text), storeAttachment(cs, ctx.userId(), file));
    }

    private ChatMessage send(ChatSession cs, ChatMessage.Sender sender, String userId, String text, ChatAttachment attachment) {
        if (cs.getStatus() != ChatStatus.ACTIVE) throw new BusinessException(ErrorCode.CHAT_NOT_ACTIVE, "This chat is not open.");
        if (cs.getExpiresAt() != null && cs.getExpiresAt().isBefore(Instant.now())) {
            throw new BusinessException(ErrorCode.CHAT_NOT_ACTIVE, "This chat has ended.");
        }
        var msg = insertMessage(cs, sender, userId, text, null, attachment == null ? null : List.of(attachment.getId()));
        boolean fromPatient = sender == ChatMessage.Sender.PATIENT;
        String counter = fromPatient ? "unreadForDoctor" : "unreadForPatient";
        Update u = new Update().inc(counter, 1).set("lastMessageAt", msg.getCreatedAt());
        if (!fromPatient) u.set("doctorReplied", true);
        // returnNew=false gives the counter *before* this message, to notify only on the first unread one.
        var before = mongo.findAndModify(new Query(Criteria.where("_id").is(cs.getId())), u,
                FindAndModifyOptions.options().returnNew(false), ChatSession.class);
        var after = sessions.findById(cs.getId()).orElseThrow();
        if (fromPatient) {
            push(after, after.getDoctorId(), "MESSAGE", msg.getId(), after.isDoctorNotificationsMuted());
            if (before != null && before.getUnreadForDoctor() == 0 && !after.isDoctorNotificationsMuted()) {
                notifications.notify(after.getDoctorId(), NotificationType.CHAT_MESSAGE_RECEIVED, after.getOrganizationId(), after.getClinicId(),
                        Map.of("patient", after.getPatientName()), "/chat?session=" + after.getId());
            }
        } else {
            push(after, after.getPatientUserId(), "MESSAGE", msg.getId(), false);
            if (before != null && before.getUnreadForPatient() == 0) {
                notifications.notify(after.getPatientUserId(), NotificationType.CHAT_REPLY_RECEIVED, null, null,
                        Map.of("doctor", after.getDoctorName()), "/me/chat/" + after.getId());
            }
        }
        return msg;
    }

    public void markReadByPatient(String userId, String sessionId) {
        patientSession(userId, sessionId);
        mongo.updateFirst(new Query(Criteria.where("_id").is(sessionId)), new Update().set("unreadForPatient", 0), ChatSession.class);
    }

    public void markReadByDoctor(TenantContext ctx, String sessionId) {
        doctorSession(ctx, sessionId);
        mongo.updateFirst(new Query(Criteria.where("_id").is(sessionId)), new Update().set("unreadForDoctor", 0), ChatSession.class);
    }

    // ===================== doctor controls =====================

    public ChatSession setMuted(TenantContext ctx, String sessionId, boolean muted) {
        var cs = doctorSession(ctx, sessionId);
        cs.setDoctorNotificationsMuted(muted);
        cs = sessions.save(cs);
        audit.record(muted ? "CHAT_MUTED" : "CHAT_UNMUTED", "ChatSession", sessionId, AuditOutcome.SUCCESS, Map.of());
        return cs;
    }

    public ChatSession closeByDoctor(TenantContext ctx, String sessionId, String summary) {
        return close(doctorSession(ctx, sessionId), ctx.userId(), cleanText(summary), "CHAT_CLOSED_BY_DOCTOR");
    }

    public ChatSession closeByPatient(String userId, String sessionId) {
        return close(patientSession(userId, sessionId), userId, null, "CHAT_CLOSED_BY_PATIENT");
    }

    private ChatSession close(ChatSession cs, String actor, String summary, String systemKey) {
        if (cs.getStatus() != ChatStatus.ACTIVE) throw new BusinessException(ErrorCode.CHAT_NOT_ACTIVE, "This chat is not open.");
        var updated = mongo.findAndModify(new Query(Criteria.where("_id").is(cs.getId()).and("status").is(ChatStatus.ACTIVE)),
                new Update().set("status", ChatStatus.CLOSED).set("closedAt", Instant.now()).set("closedBy", actor).set("summary", summary),
                FindAndModifyOptions.options().returnNew(true), ChatSession.class);
        if (updated == null) throw new BusinessException(ErrorCode.CHAT_NOT_ACTIVE, "This chat is not open.");
        insertMessage(updated, ChatMessage.Sender.SYSTEM, null, null, systemKey, null);
        boolean byDoctor = actor.equals(updated.getDoctorId());
        if (byDoctor) {
            notifications.notify(updated.getPatientUserId(), NotificationType.CHAT_CLOSED, null, null,
                    Map.of("doctor", updated.getDoctorName()), "/me/chat/" + updated.getId());
        }
        push(updated, updated.getDoctorId(), "SESSION", null, true);
        push(updated, updated.getPatientUserId(), "SESSION", null, false);
        audit.recordScoped(actor, updated.getOrganizationId(), updated.getClinicId(), "CHAT_CLOSED", "ChatSession", updated.getId(),
                AuditOutcome.SUCCESS, Map.of("byDoctor", byDoctor));
        return updated;
    }

    public ChatBlock block(TenantContext ctx, String patientId, String reason) {
        if (!ctx.has(Permission.CHAT_BLOCK)) throw new BusinessException(ErrorCode.PERMISSION_DENIED, "You can't block patients.");
        links.findByClinicIdAndPatientIdAndStatus(ctx.clinicId(), patientId, "ACTIVE")
                .orElseThrow(() -> new BusinessException(ErrorCode.PATIENT_NOT_FOUND, "Patient record was not found."));
        var existing = blocks.findFirstByClinicIdAndDoctorIdAndPatientIdAndActiveTrue(ctx.clinicId(), ctx.userId(), patientId);
        if (existing.isPresent()) return existing.get();
        var b = new ChatBlock();
        b.setOrganizationId(ctx.organizationId());
        b.setClinicId(ctx.clinicId());
        b.setDoctorId(ctx.userId());
        b.setPatientId(patientId);
        b.setReason(cleanText(reason));
        b.setCreatedBy(ctx.userId());
        b.setCreatedAt(Instant.now());
        b = blocks.insert(b);
        for (var cs : sessions.findByClinicIdAndDoctorIdAndPatientIdAndStatusIn(ctx.clinicId(), ctx.userId(), patientId, OPEN)) {
            if (cs.getStatus() == ChatStatus.ACTIVE) {
                close(cs, ctx.userId(), null, "CHAT_CLOSED_BY_DOCTOR");
                refundIfUnanswered(cs.getId(), "DOCTOR_BLOCKED_BEFORE_REPLY");
            } else {
                cancelUnpaid(cs.getId());
            }
        }
        audit.record("CHAT_PATIENT_BLOCKED", "ChatBlock", b.getId(), AuditOutcome.SUCCESS, Map.of("patientId", patientId));
        return b;
    }

    public void unblock(TenantContext ctx, String patientId) {
        blocks.findFirstByClinicIdAndDoctorIdAndPatientIdAndActiveTrue(ctx.clinicId(), ctx.userId(), patientId).ifPresent(b -> {
            b.setActive(false);
            b.setLiftedBy(ctx.userId());
            b.setLiftedAt(Instant.now());
            blocks.save(b);
            audit.record("CHAT_PATIENT_UNBLOCKED", "ChatBlock", b.getId(), AuditOutcome.SUCCESS, Map.of("patientId", patientId));
        });
    }

    public List<ChatBlock> blocks(TenantContext ctx) {
        return blocks.findByClinicIdAndDoctorIdAndActiveTrue(ctx.clinicId(), ctx.userId());
    }

    // ===================== expiry =====================

    /** Session time is over. If the doctor never replied, the patient is refunded in full. */
    public void expire(String sessionId) {
        var cs = sessions.findById(sessionId).orElse(null);
        if (cs == null || cs.getStatus() != ChatStatus.ACTIVE || cs.getExpiresAt() == null || cs.getExpiresAt().isAfter(Instant.now().plusSeconds(5))) return;
        var updated = mongo.findAndModify(new Query(Criteria.where("_id").is(sessionId).and("status").is(ChatStatus.ACTIVE)),
                new Update().set("status", ChatStatus.EXPIRED).set("closedAt", Instant.now()),
                FindAndModifyOptions.options().returnNew(true), ChatSession.class);
        if (updated == null) return;
        insertMessage(updated, ChatMessage.Sender.SYSTEM, null, null, updated.isDoctorReplied() ? "CHAT_EXPIRED" : "CHAT_EXPIRED_REFUNDED", null);
        refundIfUnanswered(sessionId, "DOCTOR_DID_NOT_REPLY");
        notifications.notify(updated.getPatientUserId(), NotificationType.CHAT_CLOSED, null, null,
                Map.of("doctor", updated.getDoctorName()), "/me/chat/" + sessionId);
        push(updated, updated.getDoctorId(), "SESSION", null, true);
        push(updated, updated.getPatientUserId(), "SESSION", null, false);
    }

    void refundIfUnanswered(String sessionId, String reason) {
        var cs = sessions.findById(sessionId).orElse(null);
        if (cs == null || cs.isDoctorReplied() || cs.getPaymentId() == null) return;
        var ps = payments.getObject();
        ps.latestFor(PaymentPurpose.URGENT_CHAT, sessionId).filter(p -> p.getStatus() == PaymentStatus.PAID).ifPresent(p -> {
            try {
                ps.refund(null, p, null, reason);
            } catch (RuntimeException e) {
                audit.recordScoped(null, cs.getOrganizationId(), cs.getClinicId(), "PAYMENT_AUTO_REFUND_FAILED", "PaymentTransaction",
                        p.getId(), AuditOutcome.FAILURE, Map.of("reason", reason));
            }
        });
    }

    // ===================== reading =====================

    public List<ChatSession> doctorSessions(TenantContext ctx) {
        return sessions.findByClinicIdAndDoctorIdOrderByLastMessageAtDesc(ctx.clinicId(), ctx.userId()).stream()
                .filter(s -> s.getStatus() != ChatStatus.PENDING_PAYMENT && s.getStatus() != ChatStatus.CANCELLED).toList();
    }

    public List<ChatSession> patientSessions(String userId) {
        return sessions.findByPatientUserIdOrderByCreatedAtDesc(userId);
    }

    public SessionView doctorView(TenantContext ctx, String sessionId, Instant before) {
        var cs = doctorSession(ctx, sessionId);
        audit.record("CHAT_VIEWED", "ChatSession", sessionId, AuditOutcome.SUCCESS, Map.of());
        return view(cs, before);
    }

    public SessionView patientView(String userId, String sessionId, Instant before) {
        return view(patientSession(userId, sessionId), before);
    }

    private SessionView view(ChatSession cs, Instant before) {
        var page = PageRequest.of(0, 100);
        List<ChatMessage> fetched = before == null
                ? messages.findBySessionIdOrderByCreatedAtDesc(cs.getId(), page)
                : messages.findBySessionIdAndCreatedAtBeforeOrderByCreatedAtDesc(cs.getId(), before, page);
        List<ChatMessage> list = new java.util.ArrayList<ChatMessage>(fetched);
        Collections.reverse(list);
        Set<String> ids = new HashSet<>();
        list.forEach(m -> { if (m.getAttachmentIds() != null) ids.addAll(m.getAttachmentIds()); });
        Map<String, ChatAttachment> att = new HashMap<>();
        if (!ids.isEmpty()) attachments.findByIdInAndSessionId(ids, cs.getId()).forEach(a -> att.put(a.getId(), a));
        return new SessionView(cs, list, att);
    }

    /** Attachment content for a participant: the session's patient, or its doctor while still an active member of the clinic. */
    public record AttachmentContent(ChatAttachment attachment, InputStream stream) {}

    public AttachmentContent attachmentContent(String userId, String attachmentId) {
        var a = attachments.findById(attachmentId).orElseThrow(ChatService::notFound);
        var cs = sessions.findById(a.getSessionId()).orElseThrow(ChatService::notFound);
        boolean patient = userId.equals(cs.getPatientUserId());
        boolean doctor = userId.equals(cs.getDoctorId()) && isActiveDoctor(cs.getClinicId(), userId);
        if (!patient && !doctor) {
            audit.recordScoped(userId, cs.getOrganizationId(), cs.getClinicId(), "CHAT_ATTACHMENT_ACCESS", "ChatAttachment", attachmentId,
                    AuditOutcome.DENIED, Map.of());
            throw notFound();
        }
        return new AttachmentContent(a, storage.get(a.getStorageKey()));
    }

    // ===================== helpers =====================

    private ChatAttachment storeAttachment(ChatSession cs, String userId, MultipartFile file) {
        if (cs.getStatus() != ChatStatus.ACTIVE) throw new BusinessException(ErrorCode.CHAT_NOT_ACTIVE, "This chat is not open.");
        if (file == null || file.isEmpty()) throw new BusinessException(ErrorCode.FILE_EMPTY, "Choose a file to send.");
        if (file.getSize() > MAX_ATTACHMENT_BYTES) throw new BusinessException(ErrorCode.FILE_TOO_LARGE, "Files in chat can be up to 10 MB.");
        FileTypeDetector.Detected type;
        try (InputStream in = new BufferedInputStream(file.getInputStream())) {
            byte[] head = new byte[FileTypeDetector.HEAD_BYTES];
            int n = in.readNBytes(head, 0, head.length);
            type = FileTypeDetector.detect(head, n).filter(t -> t.kind() == MediaKind.IMAGE || t.kind() == MediaKind.PDF)
                    .orElseThrow(() -> new BusinessException(ErrorCode.UNSUPPORTED_FILE_TYPE, "Only photos and PDF files can be sent in chat."));
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
        MalwareScanner.Result scan;
        try (InputStream in = file.getInputStream()) {
            scan = scanner.scan(in);
        } catch (MalwareScanner.ScannerUnavailableException e) {
            throw new BusinessException(ErrorCode.SCANNER_UNAVAILABLE, "The virus scanner isn't available right now. Try again in a few minutes.");
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
        if (scan instanceof MalwareScanner.Infected) {
            audit.recordScoped(userId, cs.getOrganizationId(), cs.getClinicId(), "CHAT_ATTACHMENT_REJECTED", "ChatSession", cs.getId(),
                    AuditOutcome.DENIED, Map.of("reason", "MALWARE"));
            throw new BusinessException(ErrorCode.DOCUMENT_BLOCKED, "This file contains a virus or malware and was rejected.");
        }
        String id = new ObjectId().toHexString();
        String key = "chat/" + cs.getClinicId() + "/" + cs.getId() + "/" + id + "." + type.extension();
        String sha;
        try (InputStream raw = file.getInputStream()) {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            storage.put(key, new DigestInputStream(raw, md), file.getSize(), type.contentType());
            sha = HexFormat.of().formatHex(md.digest());
        } catch (Exception e) {
            throw new IllegalStateException("Upload failed", e);
        }
        var a = new ChatAttachment();
        a.setId(id);
        a.setSessionId(cs.getId());
        a.setClinicId(cs.getClinicId());
        a.setUploadedBy(userId);
        a.setFileName(com.smartclinic.documents.service.DocumentServiceNames.safe(file.getOriginalFilename(), type.extension()));
        a.setContentType(type.contentType());
        a.setMediaKind(type.kind().name());
        a.setSizeBytes(file.getSize());
        a.setSha256(sha);
        a.setStorageKey(key);
        a.setCreatedAt(Instant.now());
        return attachments.insert(a);
    }

    /** A line in the conversation written by the system (e.g. "Video call · 5:12"); both sides are told. */
    public ChatMessage recordSystemMessage(ChatSession cs, String systemKey, String text) {
        var msg = insertMessage(cs, ChatMessage.Sender.SYSTEM, null, text, systemKey, null);
        mongo.updateFirst(new Query(Criteria.where("_id").is(cs.getId())), new Update().set("lastMessageAt", msg.getCreatedAt()), ChatSession.class);
        push(cs, cs.getDoctorId(), "MESSAGE", msg.getId(), true);
        push(cs, cs.getPatientUserId(), "MESSAGE", msg.getId(), true);
        return msg;
    }

    private ChatMessage insertMessage(ChatSession cs, ChatMessage.Sender sender, String userId, String text, String systemKey, List<String> att) {
        var m = new ChatMessage();
        m.setSessionId(cs.getId());
        m.setClinicId(cs.getClinicId());
        m.setSender(sender);
        m.setSenderUserId(userId);
        m.setText(text);
        m.setSystemKey(systemKey);
        m.setAttachmentIds(att);
        m.setCreatedAt(Instant.now());
        return messages.insert(m);
    }

    private void push(ChatSession cs, String userId, String event, String messageId, boolean muted) {
        Map<String, Object> payload = new HashMap<>();
        payload.put("event", event);
        payload.put("sessionId", cs.getId());
        payload.put("status", cs.getStatus().name());
        payload.put("muted", muted);
        if (messageId != null) payload.put("messageId", messageId);
        realtime.toUser(userId, "chat", payload);
    }

    private ChatSession doctorSession(TenantContext ctx, String sessionId) {
        return sessions.findByIdAndClinicIdAndDoctorId(sessionId, ctx.clinicId(), ctx.userId()).orElseThrow(() -> {
            audit.record("CHAT_ACCESS", "ChatSession", sessionId, AuditOutcome.DENIED, Map.of("reason", "NOT_PARTICIPANT"));
            return notFound();
        });
    }

    private ChatSession patientSession(String userId, String sessionId) {
        return sessions.findByIdAndPatientUserId(sessionId, userId).orElseThrow(ChatService::notFound);
    }

    private com.smartclinic.patients.domain.Patient requireConnection(String userId, String clinicId) {
        var p = patients.findByPlatformUserId(userId)
                .orElseThrow(() -> new BusinessException(ErrorCode.VALIDATION_FAILED, "Create your profile first."));
        links.findByClinicIdAndPatientIdAndStatus(clinicId, p.getId(), "ACTIVE")
                .orElseThrow(() -> new BusinessException(ErrorCode.CLINIC_NOT_FOUND, "You are not connected to this clinic."));
        return p;
    }

    private boolean isActiveDoctor(String clinicId, String userId) {
        var m = members.findByClinicIdAndUserIdAndStatus(clinicId, userId, MembershipStatus.ACTIVE);
        return m.isPresent() && m.get().getRoles().contains(SystemRole.DOCTOR.name());
    }

    private void requireDoctorMember(String clinicId, String doctorId) {
        if (!isActiveDoctor(clinicId, doctorId)) throw new BusinessException(ErrorCode.DOCTOR_NOT_IN_CLINIC, "This doctor doesn't work at this clinic.");
    }

    private static String cleanText(String s) {
        if (s == null || s.isBlank()) return null;
        String t = s.strip();
        if (t.length() > 4000) throw new BusinessException(ErrorCode.VALIDATION_FAILED, "Messages can be up to 4000 characters.");
        return t;
    }

    private static String cleanRequired(String s) {
        String t = cleanText(s);
        if (t == null) throw new BusinessException(ErrorCode.VALIDATION_FAILED, "Write a message.");
        return t;
    }

    private static void bad(String m) { throw new BusinessException(ErrorCode.VALIDATION_FAILED, m); }
    private static BusinessException notFound() { return new BusinessException(ErrorCode.CHAT_NOT_FOUND, "Chat not found."); }
    private static BusinessException unavailable() { return new BusinessException(ErrorCode.CHAT_UNAVAILABLE, "This doctor isn't available for urgent chat."); }
}
