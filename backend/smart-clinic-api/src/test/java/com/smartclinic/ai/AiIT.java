package com.smartclinic.ai;

import com.jayway.jsonpath.JsonPath;
import com.smartclinic.support.IntegrationTestBase;
import com.smartclinic.tenancy.domain.ClinicMembership;
import com.smartclinic.tenancy.repo.ClinicMembershipRepository;
import com.smartclinic.tenancy.repo.PlatformUserLookup;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.time.Instant;
import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Epic 09 with the demo (rule-based) provider: switches, consent, citations, review and safety of suggestions. */
class AiIT extends IntegrationTestBase {
    @Autowired PlatformUserLookup userLookup;
    @Autowired ClinicMembershipRepository clinicMembers;

    Tenant clinic;
    String patientId;
    String visitId;

    @BeforeEach
    void setUp() throws Exception {
        clinic = onboard(uniqueEmail("dr.ai"), "AI Clinic");
        patientId = JsonPath.read(mvc.perform(scoped(post("/api/v1/patients"), clinic).content("{\"fullName\":\"Mona Ali\",\"gender\":\"FEMALE\"}"))
                .andReturn().getResponse().getContentAsString(), "$.data.id");
        mvc.perform(scoped(post("/api/v1/patients/" + patientId + "/history"), clinic)
                .content("{\"category\":\"ALLERGY\",\"title\":\"Penicillin\",\"severity\":\"SEVERE\",\"reaction\":\"rash\"}")).andExpect(status().isOk());
        mvc.perform(scoped(post("/api/v1/patients/" + patientId + "/history"), clinic)
                .content("{\"category\":\"CHRONIC_CONDITION\",\"title\":\"Type 2 diabetes\"}")).andExpect(status().isOk());
        visitId = JsonPath.read(mvc.perform(scoped(post("/api/v1/patients/" + patientId + "/visits"), clinic)
                .content("{\"visitType\":\"NEW_PROBLEM\",\"chiefComplaint\":\"Fever and sore throat\"}")).andReturn().getResponse().getContentAsString(), "$.data.id");
    }

    private void enableAi() throws Exception {
        mvc.perform(scoped(put("/api/v1/organizations/" + clinic.orgId() + "/settings"), clinic).content("{\"aiEnabled\":true}"))
                .andExpect(status().isOk());
    }

    private void consentAi() throws Exception {
        mvc.perform(scoped(post("/api/v1/patients/" + patientId + "/consents"), clinic)
                .content("{\"type\":\"AI_PROCESSING\",\"method\":\"IN_CLINIC_VERBAL\"}")).andExpect(status().isOk());
    }

    @Test
    void requiresOrganizationSwitchAndPatientConsent() throws Exception {
        mvc.perform(scoped(post("/api/v1/patients/" + patientId + "/ai/summary"), clinic).content("{}"))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.error.code").value("AI_DISABLED"));
        enableAi();
        mvc.perform(scoped(post("/api/v1/patients/" + patientId + "/ai/summary"), clinic).content("{}"))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.error.code").value("AI_CONSENT_REQUIRED"));
        mvc.perform(scoped(get("/api/v1/patients/" + patientId + "/ai/status"), clinic))
                .andExpect(jsonPath("$.data.orgEnabled").value(true)).andExpect(jsonPath("$.data.aiConsent").value(false));
    }

    @Test
    void summaryIsCitedAndRecordedWithModelAndPromptVersion() throws Exception {
        enableAi();
        consentAi();
        String r = mvc.perform(scoped(post("/api/v1/patients/" + patientId + "/ai/summary"), clinic).content("{\"language\":\"en\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.routing").value("DEMO"))
                .andExpect(jsonPath("$.data.promptVersion").value("history-summary@1"))
                .andExpect(jsonPath("$.data.status").value("PENDING_REVIEW"))
                .andReturn().getResponse().getContentAsString();
        assertThat((String) JsonPath.read(r, "$.data.summary")).contains("Penicillin").containsPattern("\\[S\\d+]");
        List<String> labels = JsonPath.read(r, "$.data.sources[*].label");
        assertThat(labels).anyMatch(l -> l.contains("Penicillin"));
        assertThat((List<Boolean>) JsonPath.read(r, "$.data.items[*].unsupported")).doesNotContain(true);
        // The national ID / contact details never appear in sources.
        assertThat(r).doesNotContain("Mona Ali");
    }

