package com.smartclinic.clinical;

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

/** Epic 06: visit lifecycle, amendments, history, examination orders, permissions and isolation. */
class ClinicalRecordsIT extends IntegrationTestBase {

    @Autowired ClinicMembershipRepository clinicMembers;
    @Autowired PlatformUserLookup userLookup;

    Tenant clinic;
    String patientId;

    @BeforeEach
    void setUp() throws Exception {
        clinic = onboard(uniqueEmail("dr.records"), "Records Clinic");
        patientId = JsonPath.read(mvc.perform(scoped(post("/api/v1/patients"), clinic)
                        .content("{\"fullName\":\"Laila Fathy\",\"phone\":\"+201227778889\"}"))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString(), "$.data.id");
    }

    private static final String CONTENT = """
            {"chiefComplaint":"Cough for 5 days",
             "symptoms":[{"description":"Dry cough","duration":"5 days","severity":"MODERATE","source":"PATIENT_REPORTED"}],
             "vitals":{"systolicMmHg":125,"diastolicMmHg":80,"heartRateBpm":88,"temperatureC":38.2,"oxygenSaturationPct":97},
             "examinationFindings":"Mild pharyngeal erythema, chest clear",
             "diagnoses":[{"code":"J06.9","description":"Acute upper respiratory infection","kind":"PRIMARY","certainty":"PROVISIONAL"}],
             "plan":"%s"}""";

