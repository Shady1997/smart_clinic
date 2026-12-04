package com.smartclinic.privacy;

import com.jayway.jsonpath.JsonPath;
import com.smartclinic.support.IntegrationTestBase;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/** Data rights: complete personal export, deletion request, admin processing, clinic records retained. */
class DataRightsIT extends IntegrationTestBase {
    static final String ADMIN = "platform.admin@smartclinic.test";

    Tenant clinic;
    String ptEmail;
    String pt;
    String patientId;

    @BeforeEach
    void setUp() throws Exception {
        clinic = onboard(uniqueEmail("dr.dsr"), "Rights Clinic");
        ptEmail = uniqueEmail("pt.dsr");
        register(ptEmail, "PATIENT");
        pt = login(ptEmail).token();
        mvc.perform(authed(put("/api/v1/me/patient-profile"), pt).content("{\"fullName\":\"Rights Patient\",\"phone\":\"+201001112223\"}")).andExpect(status().isOk());
        String code = JsonPath.read(mvc.perform(authed(post("/api/v1/me/patient-profile/share-code"), pt)).andReturn().getResponse().getContentAsString(), "$.data.code");
        patientId = JsonPath.read(mvc.perform(scoped(post("/api/v1/patients/connect"), clinic).content("{\"code\":\"" + code + "\"}"))
                .andReturn().getResponse().getContentAsString(), "$.data.id");
        mvc.perform(scoped(post("/api/v1/patients/" + patientId + "/history"), clinic)
                .content("{\"category\":\"ALLERGY\",\"title\":\"Penicillin\"}")).andExpect(status().isOk());
        // An unrelated patient whose data must never appear in the export.
        mvc.perform(scoped(post("/api/v1/patients"), clinic).content("{\"fullName\":\"Someone Else Entirely\"}")).andExpect(status().isOk());
    }

    @Test
    void exportContainsMyDataAndNobodyElses() throws Exception {
        var res = mvc.perform(authed(get("/api/v1/me/data-export"), pt))
                .andExpect(status().isOk())
                .andExpect(header().string("Content-Disposition", org.hamcrest.Matchers.containsString("attachment")))
                .andReturn().getResponse();
        String json = res.getContentAsString();
        assertThat((String) JsonPath.read(json, "$.account.email")).isEqualTo(ptEmail.toLowerCase());
        assertThat((String) JsonPath.read(json, "$.patientProfile.fullName")).isEqualTo("Rights Patient");
        assertThat((List<String>) JsonPath.read(json, "$.history[*].title")).contains("Penicillin");
        assertThat((List<Object>) JsonPath.read(json, "$.clinicConnections")).hasSize(1);
        assertThat(json).doesNotContain("Someone Else Entirely");
    }

    @Test
    void deletionIsRequestedThenProcessedByAnAdminAndClinicRecordsRemain() throws Exception {
        String id = JsonPath.read(mvc.perform(authed(post("/api/v1/me/deletion-request"), pt).content("{\"reason\":\"Moving abroad\"}"))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString(), "$.data.id");
        mvc.perform(authed(post("/api/v1/me/deletion-request"), pt).content("{}")).andExpect(status().isConflict());

        mvc.perform(post("/api/v1/auth/register").contentType(MediaType.APPLICATION_JSON).content(
                "{\"email\":\"" + ADMIN + "\",\"password\":\"" + PASSWORD + "\",\"displayName\":\"Platform Admin\",\"userType\":\"DOCTOR\"}"));
        String admin = login(ADMIN).token();
        // Patients can't process their own requests.
        mvc.perform(authed(post("/api/v1/admin/data-requests/" + id + "/complete"), pt).content("{\"note\":\"self\"}")).andExpect(status().isForbidden());
        mvc.perform(authed(post("/api/v1/admin/data-requests/" + id + "/complete"), admin).content("{\"note\":\"Identity confirmed by email\"}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.status").value("COMPLETED"));

        // The account can't sign in any more…
        mvc.perform(post("/api/v1/auth/login").contentType(MediaType.APPLICATION_JSON)
                .content("{\"email\":\"" + ptEmail + "\",\"password\":\"" + PASSWORD + "\"}")).andExpect(status().is4xxClientError());
        // …but the clinic's medical record is retained, now without a portal account.
        mvc.perform(scoped(get("/api/v1/patients/" + patientId), clinic)).andExpect(status().isOk());
        mvc.perform(scoped(get("/api/v1/patients/" + patientId + "/history"), clinic))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data[0].title").value("Penicillin"));
    }

    @Test
    void pendingDeletionLocksChangesButKeepsReadsAndCanBeCancelled() throws Exception {
        mvc.perform(authed(post("/api/v1/me/deletion-request"), pt).content("{}")).andExpect(status().isOk());

        // Changes are refused while the deletion is pending…
        mvc.perform(authed(put("/api/v1/me/patient-profile"), pt).content("{\"fullName\":\"Changed Name\"}"))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.error.code").value("DELETION_PENDING"));
        mvc.perform(authed(post("/api/v1/me/patient-profile/share-code"), pt))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.error.code").value("DELETION_PENDING"));
        // …while reading and downloading still work.
        mvc.perform(authed(get("/api/v1/me/patient-profile"), pt))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.profile.fullName").value("Rights Patient"));
        mvc.perform(authed(get("/api/v1/me/data-export"), pt)).andExpect(status().isOk());

        // Cancelling unlocks the account.
        mvc.perform(authed(post("/api/v1/me/deletion-request/cancel"), pt))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.status").value("CANCELLED"));
        mvc.perform(authed(put("/api/v1/me/patient-profile"), pt).content("{\"fullName\":\"Changed Name\"}")).andExpect(status().isOk());
        mvc.perform(authed(post("/api/v1/me/deletion-request/cancel"), pt)).andExpect(status().isNotFound());
        // A new request can be made after cancelling.
        mvc.perform(authed(post("/api/v1/me/deletion-request"), pt).content("{}")).andExpect(status().isOk());
    }
}
