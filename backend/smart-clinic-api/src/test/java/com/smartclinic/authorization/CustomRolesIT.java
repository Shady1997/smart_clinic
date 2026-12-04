package com.smartclinic.authorization;

import com.jayway.jsonpath.JsonPath;
import com.smartclinic.support.IntegrationTestBase;
import com.smartclinic.tenancy.domain.ClinicMembership;
import com.smartclinic.tenancy.repo.ClinicMembershipRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.time.Instant;
import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** A doctor defines staff roles from permissions, assigns them, and can't hand out doctor-only powers. */
class CustomRolesIT extends IntegrationTestBase {
    @Autowired ClinicMembershipRepository clinicMembers;

    @Test
    void doctorCreatesAssignsAndDeletesARole() throws Exception {
        Tenant t = onboard(uniqueEmail("dr.roles"), "Roles Clinic");
        String role = mvc.perform(scoped(post("/api/v1/roles"), t).content("""
                        {"name":"Front desk plus","description":"Reception + payments","permissions":["PATIENT_VIEW","APPOINTMENT_VIEW","PAYMENT_VIEW"],"clinicOnly":true}
                        """)).andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        String roleId = JsonPath.read(role, "$.data.id");

        String catalog = mvc.perform(scoped(get("/api/v1/roles/catalog"), t)).andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        assertThat((List<String>) JsonPath.read(catalog, "$.data.clinicPermissions")).contains("PATIENT_VIEW").doesNotContain("VISIT_FINALIZE");

        // Doctor-only permissions can't be put into a custom role.
        mvc.perform(scoped(post("/api/v1/roles"), t).content("""
                {"name":"Not allowed","permissions":["PATIENT_VIEW","PRESCRIPTION_APPROVE"],"clinicOnly":true}
                """)).andExpect(status().isBadRequest());

        // Assign it to a staff member through the normal role-change endpoint.
        String staffEmail = uniqueEmail("staff.roles");
        register(staffEmail, "DOCTOR");
        String staffId = JsonPath.read(mvc.perform(authed(get("/api/v1/auth/me"), login(staffEmail).token())).andReturn().getResponse().getContentAsString(), "$.data.id");
        var m = new ClinicMembership();
        m.setOrganizationId(t.orgId());
        m.setClinicId(t.clinicId());
        m.setUserId(staffId);
        m.setRoles(Set.of("RECEPTIONIST"));
        m.setJoinedAt(Instant.now());
        m = clinicMembers.save(m);
        mvc.perform(scoped(put("/api/v1/clinics/" + t.clinicId() + "/members/" + m.getId() + "/roles"), t)
                .content("{\"roles\":[\"custom:" + roleId + "\"]}")).andExpect(status().isOk());

        // The staff member now has exactly the role's permissions in this clinic.
        Tenant staff = new Tenant(login(staffEmail).token(), t.orgId(), t.clinicId());
        mvc.perform(scoped(get("/api/v1/payments"), staff)).andExpect(status().isOk());
        mvc.perform(scoped(post("/api/v1/patients"), staff).content("{\"fullName\":\"Should Fail\"}")).andExpect(status().isForbidden());

        // A role in use can't be deleted; once unassigned it can.
        mvc.perform(scoped(delete("/api/v1/roles/" + roleId), t)).andExpect(status().isBadRequest());
        mvc.perform(scoped(put("/api/v1/clinics/" + t.clinicId() + "/members/" + m.getId() + "/roles"), t)
                .content("{\"roles\":[\"RECEPTIONIST\"]}")).andExpect(status().isOk());
        mvc.perform(scoped(delete("/api/v1/roles/" + roleId), t)).andExpect(status().isOk());
        mvc.perform(scoped(get("/api/v1/roles"), t)).andExpect(jsonPath("$.data[?(@.id=='" + roleId + "')]").isEmpty());
    }
}
