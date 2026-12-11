package com.smartclinic.chat;

import com.jayway.jsonpath.JsonPath;
import com.smartclinic.chat.service.ChatService;
import com.smartclinic.support.IntegrationTestBase;
import com.smartclinic.tenancy.domain.ClinicMembership;
import com.smartclinic.tenancy.repo.ClinicMembershipRepository;
import com.smartclinic.tenancy.repo.PlatformUserLookup;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;
import org.springframework.mock.web.MockMultipartFile;

import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/** Epic 12 / blueprint scenario 5: paid urgent chat, mute, block, refunds, attachments and privacy. */
class ChatIT extends IntegrationTestBase {
    static final byte[] PNG = {(byte) 0x89, 'P', 'N', 'G', 0x0D, 0x0A, 0x1A, 0x0A, 1, 2, 3};

    @Autowired PlatformUserLookup userLookup;
    @Autowired ClinicMembershipRepository clinicMembers;
    @Autowired ChatService chatService;
    @Autowired MongoTemplate mongo;

    Tenant clinic;
    String doctorId;
    String pt;
    String patientId;

    @BeforeEach
    void setUp() throws Exception {
        String doctorEmail = uniqueEmail("dr.chat");
        clinic = onboard(doctorEmail, "Chat Clinic");
        doctorId = userLookup.idForEmail(doctorEmail);
        mvc.perform(scoped(put("/api/v1/clinics/" + clinic.clinicId() + "/doctors/" + doctorId + "/chat-settings"), clinic)
                        .content("{\"enabled\":true,\"acceptingNow\":true,\"priceMinor\":20000,\"maxDurationHours\":24,\"expectedReplyMinutes\":60}"))
                .andExpect(status().isOk());
        String email = uniqueEmail("pt.chat");
        register(email, "PATIENT");
        pt = login(email).token();
        mvc.perform(authed(put("/api/v1/me/patient-profile"), pt).content("{\"fullName\":\"Chat Patient\"}")).andExpect(status().isOk());
        String code = JsonPath.read(mvc.perform(authed(post("/api/v1/me/patient-profile/share-code"), pt))
                .andReturn().getResponse().getContentAsString(), "$.data.code");
        patientId = JsonPath.read(mvc.perform(scoped(post("/api/v1/patients/connect"), clinic).content("{\"code\":\"" + code + "\"}"))
                .andReturn().getResponse().getContentAsString(), "$.data.id");
    }

    /** Requests and pays; returns the session id. */
    private String openPaidChat() throws Exception {
        String r = mvc.perform(authed(post("/api/v1/me/chat/requests"), pt).header("Idempotency-Key", UUID.randomUUID().toString())
                        .content("{\"clinicId\":\"" + clinic.clinicId() + "\",\"doctorId\":\"" + doctorId + "\",\"message\":\"Fever since yesterday\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.session.status").value("PENDING_PAYMENT"))
                .andExpect(jsonPath("$.data.session.emergencyNumber").value("123"))
                .andReturn().getResponse().getContentAsString();
        String sessionId = JsonPath.read(r, "$.data.session.id");
        String paymentId = JsonPath.read(r, "$.data.paymentId");
        // Not visible to the doctor and can't be used before payment.
        mvc.perform(authed(post("/api/v1/me/chat/sessions/" + sessionId + "/messages"), pt).content("{\"text\":\"hello?\"}"))
                .andExpect(status().isConflict());
        mvc.perform(authed(post("/api/v1/me/payments/" + paymentId + "/sandbox-complete"), pt).content("{\"success\":true}"))
                .andExpect(status().isOk());
        return sessionId;
    }

    private List<String> types(String token) throws Exception {
        return JsonPath.read(mvc.perform(authed(get("/api/v1/notifications"), token)).andReturn().getResponse().getContentAsString(), "$.data.items[*].type");
    }

    private int unreadForDoctor(String sessionId) throws Exception {
        return JsonPath.read(mvc.perform(scoped(get("/api/v1/chat/sessions/" + sessionId), clinic)).andReturn().getResponse().getContentAsString(),
                "$.data.session.unreadForDoctor");
    }

