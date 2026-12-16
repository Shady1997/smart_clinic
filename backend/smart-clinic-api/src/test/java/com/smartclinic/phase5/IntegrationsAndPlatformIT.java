package com.smartclinic.phase5;

import com.jayway.jsonpath.JsonPath;
import com.smartclinic.support.IntegrationTestBase;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.hamcrest.Matchers.hasItem;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/** Phase 5: API keys, the integration and FHIR APIs, webhooks, break-glass, intelligence, knowledge base, support, feature flags. */
class IntegrationsAndPlatformIT extends IntegrationTestBase {
    Tenant clinic;
    String patientId;

    @BeforeEach
    void setUp() throws Exception {
        clinic = onboard(uniqueEmail("dr.phase5"), "Phase Five Clinic");
        patientId = JsonPath.read(mvc.perform(scoped(post("/api/v1/patients"), clinic)
                .content("{\"fullName\":\"Nour Hassan\",\"phone\":\"01005550055\",\"gender\":\"FEMALE\",\"dateOfBirth\":\"1990-05-01\",\"confirmNotDuplicate\":true}"))
                .andReturn().getResponse().getContentAsString(), "$.data.id");
    }

    private String key(String scopes) throws Exception {
        String r = mvc.perform(scoped(post("/api/v1/integrations/api-keys"), clinic).content("{\"name\":\"Lab system\",\"scopes\":[" + scopes + "]}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.key.keyHash").doesNotExist())
                .andReturn().getResponse().getContentAsString();
        return JsonPath.read(r, "$.data.secret");
    }

    @Test
    void apiKeysOpenOnlyTheIntegrationAndFhirApis() throws Exception {
        String k = key("\"patients.read\",\"fhir.read\"");
        mvc.perform(get("/api/integration/v1/me").header("Authorization", "Bearer " + k))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.clinicId").value(clinic.clinicId()));
        mvc.perform(get("/api/integration/v1/patients/" + patientId).header("X-Api-Key", k)).andExpect(jsonPath("$.data.demographics.fullName").value("Nour Hassan"));
        mvc.perform(get("/api/integration/v1/appointments?from=2026-01-01T00:00:00Z&to=2026-01-02T00:00:00Z").header("X-Api-Key", k))
                .andExpect(status().isForbidden()); // no appointments.read scope
        mvc.perform(get("/api/v1/patients/" + patientId).header("Authorization", "Bearer " + k)).andExpect(status().isUnauthorized()); // keys don't work elsewhere
        mvc.perform(authed(get("/api/integration/v1/me"), clinic.token())).andExpect(status().isUnauthorized()); // staff tokens don't work here
        mvc.perform(get("/api/integration/v1/me").header("X-Api-Key", "sck_wrong")).andExpect(status().isUnauthorized());

        mvc.perform(get("/fhir/r4/metadata")).andExpect(jsonPath("$.resourceType").value("CapabilityStatement"));
        mvc.perform(get("/fhir/r4/Patient/" + patientId).header("X-Api-Key", k))
                .andExpect(jsonPath("$.resourceType").value("Patient"))
                .andExpect(jsonPath("$.gender").value("female"))
                .andExpect(jsonPath("$.birthDate").value("1990-05-01"));
        mvc.perform(get("/fhir/r4/Patient/" + patientId + "/$everything").header("X-Api-Key", k))
                .andExpect(jsonPath("$.resourceType").value("Bundle")).andExpect(jsonPath("$.entry[0].resource.resourceType").value("Patient"));
        mvc.perform(get("/fhir/r4/Device?patient=" + patientId).header("X-Api-Key", k))
                .andExpect(status().isNotFound()).andExpect(jsonPath("$.resourceType").value("OperationOutcome"));

        String noFhir = key("\"patients.read\"");
        mvc.perform(get("/fhir/r4/Patient/" + patientId).header("X-Api-Key", noFhir))
                .andExpect(status().isForbidden()).andExpect(jsonPath("$.resourceType").value("OperationOutcome"));

        String id = JsonPath.read(mvc.perform(scoped(get("/api/v1/integrations/api-keys"), clinic)).andReturn().getResponse().getContentAsString(), "$.data[0].id");
        mvc.perform(scoped(post("/api/v1/integrations/api-keys/" + id + "/revoke"), clinic)).andExpect(status().isOk());
        mvc.perform(scoped(get("/api/v1/integrations/api-keys"), clinic)).andExpect(jsonPath("$.data[0].revokedAt").exists());
    }

