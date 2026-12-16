package com.smartclinic.phase3;

import com.jayway.jsonpath.JsonPath;
import com.smartclinic.appointments.domain.Appointment;
import com.smartclinic.appointments.domain.AppointmentStatus;
import com.smartclinic.support.IntegrationTestBase;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.mongodb.core.MongoTemplate;

import java.time.Duration;
import java.time.Instant;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/** Phase 3: automations (no-show → task), staff tasks, surveys with reviews, website settings and the assistant. */
class AutomationAndGrowthIT extends IntegrationTestBase {
    @Autowired MongoTemplate mongo;
    Tenant clinic;
    String patientId;

    @BeforeEach
    void setUp() throws Exception {
        clinic = onboard(uniqueEmail("dr.phase3"), "Phase Three Clinic");
        patientId = JsonPath.read(mvc.perform(scoped(post("/api/v1/patients"), clinic)
                .content("{\"fullName\":\"Karim Adel\",\"phone\":\"01005550001\",\"confirmNotDuplicate\":true}"))
                .andReturn().getResponse().getContentAsString(), "$.data.id");
    }

    private Appointment appointment(AppointmentStatus status, Instant start) {
        var a = new Appointment();
        a.setOrganizationId(clinic.orgId());
        a.setClinicId(clinic.clinicId());
        a.setPatientId(patientId);
        a.setPatientName("Karim Adel");
        a.setDoctorId("doc-x");
        a.setDoctorName("Dr. Hala");
        a.setTimezone("Africa/Cairo");
        a.setStartAt(start);
        a.setEndAt(start.plusSeconds(900));
        a.setStatus(status);
        return mongo.insert(a);
    }

    private String waitFor(String url, String jsonPath, Object expected) throws Exception {
        String body = "";
        for (int i = 0; i < 40; i++) {
            body = mvc.perform(scoped(get(url), clinic)).andReturn().getResponse().getContentAsString();
            try { if (expected.equals(JsonPath.read(body, jsonPath))) return body; } catch (RuntimeException ignored) { }
            Thread.sleep(500);
        }
        return body;
    }

    @Test
    void noShowAutomationCreatesATaskAndLogsItsSteps() throws Exception {
        String rule = mvc.perform(scoped(post("/api/v1/automations"), clinic).content("""
                {"name":"No-show","trigger":"APPOINTMENT_NO_SHOW","active":true,"steps":[
                  {"delayMinutes":0,"action":"SEND_MESSAGE","channels":["IN_APP","SMS"],"text":"Hello {firstName}, we missed you at {clinic}."},
                  {"delayMinutes":0,"action":"CREATE_TASK","text":"Call {firstName} to rebook"}]}"""))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        mvc.perform(scoped(post("/api/v1/automations"), clinic).content("""
                {"name":"Bad","trigger":"APPOINTMENT_BOOKED","steps":[{"delayMinutes":0,"action":"SEND_MESSAGE","channels":["SMS"],"text":"Your test result is positive"}]}"""))
                .andExpect(status().isBadRequest()); // no clinical content in automatic messages
        var a = appointment(AppointmentStatus.BOOKED, Instant.now().minus(Duration.ofHours(2)));
        mvc.perform(scoped(post("/api/v1/appointments/" + a.getId() + "/no-show"), clinic)).andExpect(status().isOk());

        String tasks = waitFor("/api/v1/tasks?scope=all", "$.data.length()", 1);
        assertThat((String) JsonPath.read(tasks, "$.data[0].source")).isEqualTo("AUTOMATION");
        assertThat((String) JsonPath.read(tasks, "$.data[0].patientName")).isEqualTo("Karim Adel");
        String runs = waitFor("/api/v1/automations/runs", "$.data[0].status", "DONE");
        List<String> results = JsonPath.read(runs, "$.data[*].result");
        assertThat(String.join(" ", results)).contains("NO_CONSENT").contains("Task created"); // SMS needs consent; in-app needs an app account
        assertThat((Integer) JsonPath.read(waitFor("/api/v1/automations", "$.data[0].runs", 1), "$.data[0].runs")).isEqualTo(1);

        String taskId = JsonPath.read(tasks, "$.data[0].id");
        mvc.perform(scoped(post("/api/v1/tasks/" + taskId + "/done"), clinic).content("{\"done\":true,\"note\":\"Rebooked\"}"))
                .andExpect(jsonPath("$.data.status").value("DONE"));
        mvc.perform(scoped(get("/api/v1/tasks/counts"), clinic)).andExpect(jsonPath("$.data.unassignedOpen").value(0));

        String ruleId = JsonPath.read(rule, "$.data.id");
        mvc.perform(scoped(post("/api/v1/automations/" + ruleId + "/active"), clinic).content("{\"active\":false}")).andExpect(jsonPath("$.data.active").value(false));
        mvc.perform(scoped(post("/api/v1/automations/recommended"), clinic)).andExpect(jsonPath("$.data.length()").value(5))
                .andExpect(jsonPath("$.data[0].active").value(false));
    }