    @Test
    void videoCallSignalsAreRelayedOnlyWhileTheChatIsOpenAndTheCallIsLogged() throws Exception {
        mvc.perform(authed(get("/api/v1/calls/ice-servers"), pt)).andExpect(status().isOk())
                .andExpect(jsonPath("$.data[0].urls[0]").exists());
        String id = openPaidChat();
        mvc.perform(scoped(post("/api/v1/chat/sessions/" + id + "/call"), clinic).content("{\"type\":\"RING\"}")).andExpect(status().isOk());
        mvc.perform(authed(post("/api/v1/me/chat/sessions/" + id + "/call"), pt)
                .content("{\"type\":\"OFFER\",\"data\":{\"type\":\"offer\",\"sdp\":\"v=0\"}}")).andExpect(status().isOk());
        mvc.perform(authed(post("/api/v1/me/chat/sessions/" + id + "/call"), pt).content("{\"type\":\"NOT_A_SIGNAL\"}"))
                .andExpect(status().is4xxClientError());
        // Someone else can't send call messages into this chat.
        String other = uniqueEmail("pt.other");
        register(other, "PATIENT");
        mvc.perform(authed(post("/api/v1/me/chat/sessions/" + id + "/call"), login(other).token()).content("{\"type\":\"RING\"}"))
                .andExpect(status().isNotFound());

        mvc.perform(scoped(post("/api/v1/chat/sessions/" + id + "/call"), clinic).content("{\"type\":\"END\",\"durationSeconds\":125}"))
                .andExpect(status().isOk());
        String view = mvc.perform(authed(get("/api/v1/me/chat/sessions/" + id), pt)).andReturn().getResponse().getContentAsString();
        assertThat((List<String>) JsonPath.read(view, "$.data.messages[*].systemKey")).contains("VIDEO_CALL");

        mvc.perform(scoped(post("/api/v1/chat/sessions/" + id + "/close"), clinic).content("{\"summary\":\"ok\"}")).andExpect(status().isOk());
        mvc.perform(authed(post("/api/v1/me/chat/sessions/" + id + "/call"), pt).content("{\"type\":\"RING\"}"))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.error.code").value("CALL_NOT_ALLOWED"));
    }

    @Test
    void paidChatOpensAndMessagesFlowBothWays() throws Exception {
        String id = openPaidChat();
        String view = mvc.perform(scoped(get("/api/v1/chat/sessions/" + id), clinic))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.session.status").value("ACTIVE"))
                .andReturn().getResponse().getContentAsString();
        assertThat((List<String>) JsonPath.read(view, "$.data.messages[*].sender")).containsExactly("PATIENT", "SYSTEM");
        assertThat(types(clinic.token())).contains("CHAT_REQUEST_RECEIVED");

        mvc.perform(scoped(post("/api/v1/chat/sessions/" + id + "/messages"), clinic).content("{\"text\":\"Any cough or breathing difficulty?\"}"))
                .andExpect(status().isOk());
        assertThat(types(pt)).contains("CHAT_REPLY_RECEIVED");
        mvc.perform(authed(get("/api/v1/me/chat/sessions/" + id), pt)).andExpect(jsonPath("$.data.session.unreadForPatient").value(1));
        mvc.perform(authed(post("/api/v1/me/chat/sessions/" + id + "/read"), pt)).andExpect(status().isOk());
        mvc.perform(authed(get("/api/v1/me/chat/sessions/" + id), pt)).andExpect(jsonPath("$.data.session.unreadForPatient").value(0));

        mvc.perform(scoped(post("/api/v1/chat/sessions/" + id + "/close"), clinic).content("{\"summary\":\"Paracetamol, fluids; visit if worse\"}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.status").value("CLOSED"));
        mvc.perform(authed(post("/api/v1/me/chat/sessions/" + id + "/messages"), pt).content("{\"text\":\"thanks\"}"))
                .andExpect(status().isConflict());
        mvc.perform(authed(get("/api/v1/me/chat/sessions/" + id), pt))
                .andExpect(jsonPath("$.data.session.summary").value("Paracetamol, fluids; visit if worse"));
    }

    @Test
    void mutingStopsNotificationsButNotDelivery() throws Exception {
        String id = openPaidChat();
        mvc.perform(scoped(post("/api/v1/chat/sessions/" + id + "/read"), clinic)).andExpect(status().isOk());
        mvc.perform(authed(post("/api/v1/notifications/read-all"), clinic.token())).andExpect(status().isOk());

        mvc.perform(scoped(post("/api/v1/chat/sessions/" + id + "/mute"), clinic)).andExpect(jsonPath("$.data.doctorNotificationsMuted").value(true));
        mvc.perform(authed(post("/api/v1/me/chat/sessions/" + id + "/messages"), pt).content("{\"text\":\"Now 39.5\"}")).andExpect(status().isOk());
        assertThat(unreadForDoctor(id)).isEqualTo(1);   // delivered
        mvc.perform(authed(get("/api/v1/notifications/unread-count"), clinic.token())).andExpect(jsonPath("$.data.count").value(0)); // but silent

        mvc.perform(scoped(post("/api/v1/chat/sessions/" + id + "/read"), clinic)).andExpect(status().isOk());
        mvc.perform(scoped(post("/api/v1/chat/sessions/" + id + "/unmute"), clinic)).andExpect(status().isOk());
        mvc.perform(authed(post("/api/v1/me/chat/sessions/" + id + "/messages"), pt).content("{\"text\":\"And a rash\"}")).andExpect(status().isOk());
        mvc.perform(authed(get("/api/v1/notifications/unread-count"), clinic.token())).andExpect(jsonPath("$.data.count").value(1));
    }

