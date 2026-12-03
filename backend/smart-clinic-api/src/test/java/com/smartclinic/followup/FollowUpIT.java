package com.smartclinic.followup;

import com.jayway.jsonpath.JsonPath;
import com.smartclinic.support.IntegrationTestBase;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Epic 13: start, check-ins with red flags and worsening, instruction-only answers, escalations, missed check-ins. */
class FollowUpIT extends IntegrationTestBase {
    @Autowired FollowUpService service;

    Tenant clinic;
    String pt;
    String patientId;
    String visitId;

    static final String INSTRUCTIONS = "Take Panadol 500 two tablets every 6 hours if the fever is above 38.\\nDrink at least 2 litres of water a day.\\nYou can shower normally from tomorrow.";

    @BeforeEach
    void setUp() throws Exception {
        clinic = onboard(uniqueEmail("dr.fu"), "Follow-up Clinic");
        String email = uniqueEmail("pt.fu");
        register(email, "PATIENT");
        pt = login(email).token();
        mvc.perform(authed(put("/api/v1/me/patient-profile"), pt).content("{\"fullName\":\"Follow Patient\"}")).andExpect(status().isOk());
        String code = JsonPath.read(mvc.perform(authed(post("/api/v1/me/patient-profile/share-code"), pt)).andReturn().getResponse().getContentAsString(), "$.data.code");
        patientId = JsonPath.read(mvc.perform(scoped(post("/api/v1/patients/connect"), clinic).content("{\"code\":\"" + code + "\"}"))
                .andReturn().getResponse().getContentAsString(), "$.data.id");
        visitId = JsonPath.read(mvc.perform(scoped(post("/api/v1/patients/" + patientId + "/visits"), clinic)
                .content("{\"visitType\":\"NEW_PROBLEM\",\"chiefComplaint\":\"Fever\"}")).andReturn().getResponse().getContentAsString(), "$.data.id");
    }

    private void consent(String type) throws Exception {
        mvc.perform(scoped(post("/api/v1/patients/" + patientId + "/consents"), clinic)
                .content("{\"type\":\"" + type + "\",\"method\":\"IN_CLINIC_VERBAL\"}")).andExpect(status().isOk());
    }

    private String[] start() throws Exception {
        String r = mvc.perform(scoped(post("/api/v1/visits/" + visitId + "/follow-ups"), clinic).content(
                        "{\"instructions\":\"" + INSTRUCTIONS + "\",\"checkInDays\":[1,3],\"questionKeys\":[\"temperature\",\"pain\",\"breathing\"]}"))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        return new String[]{JsonPath.read(r, "$.data.id"), JsonPath.read(r, "$.data.checkIns[0].id"), JsonPath.read(r, "$.data.checkIns[1].id")};
    }

    private String checkIn(String planId, String checkInId, String answers, String note) throws Exception {
        return mvc.perform(authed(post("/api/v1/me/follow-ups/" + planId + "/check-ins/" + checkInId), pt)
                        .content("{\"answers\":" + answers + (note == null ? "" : ",\"note\":\"" + note + "\"") + "}"))
                .andReturn().getResponse().getContentAsString();
    }

    private List<String> escalationReasons(String planId) throws Exception {
        return JsonPath.read(mvc.perform(scoped(get("/api/v1/follow-ups/" + planId), clinic)).andReturn().getResponse().getContentAsString(),
                "$.data.escalations[*].reason");
    }

    @Test
    void needsAPortalAccountAndCommunicationsConsent() throws Exception {
        mvc.perform(scoped(post("/api/v1/visits/" + visitId + "/follow-ups"), clinic).content("{\"instructions\":\"Rest\"}"))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.error.code").value("FOLLOWUP_CONSENT_REQUIRED"));
        consent("COMMUNICATIONS");
        mvc.perform(scoped(post("/api/v1/visits/" + visitId + "/follow-ups"), clinic).content("{\"instructions\":\"\"}"))
                .andExpect(status().isBadRequest());
        start();
        List<String> types = JsonPath.read(mvc.perform(authed(get("/api/v1/notifications"), pt)).andReturn().getResponse().getContentAsString(), "$.data.items[*].type");
        assertThat(types).contains("FOLLOWUP_STARTED");
    }

    @Test
    void checkInsEscalateOnRedFlagsAndWorsening() throws Exception {
        consent("COMMUNICATIONS");
        String[] ids = start();
        // "overall" is always required.
        assertThat(checkIn(ids[0], ids[1], "{\"pain\":3}", null)).contains("SPECIALTY_VALUES_INVALID");

        String r = checkIn(ids[0], ids[1], "{\"overall\":\"same\",\"temperature\":39.8,\"pain\":4}", null);
        assertThat((List<String>) JsonPath.read(r, "$.data.messages[*].key")).contains("FOLLOWUP_EMERGENCY");
        assertThat(escalationReasons(ids[0])).containsExactly("RED_FLAG");
        mvc.perform(scoped(get("/api/v1/follow-ups/" + ids[0]), clinic)).andExpect(jsonPath("$.data.escalations[0].level").value("URGENT"));
        // Patients never see escalation internals.
        mvc.perform(authed(get("/api/v1/me/follow-ups/" + ids[0]), pt)).andExpect(jsonPath("$.data.escalations.length()").value(0));

        checkIn(ids[0], ids[2], "{\"overall\":\"worse\",\"pain\":5}", "a bit worse today");
        assertThat(escalationReasons(ids[0])).contains("WORSENING");
        List<String> doctorNotifs = JsonPath.read(mvc.perform(authed(get("/api/v1/notifications"), clinic.token())).andReturn().getResponse().getContentAsString(), "$.data.items[*].type");
        assertThat(doctorNotifs).contains("FOLLOWUP_ESCALATION");
    }

