package com.smartclinic.tenancy;

import com.jayway.jsonpath.JsonPath;
import com.smartclinic.support.IntegrationTestBase;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** An independent doctor running clinics in several cities (e.g. Cairo and Alexandria). */
class MultiClinicIT extends IntegrationTestBase {

    private String addClinic(Tenant t, String name, String city) throws Exception {
        String r = mvc.perform(scoped(post("/api/v1/organizations/" + t.orgId() + "/clinics"), t)
                        .content("{\"name\":\"" + name + "\",\"city\":\"" + city + "\",\"specialtyCode\":\"CARDIOLOGY\"}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.address.city").value(city))
                .andReturn().getResponse().getContentAsString();
        return JsonPath.read(r, "$.data.id");
    }

    @Test
    void independentDoctorAddsClinicsInOtherCitiesAndWorksInEach() throws Exception {
        Tenant cairo = onboard(uniqueEmail("dr.multi"), "Cairo Clinic");
        String alexId = addClinic(cairo, "Alexandria Clinic", "Alexandria");

        // Both clinics appear in the doctor's workspace, and the doctor has a role in each.
        String ws = mvc.perform(authed(get("/api/v1/tenancy/workspaces"), cairo.token())).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        List<String> names = JsonPath.read(ws, "$.data[0].clinics[*].clinic.name");
        assertThat(names).containsExactlyInAnyOrder("Cairo Clinic", "Alexandria Clinic");
        List<List<String>> roles = JsonPath.read(ws, "$.data[0].clinics[*].roles");
        assertThat(roles).allSatisfy(r -> assertThat(r).contains("DOCTOR"));

        // Each clinic keeps its own patients.
        Tenant alex = new Tenant(cairo.token(), cairo.orgId(), alexId);
        String alexPatient = JsonPath.read(mvc.perform(scoped(post("/api/v1/patients"), alex).content("{\"fullName\":\"Alex Patient\"}"))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString(), "$.data.id");
        mvc.perform(scoped(get("/api/v1/patients/" + alexPatient), cairo)).andExpect(status().is4xxClientError());
        mvc.perform(scoped(get("/api/v1/patients/" + alexPatient), alex)).andExpect(status().isOk());

        // The doctor can set working hours separately in each clinic.
        String me = JsonPath.read(mvc.perform(authed(get("/api/v1/auth/me"), cairo.token())).andReturn().getResponse().getContentAsString(), "$.data.id");
        mvc.perform(scoped(put("/api/v1/clinics/" + alexId + "/doctors/" + me + "/schedule"), alex).content("""
                {"slotMinutes":30,"allowPatientBooking":true,"bookingWindowDays":30,"minNoticeMinutes":60,
                 "weekly":[{"day":"THURSDAY","start":"18:00","end":"00:00"}],"timeOff":[]}"""))
                .andExpect(status().isOk());
    }

    @Test
    void numberOfClinicsFollowsThePlan() throws Exception {
        Tenant t = onboard(uniqueEmail("dr.limit"), "First Clinic");   // trial: up to 3 clinics
        addClinic(t, "Second Clinic", "Alexandria");
        addClinic(t, "Third Clinic", "Giza");
        mvc.perform(scoped(post("/api/v1/organizations/" + t.orgId() + "/clinics"), t).content("{\"name\":\"Fourth Clinic\"}"))
                .andExpect(status().isPaymentRequired()).andExpect(jsonPath("$.error.code").value("PLAN_LIMIT_REACHED"));
    }
}