    @Test
    void blockingClosesTheChatRefundsIfUnansweredAndPreventsNewRequests() throws Exception {
        String id = openPaidChat();
        String paymentId = JsonPath.read(mvc.perform(authed(get("/api/v1/me/chat/sessions/" + id), pt)).andReturn().getResponse().getContentAsString(),
                "$.data.session.paymentId");
        mvc.perform(scoped(post("/api/v1/chat/patients/" + patientId + "/block"), clinic).content("{\"reason\":\"Abusive messages\"}"))
                .andExpect(status().isOk());
        mvc.perform(authed(get("/api/v1/me/chat/sessions/" + id), pt)).andExpect(jsonPath("$.data.session.status").value("CLOSED"));
        mvc.perform(authed(get("/api/v1/me/payments/" + paymentId), pt)).andExpect(jsonPath("$.data.status").value("REFUNDED"));

        mvc.perform(authed(post("/api/v1/me/chat/requests"), pt)
                        .content("{\"clinicId\":\"" + clinic.clinicId() + "\",\"doctorId\":\"" + doctorId + "\",\"message\":\"Again\"}"))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.error.code").value("CHAT_UNAVAILABLE"));

        mvc.perform(scoped(delete("/api/v1/chat/patients/" + patientId + "/block"), clinic)).andExpect(status().isOk());
        mvc.perform(authed(post("/api/v1/me/chat/requests"), pt)
                        .content("{\"clinicId\":\"" + clinic.clinicId() + "\",\"doctorId\":\"" + doctorId + "\",\"message\":\"Again\"}"))
                .andExpect(status().isOk());
    }

    @Test
    void expiredChatWithoutAReplyIsRefunded() throws Exception {
        String id = openPaidChat();
        mongo.updateFirst(new Query(Criteria.where("_id").is(id)), new Update().set("expiresAt", Instant.now().minusSeconds(60)),
                com.smartclinic.chat.domain.ChatSession.class);
        chatService.expire(id);
        String s = mvc.perform(authed(get("/api/v1/me/chat/sessions/" + id), pt)).andReturn().getResponse().getContentAsString();
        assertThat((String) JsonPath.read(s, "$.data.session.status")).isEqualTo("EXPIRED");
        String paymentId = JsonPath.read(s, "$.data.session.paymentId");
        mvc.perform(authed(get("/api/v1/me/payments/" + paymentId), pt)).andExpect(jsonPath("$.data.status").value("REFUNDED"));
    }

    @Test
    void attachmentsAndPrivacy() throws Exception {
        String id = openPaidChat();
        String msg = mvc.perform(multipart("/api/v1/me/chat/sessions/" + id + "/attachments")
                        .file(new MockMultipartFile("file", "rash.png", "image/png", PNG)).param("text", "Photo of the rash")
                        .header("Authorization", "Bearer " + pt))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        String attachmentId = JsonPath.read(msg, "$.data.attachmentIds[0]");
        mvc.perform(multipart("/api/v1/me/chat/sessions/" + id + "/attachments")
                        .file(new MockMultipartFile("file", "x.png", "image/png", new byte[]{'M', 'Z', 0, 0}))
                        .header("Authorization", "Bearer " + pt))
                .andExpect(status().isUnsupportedMediaType());

        mvc.perform(get("/api/v1/chat-attachments/" + attachmentId + "/content").header("Authorization", "Bearer " + clinic.token()))
                .andExpect(status().isOk()).andExpect(header().string("Content-Type", "image/png"));

        // Another doctor in the same clinic, another patient and another clinic can't see this chat.
        String email2 = uniqueEmail("dr.chat2");
        register(email2, "DOCTOR");
        var cm = new ClinicMembership();
        cm.setOrganizationId(clinic.orgId());
        cm.setClinicId(clinic.clinicId());
        cm.setUserId(userLookup.idForEmail(email2));
        cm.setRoles(Set.of("DOCTOR"));
        cm.setJoinedAt(Instant.now());
        clinicMembers.save(cm);
        Tenant doctor2 = new Tenant(login(email2).token(), clinic.orgId(), clinic.clinicId());
        mvc.perform(scoped(get("/api/v1/chat/sessions/" + id), doctor2)).andExpect(status().isNotFound());
        mvc.perform(scoped(post("/api/v1/chat/sessions/" + id + "/messages"), doctor2).content("{\"text\":\"hi\"}")).andExpect(status().isNotFound());
        mvc.perform(get("/api/v1/chat-attachments/" + attachmentId + "/content").header("Authorization", "Bearer " + doctor2.token()))
                .andExpect(status().isNotFound());

        String other = uniqueEmail("pt.chat.other");
        register(other, "PATIENT");
        String ot = login(other).token();
        mvc.perform(authed(get("/api/v1/me/chat/sessions/" + id), ot)).andExpect(status().isNotFound());
        mvc.perform(get("/api/v1/chat-attachments/" + attachmentId + "/content").header("Authorization", "Bearer " + ot))
                .andExpect(status().isNotFound());
    }
}
