package com.smartclinic.patients;

import com.jayway.jsonpath.JsonPath;
import com.smartclinic.support.IntegrationTestBase;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** SC-040 / SC-047 / SC-048: patient-initiated clinic connection and consent records. */
class PatientConnectionIT extends IntegrationTestBase {

    @Test
    void patientConnectsWithShareCodeAndControlsConsents() throws Exception {
        Tenant clinicA = onboard(uniqueEmail("dr.connect.a"), "Connect A");
        Tenant clinicB = onboard(uniqueEmail("dr.connect.b"), "Connect B");

        String patientEmail = uniqueEmail("patient");
        register(patientEmail, "PATIENT");
        String pt = login(patientEmail).token();

        // Cannot issue a code before having a profile.
        mvc.perform(authed(post("/api/v1/me/patient-profile/share-code"), pt)).andExpect(status().isBadRequest());

        mvc.perform(authed(put("/api/v1/me/patient-profile"), pt).content("""
                {"fullName":"Mariam Youssef","phone":"+201005556667","city":"Giza","dateOfBirth":"1994-04-04","gender":"FEMALE"}
                """)).andExpect(status().isOk());
        String code = JsonPath.read(mvc.perform(authed(post("/api/v1/me/patient-profile/share-code"), pt))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString(), "$.data.code");
        assertThat(code).matches("^[A-Z2-9]{4}-[A-Z2-9]{4}$");

        // A wrong code is rejected.
        mvc.perform(scoped(post("/api/v1/patients/connect"), clinicB).content("{\"code\":\"AAAA-AAAA\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value("SHARE_CODE_INVALID"));

        // Clinic A connects; lower-case and no dash are accepted.
        String connected = mvc.perform(scoped(post("/api/v1/patients/connect"), clinicA)
                        .content("{\"code\":\"" + code.replace("-", "").toLowerCase() + "\"}"))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        String patientId = JsonPath.read(connected, "$.data.id");
        assertThat((String) JsonPath.read(connected, "$.data.demographics.fullName")).isEqualTo("Mariam Youssef");
        assertThat((String) JsonPath.read(connected, "$.data.linkSource")).isEqualTo("PATIENT_SHARE_CODE");

        // Single use.
        mvc.perform(scoped(post("/api/v1/patients/connect"), clinicB).content("{\"code\":\"" + code + "\"}"))
                .andExpect(status().isBadRequest());

        // Patient sees the connection and its consent record.
        String conns = mvc.perform(authed(get("/api/v1/me/clinic-connections"), pt))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        assertThat((List<?>) JsonPath.read(conns, "$.data")).hasSize(1);
        assertThat((String) JsonPath.read(conns, "$.data[0].consents[0].type")).isEqualTo("CLINIC_CONNECTION");

        // Patient grants AI processing for clinic A; cannot self-grant a clinic connection.
        mvc.perform(authed(put("/api/v1/me/clinic-connections/" + clinicA.clinicId() + "/consents"), pt)
                .content("{\"type\":\"AI_PROCESSING\",\"granted\":true}")).andExpect(status().isOk());
        mvc.perform(authed(put("/api/v1/me/clinic-connections/" + clinicA.clinicId() + "/consents"), pt)
                .content("{\"type\":\"CLINIC_CONNECTION\",\"granted\":true}")).andExpect(status().isBadRequest());
        // Nor touch a clinic they are not connected to.
        mvc.perform(authed(put("/api/v1/me/clinic-connections/" + clinicB.clinicId() + "/consents"), pt)
                .content("{\"type\":\"AI_PROCESSING\",\"granted\":true}")).andExpect(status().isNotFound());

        String history = mvc.perform(scoped(get("/api/v1/patients/" + patientId + "/consents"), clinicA))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        List<String> types = JsonPath.read(history, "$.data[*].type");
        assertThat(types).contains("AI_PROCESSING", "CLINIC_CONNECTION");

        // Withdrawal keeps the record, marked withdrawn.
        mvc.perform(authed(put("/api/v1/me/clinic-connections/" + clinicA.clinicId() + "/consents"), pt)
                .content("{\"type\":\"AI_PROCESSING\",\"granted\":false}")).andExpect(status().isOk());
        String after = mvc.perform(scoped(get("/api/v1/patients/" + patientId + "/consents"), clinicA))
                .andReturn().getResponse().getContentAsString();
        List<String> aiStatuses = JsonPath.read(after, "$.data[?(@.type == 'AI_PROCESSING')].status");
        assertThat(aiStatuses).containsExactly("WITHDRAWN");

        // Clinic B has no link, so it cannot read this patient's consents.
        mvc.perform(scoped(get("/api/v1/patients/" + patientId + "/consents"), clinicB))
                .andExpect(status().isNotFound());
    }

    @Test
    void staffRecordInClinicConsentButNotPortalOnlyTypes() throws Exception {
        Tenant clinic = onboard(uniqueEmail("dr.consent"), "Consent Clinic");
        String pid = JsonPath.read(mvc.perform(scoped(post("/api/v1/patients"), clinic)
                        .content("{\"fullName\":\"Omar Nabil\",\"phone\":\"+201113334445\"}"))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString(), "$.data.id");

        String granted = mvc.perform(scoped(post("/api/v1/patients/" + pid + "/consents"), clinic)
                        .content("{\"type\":\"COMMUNICATIONS\",\"method\":\"IN_CLINIC_WRITTEN\"}"))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        String consentId = JsonPath.read(granted, "$.data.id");

        mvc.perform(scoped(post("/api/v1/patients/" + pid + "/consents"), clinic)
                        .content("{\"type\":\"COMMUNICATIONS\",\"method\":\"PATIENT_PORTAL\"}"))
                .andExpect(status().isBadRequest());
        mvc.perform(scoped(post("/api/v1/patients/" + pid + "/consents"), clinic)
                        .content("{\"type\":\"CLINIC_CONNECTION\",\"method\":\"IN_CLINIC_WRITTEN\"}"))
                .andExpect(status().isBadRequest());

        mvc.perform(scoped(post("/api/v1/patients/" + pid + "/consents/" + consentId + "/withdraw"), clinic)
                        .content("{\"method\":\"IN_CLINIC_VERBAL\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("WITHDRAWN"));
    }
}