    private String startVisit(Tenant t) throws Exception {
        return JsonPath.read(mvc.perform(scoped(post("/api/v1/patients/" + patientId + "/visits"), t)
                        .content("{\"visitType\":\"NEW_PROBLEM\",\"chiefComplaint\":\"Cough\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("DRAFT"))
                .andReturn().getResponse().getContentAsString(), "$.data.id");
    }

    private int version(String visitId, Tenant t) throws Exception {
        Number v = JsonPath.read(mvc.perform(scoped(get("/api/v1/visits/" + visitId), t))
                .andReturn().getResponse().getContentAsString(), "$.data.version");
        return v.intValue();
    }

    @Test
    void draftFinalizeAmendLifecycle() throws Exception {
        String visitId = startVisit(clinic);
        int v0 = version(visitId, clinic);

        mvc.perform(scoped(put("/api/v1/visits/" + visitId), clinic)
                        .content("{\"content\":" + CONTENT.formatted("Fluids, rest, review in 3 days") + ",\"version\":" + v0 + "}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.content.vitals.temperatureC").value(38.2));

        // Stale version is rejected instead of silently overwriting.
        mvc.perform(scoped(put("/api/v1/visits/" + visitId), clinic)
                        .content("{\"content\":" + CONTENT.formatted("x") + ",\"version\":" + v0 + "}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error.code").value("VERSION_CONFLICT"));

        // Implausible vitals are rejected (likely typos).
        mvc.perform(scoped(put("/api/v1/visits/" + visitId), clinic)
                        .content("{\"content\":{\"chiefComplaint\":\"x\",\"vitals\":{\"temperatureC\":52}}}"))
                .andExpect(status().isBadRequest());

        mvc.perform(scoped(post("/api/v1/visits/" + visitId + "/finalize"), clinic).content("{}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("FINALIZED"));

        // Finalized visits are locked.
        mvc.perform(scoped(put("/api/v1/visits/" + visitId), clinic).content("{\"content\":" + CONTENT.formatted("changed") + "}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error.code").value("VISIT_NOT_EDITABLE"));
        mvc.perform(scoped(delete("/api/v1/visits/" + visitId), clinic)).andExpect(status().isConflict());

        // Amendment with no change is refused; a real change is recorded with before/after.
        mvc.perform(scoped(post("/api/v1/visits/" + visitId + "/amendments"), clinic)
                        .content("{\"reason\":\"typo\",\"content\":" + CONTENT.formatted("Fluids, rest, review in 3 days") + "}"))
                .andExpect(status().isBadRequest());
        mvc.perform(scoped(post("/api/v1/visits/" + visitId + "/amendments"), clinic)
                        .content("{\"reason\":\"Follow-up interval corrected\",\"content\":" + CONTENT.formatted("Fluids, rest, review in 7 days") + "}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.amendmentCount").value(1))
                .andExpect(jsonPath("$.data.content.plan").value("Fluids, rest, review in 7 days"));

        String amendments = mvc.perform(scoped(get("/api/v1/visits/" + visitId + "/amendments"), clinic))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        assertThat((List<?>) JsonPath.read(amendments, "$.data")).hasSize(1);
        assertThat((List<String>) JsonPath.read(amendments, "$.data[0].changedFields")).containsExactly("plan");
        assertThat((String) JsonPath.read(amendments, "$.data[0].before.plan")).isEqualTo("Fluids, rest, review in 3 days");
    }

    @Test
    void finalizeRequiresComplaintAndAssessmentOrDiagnosis() throws Exception {
        String visitId = JsonPath.read(mvc.perform(scoped(post("/api/v1/patients/" + patientId + "/visits"), clinic)
                .content("{\"visitType\":\"FOLLOW_UP\"}")).andReturn().getResponse().getContentAsString(), "$.data.id");
        mvc.perform(scoped(post("/api/v1/visits/" + visitId + "/finalize"), clinic).content("{}"))
                .andExpect(status().isBadRequest());
        mvc.perform(scoped(put("/api/v1/visits/" + visitId), clinic).content("{\"content\":{\"chiefComplaint\":\"Review\"}}"))
                .andExpect(status().isOk());
        mvc.perform(scoped(post("/api/v1/visits/" + visitId + "/finalize"), clinic).content("{}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void examinationOrdersAndTimeline() throws Exception {
        String visitId = startVisit(clinic);
        String orderId = JsonPath.read(mvc.perform(scoped(post("/api/v1/visits/" + visitId + "/orders"), clinic).content("""
                        {"category":"IMAGING","testName":"Chest X-ray PA","priority":"URGENT","clinicalIndication":"Persistent cough, fever"}
                        """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("ORDERED"))
                .andExpect(jsonPath("$.data.origin").value("CLINICIAN"))
                .andReturn().getResponse().getContentAsString(), "$.data.id");

        mvc.perform(scoped(post("/api/v1/orders/" + orderId + "/result"), clinic)
                        .content("{\"resultSummary\":\"No consolidation\",\"abnormal\":false}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("RESULTED"));
        mvc.perform(scoped(post("/api/v1/orders/" + orderId + "/cancel"), clinic).content("{\"reason\":\"x\"}"))
                .andExpect(status().isConflict());

        String tl = mvc.perform(scoped(get("/api/v1/patients/" + patientId + "/timeline"), clinic))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        List<String> kinds = JsonPath.read(tl, "$.data[*].kind");
        assertThat(kinds).contains("VISIT", "ORDER", "RESULT");
    }

    @Test
    void historyEntriesAreNeverDeleted() throws Exception {
        String entryId = JsonPath.read(mvc.perform(scoped(post("/api/v1/patients/" + patientId + "/history"), clinic).content("""
                        {"category":"ALLERGY","title":"Penicillin","severity":"SEVERE","reaction":"Anaphylaxis"}
                        """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("ACTIVE"))
                .andReturn().getResponse().getContentAsString(), "$.data.id");

        mvc.perform(scoped(put("/api/v1/patients/" + patientId + "/history/" + entryId + "/status"), clinic)
                        .content("{\"status\":\"ENTERED_IN_ERROR\"}"))
                .andExpect(status().isOk());
        mvc.perform(scoped(put("/api/v1/patients/" + patientId + "/history/" + entryId), clinic)
                        .content("{\"category\":\"ALLERGY\",\"title\":\"Amoxicillin\"}"))
                .andExpect(status().isBadRequest());

        mvc.perform(scoped(get("/api/v1/patients/" + patientId + "/history"), clinic))
                .andExpect(jsonPath("$.data[0].status").value("ENTERED_IN_ERROR"));
    }

    @Test
    void permissionsAuthorshipAndIsolation() throws Exception {
        String visitId = startVisit(clinic);

        // Another organization cannot see the visit or the patient's history.
        Tenant other = onboard(uniqueEmail("dr.other"), "Other Clinic");
        mvc.perform(scoped(get("/api/v1/visits/" + visitId), other)).andExpect(status().isNotFound());
        mvc.perform(scoped(get("/api/v1/patients/" + patientId + "/history"), other)).andExpect(status().isNotFound());

        // A medical assistant in the same clinic can read but not create, finalize or amend.
        Tenant assistant = member("assistant", "MEDICAL_ASSISTANT");
        mvc.perform(scoped(get("/api/v1/visits/" + visitId), assistant)).andExpect(status().isOk());
        mvc.perform(scoped(post("/api/v1/patients/" + patientId + "/visits"), assistant)
                .content("{\"visitType\":\"NEW_PROBLEM\"}")).andExpect(status().isForbidden());
        mvc.perform(scoped(post("/api/v1/visits/" + visitId + "/finalize"), assistant).content("{}"))
                .andExpect(status().isForbidden());
        mvc.perform(scoped(post("/api/v1/patients/" + patientId + "/history"), assistant)
                .content("{\"category\":\"ALLERGY\",\"title\":\"Latex\"}")).andExpect(status().isForbidden());

        // A second doctor cannot edit someone else's draft, but can amend a finalized visit.
        Tenant doctor2 = member("doctor2", "DOCTOR");
        mvc.perform(scoped(put("/api/v1/visits/" + visitId), doctor2).content("{\"content\":{\"chiefComplaint\":\"x\"}}"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error.code").value("NOT_VISIT_AUTHOR"));
        mvc.perform(scoped(put("/api/v1/visits/" + visitId), clinic).content("{\"content\":" + CONTENT.formatted("Rest") + "}"))
                .andExpect(status().isOk());
        mvc.perform(scoped(post("/api/v1/visits/" + visitId + "/finalize"), clinic).content("{}")).andExpect(status().isOk());
        mvc.perform(scoped(post("/api/v1/visits/" + visitId + "/amendments"), doctor2)
                        .content("{\"reason\":\"Added plan detail\",\"content\":" + CONTENT.formatted("Rest and fluids") + "}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.amendmentCount").value(1));
    }

    /** Registers a user and adds them directly to the clinic with one role (skips the email invitation). */
    private Tenant member(String prefix, String role) throws Exception {
        String email = uniqueEmail(prefix);
        register(email, "DOCTOR");
        var cm = new ClinicMembership();
        cm.setOrganizationId(clinic.orgId());
        cm.setClinicId(clinic.clinicId());
        cm.setUserId(userLookup.idForEmail(email));
        cm.setRoles(Set.of(role));
        cm.setJoinedAt(Instant.now());
        clinicMembers.save(cm);
        return new Tenant(login(email).token(), clinic.orgId(), clinic.clinicId());
    }
}
