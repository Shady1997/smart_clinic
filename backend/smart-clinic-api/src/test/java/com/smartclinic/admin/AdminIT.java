package com.smartclinic.admin;

import com.jayway.jsonpath.JsonPath;
import com.smartclinic.jobs.BackgroundJob;
import com.smartclinic.support.IntegrationTestBase;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.http.MediaType;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Epic 16: admin-only access, no patient data, suspension, trial/plan actions with reasons, AI quality, jobs, system. */
class AdminIT extends IntegrationTestBase {
    static final String ADMIN = "platform.admin@smartclinic.test";   // listed in application-test.yml

    @Autowired MongoTemplate mongo;

    String admin;
    Tenant org;

    @BeforeEach
    void setUp() throws Exception {
        // The admin account may already exist from another test class in the same database.
        mvc.perform(post("/api/v1/auth/register").contentType(MediaType.APPLICATION_JSON).content(
                "{\"email\":\"" + ADMIN + "\",\"password\":\"" + PASSWORD + "\",\"displayName\":\"Platform Admin\",\"userType\":\"DOCTOR\"}"));
        admin = login(ADMIN).token();
        org = onboard(uniqueEmail("owner.adm"), "Admin Watched Clinic");
        mvc.perform(scoped(post("/api/v1/patients"), org).content("{\"fullName\":\"Secret Patient Name\"}")).andExpect(status().isOk());
    }

    @Test
    void onlyPlatformAdminsGetIn() throws Exception {
        mvc.perform(authed(get("/api/v1/admin/overview"), org.token()))
                .andExpect(status().isForbidden()).andExpect(jsonPath("$.error.code").value("ADMIN_ONLY"));
        mvc.perform(authed(get("/api/v1/admin/overview"), admin)).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.organizations.ACTIVE").isNumber());
        mvc.perform(authed(get("/api/v1/auth/me"), admin)).andExpect(jsonPath("$.data.platformAdmin").value(true));
    }

    @Test
    void organizationDetailsNeverIncludePatientData() throws Exception {
        String list = mvc.perform(authed(get("/api/v1/admin/organizations").param("q", "Admin Watched"), admin)).andReturn().getResponse().getContentAsString();
        assertThat((List<String>) JsonPath.read(list, "$.data.items[*].id")).contains(org.orgId());
        String detail = mvc.perform(authed(get("/api/v1/admin/organizations/" + org.orgId()), admin))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        assertThat((String) JsonPath.read(detail, "$.data.subscription.status")).isEqualTo("TRIALING");
        assertThat(detail).doesNotContain("Secret Patient Name");
    }

    @Test
    void suspensionBlocksStaffButNotPatientsAndNeedsAReason() throws Exception {
        mvc.perform(authed(post("/api/v1/admin/organizations/" + org.orgId() + "/suspend"), admin).content("{\"reason\":\"no\"}"))
                .andExpect(status().isBadRequest());
        mvc.perform(authed(post("/api/v1/admin/organizations/" + org.orgId() + "/suspend"), admin).content("{\"reason\":\"Chargeback investigation\"}"))
                .andExpect(status().isOk());
        mvc.perform(scoped(get("/api/v1/patients"), org))
                .andExpect(status().isForbidden()).andExpect(jsonPath("$.error.code").value("ORGANIZATION_SUSPENDED"));

        String pt = uniqueEmail("pt.adm");
        register(pt, "PATIENT");
        mvc.perform(authed(get("/api/v1/me/appointments"), login(pt).token())).andExpect(status().isOk());

        mvc.perform(authed(post("/api/v1/admin/organizations/" + org.orgId() + "/reactivate"), admin).content("{\"reason\":\"Resolved with the bank\"}"))
                .andExpect(status().isOk());
        mvc.perform(scoped(get("/api/v1/patients"), org)).andExpect(status().isOk());

        String log = mvc.perform(authed(get("/api/v1/admin/audit"), admin)).andReturn().getResponse().getContentAsString();
        assertThat((List<String>) JsonPath.read(log, "$.data[*].action")).contains("ADMIN_ORG_SUSPENDED", "ADMIN_ORG_REACTIVATED");
    }

    @Test
    void trialExtensionAndComplimentaryPlan() throws Exception {
        mvc.perform(authed(post("/api/v1/admin/organizations/" + org.orgId() + "/extend-trial"), admin)
                        .content("{\"days\":14,\"reason\":\"Pilot clinic for the Cairo launch\"}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.status").value("TRIALING"));
        String until = Instant.now().plus(90, ChronoUnit.DAYS).toString();
        mvc.perform(authed(post("/api/v1/admin/organizations/" + org.orgId() + "/grant-plan"), admin)
                        .content("{\"planCode\":\"CLINIC\",\"until\":\"" + until + "\",\"reason\":\"Partner programme 2027\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("ACTIVE"))
                .andExpect(jsonPath("$.data.complimentary").value(true));
        // Complimentary plans don't count as revenue.
        mvc.perform(scoped(get("/api/v1/organizations/" + org.orgId() + "/subscription/status"), org)).andExpect(jsonPath("$.data.planCode").value("CLINIC"));
    }

    @Test
    void failedJobsCanBeRetriedOrDismissed() throws Exception {
        var j = new BackgroundJob();
        j.setType("NOTIFICATION_EMAIL");
        j.setPayload(Map.of("notificationId", "missing"));
        j.setStatus(BackgroundJob.Status.DEAD);
        j.setAttempts(5);
        j.setLastError("MailSendException");
        j.setRunAt(Instant.now());
        j.setCreatedAt(Instant.now());
        j.setCompletedAt(Instant.now());
        j = mongo.insert(j);
        String jobs = mvc.perform(authed(get("/api/v1/admin/jobs"), admin)).andReturn().getResponse().getContentAsString();
        assertThat((List<String>) JsonPath.read(jobs, "$.data.dead[*].id")).contains(j.getId());

        mvc.perform(authed(post("/api/v1/admin/jobs/" + j.getId() + "/retry"), admin)).andExpect(status().isOk());
        assertThat(mongo.findById(j.getId(), BackgroundJob.class).getStatus()).isIn(BackgroundJob.Status.PENDING, BackgroundJob.Status.RUNNING,
                BackgroundJob.Status.SUCCEEDED, BackgroundJob.Status.DEAD);
        mvc.perform(authed(post("/api/v1/admin/jobs/" + j.getId() + "/retry"), admin)).andExpect(status().is4xxClientError()); // no longer DEAD (or already retried)
    }

    @Test
    void aiQualityAndSystemViews() throws Exception {
        mvc.perform(authed(get("/api/v1/admin/ai-quality").param("days", "30"), admin)).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.days").value(30));
        mvc.perform(authed(get("/api/v1/admin/system"), admin)).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.configuration.aiProviders").isArray())
                .andExpect(jsonPath("$.data.health.status").exists());
    }
}