    @Test
    void examSuggestionsBecomeOrdersOnlyWhenADoctorAccepts() throws Exception {
        enableAi();
        consentAi();
        String r = mvc.perform(scoped(post("/api/v1/patients/" + patientId + "/ai/exam-suggestions"), clinic)
                .content("{\"visitId\":\"" + visitId + "\"}")).andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        String id = JsonPath.read(r, "$.data.id");
        List<String> tests = JsonPath.read(r, "$.data.items[*].text");
        assertThat(tests).contains("Complete blood count (CBC)", "HbA1c");
        // Nothing was ordered yet.
        mvc.perform(scoped(get("/api/v1/visits/" + visitId + "/orders"), clinic)).andExpect(jsonPath("$.data.length()").value(0));

        // Assistants can't accept AI recommendations (doctor-only permission).
        String email = uniqueEmail("asst.ai");
        register(email, "DOCTOR");
        var cm = new ClinicMembership();
        cm.setOrganizationId(clinic.orgId());
        cm.setClinicId(clinic.clinicId());
        cm.setUserId(userLookup.idForEmail(email));
        cm.setRoles(Set.of("MEDICAL_ASSISTANT"));
        cm.setJoinedAt(Instant.now());
        clinicMembers.save(cm);
        Tenant assistant = new Tenant(login(email).token(), clinic.orgId(), clinic.clinicId());
        String cbc = ((List<String>) JsonPath.read(r, "$.data.items[?(@.text == 'Complete blood count (CBC)')].id")).get(0);
        mvc.perform(scoped(post("/api/v1/ai/suggestions/" + id + "/items/" + cbc + "/accept"), assistant).content("{}")).andExpect(status().isForbidden());

        mvc.perform(scoped(post("/api/v1/ai/suggestions/" + id + "/items/" + cbc + "/accept"), clinic).content("{\"priority\":\"URGENT\"}"))
                .andExpect(status().isOk());
        String orders = mvc.perform(scoped(get("/api/v1/visits/" + visitId + "/orders"), clinic)).andReturn().getResponse().getContentAsString();
        assertThat((String) JsonPath.read(orders, "$.data[0].origin")).isEqualTo("AI_SUGGESTED_ACCEPTED");
        assertThat((String) JsonPath.read(orders, "$.data[0].priority")).isEqualTo("URGENT");
        assertThat((String) JsonPath.read(orders, "$.data[0].aiSuggestionId")).isEqualTo(id);

        String hba1c = ((List<String>) JsonPath.read(r, "$.data.items[?(@.text == 'HbA1c')].id")).get(0);
        mvc.perform(scoped(post("/api/v1/ai/suggestions/" + id + "/items/" + hba1c + "/reject"), clinic).content("{\"reason\":\"Done last month elsewhere\"}"))
                .andExpect(status().isOk());
        mvc.perform(scoped(post("/api/v1/ai/suggestions/" + id + "/items/" + hba1c + "/accept"), clinic).content("{}")).andExpect(status().isBadRequest());
    }

    @Test
    void medicationSuggestionsAreSafetyCheckedAndAddedWithoutDoses() throws Exception {
        enableAi();
        consentAi();
        String r = mvc.perform(scoped(post("/api/v1/patients/" + patientId + "/ai/medication-suggestions"), clinic)
                .content("{\"visitId\":\"" + visitId + "\"}")).andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        // Amoxicillin is flagged against the recorded penicillin allergy by the deterministic engine.
        List<String> amoxAlerts = JsonPath.read(r, "$.data.items[?(@.text == 'amoxicillin')].safetyAlerts[*].type");
        assertThat(amoxAlerts).contains("ALLERGY");
        String id = JsonPath.read(r, "$.data.id");
        String para = ((List<String>) JsonPath.read(r, "$.data.items[?(@.text == 'paracetamol')].id")).get(0);
        mvc.perform(scoped(post("/api/v1/ai/suggestions/" + id + "/items/" + para + "/accept"), clinic).content("{}")).andExpect(status().isOk());

        String rx = mvc.perform(scoped(get("/api/v1/visits/" + visitId + "/prescriptions"), clinic)).andReturn().getResponse().getContentAsString();
        assertThat((String) JsonPath.read(rx, "$.data[0].status")).isEqualTo("DRAFT");
        assertThat((String) JsonPath.read(rx, "$.data[0].items[0].source")).isEqualTo("AI_SUGGESTED");
        // Nulls are omitted from JSON, so no dose key at all: the doctor sets dosing.
        assertThat((List<Object>) JsonPath.read(rx, "$.data[0].items[?(@.dose)]")).isEmpty();
    }

    @Test
    void otherClinicsCantSeeSuggestions() throws Exception {
        enableAi();
        consentAi();
        String id = JsonPath.read(mvc.perform(scoped(post("/api/v1/patients/" + patientId + "/ai/summary"), clinic).content("{}"))
                .andReturn().getResponse().getContentAsString(), "$.data.id");
        Tenant other = onboard(uniqueEmail("dr.ai.other"), "Other AI Clinic");
        mvc.perform(scoped(get("/api/v1/ai/suggestions/" + id), other)).andExpect(status().isNotFound());
    }
}