    @Test
    void lowSurveyScoreBecomesATaskAndOnlyAllowedReviewsArePublished() throws Exception {
        var a = appointment(AppointmentStatus.COMPLETED, Instant.now().minus(Duration.ofHours(1)));
        mvc.perform(scoped(post("/api/v1/appointments/" + a.getId() + "/survey"), clinic)).andExpect(jsonPath("$.data").value(true));
        mvc.perform(scoped(post("/api/v1/appointments/" + a.getId() + "/survey"), clinic)).andExpect(jsonPath("$.data").value(false));
        // The link is only in the message; take the token the way a test can: re-create a known one.
        var s = mongo.findOne(new org.springframework.data.mongodb.core.query.Query(
                org.springframework.data.mongodb.core.query.Criteria.where("appointmentId").is(a.getId())), com.smartclinic.surveys.SurveyResponse.class);
        String token = "test-token-" + System.nanoTime();
        s.setTokenHash(com.smartclinic.common.crypto.Tokens.sha256(token));
        mongo.save(s);
        mvc.perform(get("/api/v1/public/surveys/" + token)).andExpect(jsonPath("$.data.patientFirstName").value("Karim"));
        mvc.perform(post("/api/v1/public/surveys/" + token).contentType("application/json").content("{\"rating\":9}")).andExpect(status().isBadRequest());
        mvc.perform(post("/api/v1/public/surveys/" + token).contentType("application/json")
                .content("{\"rating\":2,\"recommend\":3,\"comment\":\"Waited too long\",\"allowPublish\":false}")).andExpect(status().isOk());
        mvc.perform(scoped(get("/api/v1/tasks?scope=all"), clinic)).andExpect(jsonPath("$.data[0].source").value("SURVEY"))
                .andExpect(jsonPath("$.data[0].priority").value("HIGH"));
        mvc.perform(scoped(get("/api/v1/surveys/stats"), clinic)).andExpect(jsonPath("$.data.averageRating").value(2.0))
                .andExpect(jsonPath("$.data.nps").value(-100));
        mvc.perform(scoped(post("/api/v1/surveys/" + s.getId() + "/moderate"), clinic).content("{\"publish\":true}")).andExpect(status().isBadRequest());
    }

    @Test
    void websiteShowsPricesAndTheAssistantNeverGivesMedicalAdvice() throws Exception {
        mvc.perform(scoped(post("/api/v1/catalog/services"), clinic).content("{\"code\":\"CONS\",\"name\":\"Consultation\",\"nameAr\":\"كشف\",\"category\":\"CONSULTATION\",\"priceMinor\":40000}"))
                .andExpect(status().isOk());
        mvc.perform(scoped(put("/api/v1/website"), clinic).content("{\"primaryColor\":\"#0B6E99\",\"showPrices\":true,\"customDomain\":\"https://www.MyClinic.example/\"}"))
                .andExpect(jsonPath("$.data.customDomain").value("www.myclinic.example"))
                .andExpect(jsonPath("$.data.domainVerified").value(false));
        mvc.perform(scoped(put("/api/v1/website"), clinic).content("{\"primaryColor\":\"blue\"}")).andExpect(status().isBadRequest());
        mvc.perform(scoped(post("/api/v1/website/verify-domain"), clinic)).andExpect(status().isBadRequest());
        String slug = JsonPath.read(mvc.perform(scoped(post("/api/v1/profiles/clinic/publish"), clinic)).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString(), "$.data.slug");
        mvc.perform(get("/api/v1/public/sites/" + slug)).andExpect(jsonPath("$.data.services[0].priceMinor").value(40000))
                .andExpect(jsonPath("$.data.primaryColor").value("#0B6E99"));
        mvc.perform(post("/api/v1/public/sites/" + slug + "/assistant").contentType("application/json").content("{\"message\":\"بكام الكشف؟\"}"))
                .andExpect(jsonPath("$.data.intent").value("PRICE")).andExpect(jsonPath("$.data.text").value(org.hamcrest.Matchers.containsString("400 جنيه")));
        mvc.perform(post("/api/v1/public/sites/" + slug + "/assistant").contentType("application/json").content("{\"message\":\"I have a fever, what medicine should I take?\"}"))
                .andExpect(jsonPath("$.data.intent").value("MEDICAL")).andExpect(jsonPath("$.data.action").value("ASK_CALLBACK"));
        mvc.perform(post("/api/v1/public/sites/" + slug + "/assistant").contentType("application/json").content("{\"message\":\"fever\",\"name\":\"Mona\",\"phone\":\"01001234567\"}"))
                .andExpect(status().isOk());
        mvc.perform(scoped(get("/api/v1/tasks?scope=all"), clinic)).andExpect(jsonPath("$.data[0].source").value("WEBSITE_ASSISTANT"))
                .andExpect(jsonPath("$.data[0].contactPhone").value("01001234567"));
        mvc.perform(get("/api/v1/public/sites/by-host").param("host", "www.myclinic.example")).andExpect(jsonPath("$.data").doesNotExist());
    }
}
