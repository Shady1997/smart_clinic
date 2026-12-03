package com.smartclinic.tenancy;

import com.jayway.jsonpath.JsonPath;
import com.smartclinic.audit.AuditEvent;
import com.smartclinic.audit.AuditOutcome;
import com.smartclinic.support.IntegrationTestBase;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Blueprint 5.3 "essential security test": two organizations, guessed identifiers,
 * forged headers. Every cross-tenant attempt must be rejected and audited.
 * This test is a merge gate in CI.
 */
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class TenantIsolationIT extends IntegrationTestBase {

    @Autowired MongoTemplate mongoTemplate;

    Tenant a;
    Tenant b;
    String patientOfA;
    static final String NATIONAL_ID = "29001010101234";

    @BeforeAll
    void setUp() throws Exception {
        a = onboard(uniqueEmail("doctor.a"), "Clinic A");
        b = onboard(uniqueEmail("doctor.b"), "Clinic B");
        String body = mvc.perform(scoped(post("/api/v1/patients"), a)
                        .content("""
                                {"fullName":"Ahmed Hassan","phone":"+201001112223","nationalId":"%s"}
                                """.formatted(NATIONAL_ID)))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        patientOfA = JsonPath.read(body, "$.data.id");
    }

    @Test
    void guessedPatientIdFromOtherTenantReturns404() throws Exception {
        mvc.perform(scoped(get("/api/v1/patients/" + patientOfA), b))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error.code").value("PATIENT_NOT_FOUND"));
    }

    @Test
    void forgedOrganizationHeaderIsRejected() throws Exception {
        mvc.perform(get("/api/v1/patients/" + patientOfA)
                        .header("Authorization", "Bearer " + b.token())
                        .header("X-Organization-Id", a.orgId())
                        .header("X-Clinic-Id", a.clinicId()))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error.code").value("TENANT_ACCESS_DENIED"));
    }

    @Test
    void clinicFromAnotherOrganizationIsRejected() throws Exception {
        mvc.perform(get("/api/v1/patients")
                        .header("Authorization", "Bearer " + b.token())
                        .header("X-Organization-Id", b.orgId())
                        .header("X-Clinic-Id", a.clinicId()))
                .andExpect(status().isForbidden());
    }

    @Test
    void searchNeverReturnsOtherTenantsPatients() throws Exception {
        mvc.perform(scoped(get("/api/v1/patients").param("query", "Ahmed"), b))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.total").value(0));
    }

    @Test
    void nationalIdLookupDoesNotRevealOtherClinicLinks() throws Exception {
        mvc.perform(scoped(post("/api/v1/patients/identity/lookup"), b)
                        .content("{\"nationalId\":\"" + NATIONAL_ID + "\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.linkedInThisClinic").value(false));
    }

    @Test
    void sameIdentityInSecondClinicKeepsSeparateDemographics() throws Exception {
        Tenant c = onboard(uniqueEmail("doctor.c"), "Clinic C");
        String body = mvc.perform(scoped(post("/api/v1/patients"), c)
                        .content("""
                                {"fullName":"A. Hassan (clinic B spelling)","nationalId":"%s"}
                                """.formatted(NATIONAL_ID)))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        assertThat((String) JsonPath.read(body, "$.data.id")).isEqualTo(patientOfA);
        assertThat((String) JsonPath.read(body, "$.data.demographics.fullName")).startsWith("A. Hassan");
        // Clinic A's phone number must not leak into clinic B's copy.
        assertThat((java.util.Map<String, Object>) JsonPath.read(body, "$.data.demographics")).doesNotContainKey("phone");
    }

    @Test
    void missingClinicContextIsRejected() throws Exception {
        mvc.perform(get("/api/v1/patients")
                        .header("Authorization", "Bearer " + a.token())
                        .header("X-Organization-Id", a.orgId()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value("TENANT_CONTEXT_REQUIRED"));
    }

    @Test
    void unauthenticatedRequestsAreRejected() throws Exception {
        mvc.perform(get("/api/v1/patients/" + patientOfA)).andExpect(status().isUnauthorized());
    }

    @Test
    void deniedAttemptsAreAudited() throws Exception {
        forgedOrganizationHeaderIsRejected();
        long denied = mongoTemplate.count(new Query(Criteria.where("outcome").is(AuditOutcome.DENIED)
                .and("organizationId").is(a.orgId())), AuditEvent.class);
        assertThat(denied).isPositive();
    }
}