    @Test
    void webhooksMustUsePublicHttpsAddresses() throws Exception {
        mvc.perform(scoped(post("/api/v1/integrations/webhooks"), clinic).content("{\"name\":\"Local\",\"url\":\"http://localhost:9000/hook\",\"events\":[\"appointment.booked\"]}"))
                .andExpect(status().isBadRequest());
        mvc.perform(scoped(post("/api/v1/integrations/webhooks"), clinic).content("{\"name\":\"Metadata\",\"url\":\"https://169.254.169.254/latest\",\"events\":[\"appointment.booked\"]}"))
                .andExpect(status().isBadRequest());
        mvc.perform(scoped(get("/api/v1/integrations/webhooks/events"), clinic)).andExpect(jsonPath("$.data", hasItem("lab.critical_result")));
    }

    @Test
    void emergencyAccessIsRecordedAndReviewedBySomeoneElse() throws Exception {
        String mrn = JsonPath.read(mvc.perform(scoped(get("/api/v1/patients/" + patientId), clinic)).andReturn().getResponse().getContentAsString(), "$.data.medicalRecordNumber");
        mvc.perform(scoped(post("/api/v1/break-glass"), clinic).content("{\"medicalRecordNumber\":\"" + mrn + "\",\"reason\":\"short\"}")).andExpect(status().isBadRequest());
        String grant = JsonPath.read(mvc.perform(scoped(post("/api/v1/break-glass"), clinic)
                        .content("{\"medicalRecordNumber\":\"" + mrn + "\",\"reason\":\"Unconscious patient brought in, need allergies\",\"minutes\":30}"))
                .andExpect(jsonPath("$.data.patientId").value(patientId)).andReturn().getResponse().getContentAsString(), "$.data.id");
        mvc.perform(scoped(get("/api/v1/break-glass/mine"), clinic)).andExpect(jsonPath("$.data.length()").value(1));
        mvc.perform(scoped(post("/api/v1/break-glass/" + grant + "/review"), clinic).content("{\"appropriate\":true}")).andExpect(status().isBadRequest()); // not your own
        mvc.perform(scoped(post("/api/v1/break-glass/" + grant + "/close"), clinic)).andExpect(jsonPath("$.data.endedAt").exists());
        mvc.perform(scoped(get("/api/v1/break-glass"), clinic)).andExpect(jsonPath("$.data[0].id").value(grant));
    }

    @Test
    void intelligenceKnowledgeSupportAndFeatures() throws Exception {
        mvc.perform(scoped(get("/api/v1/intelligence?days=90"), clinic))
                .andExpect(jsonPath("$.data.demand.length()").value(7)).andExpect(jsonPath("$.data.demand[0].length()").value(24));
        mvc.perform(scoped(post("/api/v1/knowledge"), clinic).content("{\"title\":\"Parking\",\"body\":\"Free parking behind the clinic.\",\"audience\":\"PATIENTS\",\"tags\":[\"car\"]}"))
                .andExpect(status().isOk());
        mvc.perform(scoped(get("/api/v1/knowledge?q=parking"), clinic)).andExpect(jsonPath("$.data[0].title").value("Parking"));
        mvc.perform(scoped(post("/api/v1/support/tickets"), clinic).content("{\"subject\":\"Printer\",\"category\":\"TECHNICAL\",\"text\":\"The receipt printer prints blank pages.\"}"))
                .andExpect(jsonPath("$.data.number").value(org.hamcrest.Matchers.startsWith("SUP-")));
        mvc.perform(scoped(get("/api/v1/support/tickets"), clinic)).andExpect(jsonPath("$.data[0].subject").value("Printer"));
        mvc.perform(scoped(get("/api/v1/admin/support/tickets"), clinic)).andExpect(status().isForbidden()); // platform team only
        mvc.perform(scoped(get("/api/v1/features"), clinic)).andExpect(jsonPath("$.data['clinic-intelligence']").value(true));
    }
}