    @Test
    void questionsAreAnsweredOnlyFromInstructionsOrForwarded() throws Exception {
        consent("COMMUNICATIONS");
        String[] ids = start();
        // Without AI consent the bot never answers: everything goes to the doctor.
        mvc.perform(authed(post("/api/v1/me/follow-ups/" + ids[0] + "/questions"), pt).content("{\"text\":\"Can I shower today?\"}")).andExpect(status().isOk());
        assertThat(escalationReasons(ids[0])).containsExactly("QUESTION");

        mvc.perform(scoped(put("/api/v1/organizations/" + clinic.orgId() + "/settings"), clinic).content("{\"aiEnabled\":true}")).andExpect(status().isOk());
        consent("AI_PROCESSING");
        String r = mvc.perform(authed(post("/api/v1/me/follow-ups/" + ids[0] + "/questions"), pt).content("{\"text\":\"Can I shower today?\"}"))
                .andReturn().getResponse().getContentAsString();
        List<String> cites = JsonPath.read(r, "$.data.messages[?(@.kind == 'BOT_ANSWER')].citations[0]");
        assertThat(cites).containsExactly("I3");

        // Not covered by the instructions → forwarded, not invented.
        mvc.perform(authed(post("/api/v1/me/follow-ups/" + ids[0] + "/questions"), pt).content("{\"text\":\"Should I take antibiotics?\"}")).andExpect(status().isOk());
        assertThat(escalationReasons(ids[0]).stream().filter("QUESTION"::equals).count()).isEqualTo(2);

        // Emergency words: emergency guidance + urgent escalation, no bot answer.
        String e = mvc.perform(authed(post("/api/v1/me/follow-ups/" + ids[0] + "/questions"), pt).content("{\"text\":\"عندي ضيق في التنفس\"}"))
                .andReturn().getResponse().getContentAsString();
        assertThat((List<String>) JsonPath.read(e, "$.data.messages[*].key")).contains("FOLLOWUP_EMERGENCY");
        assertThat((List<String>) JsonPath.read(e, "$.data.messages[*].kind")).endsWith("EMERGENCY");
        assertThat(escalationReasons(ids[0])).contains("RED_FLAG");
    }

    @Test
    void doctorRepliesResolvesAndEnds() throws Exception {
        consent("COMMUNICATIONS");
        String[] ids = start();
        mvc.perform(authed(post("/api/v1/me/follow-ups/" + ids[0] + "/questions"), pt).content("{\"text\":\"Can I travel next week?\"}")).andExpect(status().isOk());
        String view = mvc.perform(scoped(get("/api/v1/follow-ups/" + ids[0]), clinic)).andReturn().getResponse().getContentAsString();
        String escId = JsonPath.read(view, "$.data.escalations[0].id");
        mvc.perform(scoped(post("/api/v1/follow-ups/" + ids[0] + "/messages"), clinic).content("{\"text\":\"Yes, if the fever is gone by then.\"}")).andExpect(status().isOk());
        mvc.perform(scoped(post("/api/v1/follow-ups/" + ids[0] + "/escalations/" + escId + "/resolve"), clinic).content("{\"note\":\"Answered\"}"))
                .andExpect(jsonPath("$.data.plan.openEscalations").value(0));
        List<String> notifs = JsonPath.read(mvc.perform(authed(get("/api/v1/notifications"), pt)).andReturn().getResponse().getContentAsString(), "$.data.items[*].type");
        assertThat(notifs).contains("FOLLOWUP_REPLY");

        mvc.perform(scoped(post("/api/v1/follow-ups/" + ids[0] + "/end"), clinic)).andExpect(jsonPath("$.data.plan.status").value("ENDED"));
        mvc.perform(authed(post("/api/v1/me/follow-ups/" + ids[0] + "/questions"), pt).content("{\"text\":\"one more\"}")).andExpect(status().isConflict());

        // Other patients and clinics can't see the plan.
        String other = uniqueEmail("pt.fu.other");
        register(other, "PATIENT");
        mvc.perform(authed(get("/api/v1/me/follow-ups/" + ids[0]), login(other).token())).andExpect(status().isNotFound());
        Tenant otherClinic = onboard(uniqueEmail("dr.fu.other"), "Other FU");
        mvc.perform(scoped(get("/api/v1/follow-ups/" + ids[0]), otherClinic)).andExpect(status().isNotFound());
    }

    @Test
    void twoMissedCheckInsEscalate() throws Exception {
        consent("COMMUNICATIONS");
        String[] ids = start();
        service.checkInDue(ids[0], ids[1]);
        service.checkInMissed(ids[0], ids[1]);
        service.checkInDue(ids[0], ids[2]);
        service.checkInMissed(ids[0], ids[2]);
        assertThat(escalationReasons(ids[0])).containsExactly("MISSED_CHECK_INS");
        List<String> statuses = JsonPath.read(mvc.perform(scoped(get("/api/v1/follow-ups/" + ids[0]), clinic)).andReturn().getResponse().getContentAsString(),
                "$.data.plan.checkIns[*].status");
        assertThat(statuses).containsExactly("MISSED", "MISSED");
    }
}
