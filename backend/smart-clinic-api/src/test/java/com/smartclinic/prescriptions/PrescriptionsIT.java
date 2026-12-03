package com.smartclinic.prescriptions;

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

/** Epic 10 / blueprint scenario 4: catalogue, safety checks, assistant drafts, doctor-only approval, acknowledgements, portal. */
class PrescriptionsIT extends IntegrationTestBase {
    @Autowired PlatformUserLookup userLookup;
    @Autowired ClinicMembershipRepository clinicMembers;

    Tenant clinic;
    String patientId;
    String visitId;
    String pt;

    @BeforeEach
    void setUp() throws Exception {
        clinic = onboard(uniqueEmail("dr.rx"), "Rx Clinic");
        String email = uniqueEmail("pt.rx");
        register(email, "PATIENT");
        pt = login(email).token();
        mvc.perform(authed(put("/api/v1/me/patient-profile"), pt).content("{\"fullName\":\"Rx Patient\"}")).andExpect(status().isOk());
        String code = JsonPath.read(mvc.perform(authed(post("/api/v1/me/patient-profile/share-code"), pt)).andReturn().getResponse().getContentAsString(), "$.data.code");
        patientId = JsonPath.read(mvc.perform(scoped(post("/api/v1/patients/connect"), clinic).content("{\"code\":\"" + code + "\"}"))
                .andReturn().getResponse().getContentAsString(), "$.data.id");
        mvc.perform(scoped(post("/api/v1/patients/" + patientId + "/history"), clinic)
                .content("{\"category\":\"ALLERGY\",\"title\":\"حساسية من البنسلين\",\"severity\":\"SEVERE\"}")).andExpect(status().isOk());
        visitId = JsonPath.read(mvc.perform(scoped(post("/api/v1/patients/" + patientId + "/visits"), clinic)
                .content("{\"visitType\":\"NEW_PROBLEM\",\"chiefComplaint\":\"Sore throat\"}")).andReturn().getResponse().getContentAsString(), "$.data.id");
    }

    private String medId(String q) throws Exception {
        String r = mvc.perform(scoped(get("/api/v1/medications/search").param("q", q), clinic)).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        return JsonPath.read(r, "$.data[0].id");
    }

    private Tenant member(String role) throws Exception {
        String email = uniqueEmail("m." + role.toLowerCase());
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

    @Test
    void catalogueSearchInEnglishAndArabicWithAlternatives() throws Exception {
        String r = mvc.perform(scoped(get("/api/v1/medications/search").param("q", "aug"), clinic)).andReturn().getResponse().getContentAsString();
        assertThat((List<String>) JsonPath.read(r, "$.data[*].brandName")).contains("Augmentin 1 g");
        String ar = mvc.perform(scoped(get("/api/v1/medications/search").param("q", "أوجمنتين"), clinic)).andReturn().getResponse().getContentAsString();
        assertThat((List<String>) JsonPath.read(ar, "$.data[*].brandName")).contains("Augmentin 1 g");
        String generic = mvc.perform(scoped(get("/api/v1/medications/search").param("q", "amoxi"), clinic)).andReturn().getResponse().getContentAsString();
        assertThat((List<String>) JsonPath.read(generic, "$.data[*].brandName")).contains("Augmentin 1 g", "Amoxil 500");

        String alt = mvc.perform(scoped(get("/api/v1/medications/" + medId("augmentin") + "/alternatives"), clinic))
                .andReturn().getResponse().getContentAsString();
        assertThat((List<String>) JsonPath.read(alt, "$.data[*].brandName")).contains("Hibiotic 1 g");
        mvc.perform(scoped(get("/api/v1/medications/datasets"), clinic)).andExpect(jsonPath("$.data.catalog.demo").value(true));
    }

    @Test
    void assistantDraftsDoctorMustAcknowledgeAllergyThenFinalizes() throws Exception {
        Tenant assistant = member("MEDICAL_ASSISTANT");
        String rxId = JsonPath.read(mvc.perform(scoped(post("/api/v1/visits/" + visitId + "/prescriptions"), assistant))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString(), "$.data.id");

        String saved = mvc.perform(scoped(put("/api/v1/prescriptions/" + rxId), assistant).content("""
                {"items":[{"medicationId":"%s","dose":"1 tablet","frequency":"every 12 hours","duration":"7 days"}]}
                """.formatted(medId("augmentin")))).andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        List<String> types = JsonPath.read(saved, "$.data.safety.alerts[*].type");
        assertThat(types).contains("ALLERGY", "DEMO_DATA");
        assertThat((String) JsonPath.read(saved, "$.data.items[0].route")).isEqualTo("oral"); // default route from catalogue

        // Blueprint scenario 6: an assistant can't finalize.
        mvc.perform(scoped(post("/api/v1/prescriptions/" + rxId + "/finalize"), assistant).content("{}")).andExpect(status().isForbidden());

        // Doctor without acknowledging the allergy → refused with the alerts.
        String refused = mvc.perform(scoped(post("/api/v1/prescriptions/" + rxId + "/finalize"), clinic).content("{}"))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.error.code").value("SAFETY_ACKNOWLEDGEMENT_REQUIRED"))
                .andReturn().getResponse().getContentAsString();
        String allergyCode = JsonPath.read(refused, "$.error.details.alerts[0].code");
        assertThat(allergyCode).startsWith("ALLERGY:");

        mvc.perform(scoped(post("/api/v1/prescriptions/" + rxId + "/finalize"), clinic).content("""
                {"acknowledgements":[{"code":"%s","reason":"Allergy previously disproven by skin test (documented 2025)"}]}
                """.formatted(allergyCode)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("FINALIZED"))
                .andExpect(jsonPath("$.data.acknowledgements[0].code").value(allergyCode));

        // Finalized is locked.
        mvc.perform(scoped(put("/api/v1/prescriptions/" + rxId), clinic).content("{\"items\":[]}")).andExpect(status().isConflict());
        // Patient sees it (without the internal safety data) and is notified.
        mvc.perform(authed(get("/api/v1/me/prescriptions/" + rxId), pt))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.safety").doesNotExist());
        List<String> notif = JsonPath.read(mvc.perform(authed(get("/api/v1/notifications"), pt)).andReturn().getResponse().getContentAsString(), "$.data.items[*].type");
        assertThat(notif).contains("PRESCRIPTION_READY");
    }

    @Test
    void interactionsWithCurrentMedicinesIncompleteDosingAndCancellation() throws Exception {
        // First prescription: warfarin, finalized → becomes a current medicine.
        String first = JsonPath.read(mvc.perform(scoped(post("/api/v1/visits/" + visitId + "/prescriptions"), clinic)).andReturn().getResponse().getContentAsString(), "$.data.id");
        mvc.perform(scoped(put("/api/v1/prescriptions/" + first), clinic).content("""
                {"items":[{"medicationId":"%s","dose":"1 tablet","route":"oral","frequency":"once daily","duration":"3 months"}]}
                """.formatted(medId("marevan")))).andExpect(status().isOk());
        mvc.perform(scoped(post("/api/v1/prescriptions/" + first + "/finalize"), clinic).content("{}")).andExpect(status().isOk());

        // Second: Brufen → NSAID + current warfarin is MAJOR.
        String second = JsonPath.read(mvc.perform(scoped(post("/api/v1/visits/" + visitId + "/prescriptions"), clinic)).andReturn().getResponse().getContentAsString(), "$.data.id");
        String saved = mvc.perform(scoped(put("/api/v1/prescriptions/" + second), clinic).content("""
                {"items":[{"medicationId":"%s","dose":"1 tablet","route":"oral","frequency":"every 8 hours"}]}
                """.formatted(medId("brufen")))).andReturn().getResponse().getContentAsString();
        List<String> severities = JsonPath.read(saved, "$.data.safety.alerts[?(@.type == 'INTERACTION')].params.severity");
        assertThat(severities).contains("MAJOR");

        // Missing duration → incomplete.
        mvc.perform(scoped(post("/api/v1/prescriptions/" + second + "/finalize"), clinic).content("{}"))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.error.code").value("PRESCRIPTION_INCOMPLETE"));

        // A reason that's too short doesn't count as an acknowledgement.
        mvc.perform(scoped(put("/api/v1/prescriptions/" + second), clinic).content("""
                {"items":[{"medicationId":"%s","dose":"1 tablet","route":"oral","frequency":"every 8 hours","duration":"3 days"}]}
                """.formatted(medId("brufen")))).andExpect(status().isOk());
        String refused = mvc.perform(scoped(post("/api/v1/prescriptions/" + second + "/finalize"), clinic).content("{}"))
                .andExpect(status().isConflict()).andReturn().getResponse().getContentAsString();
        String code = JsonPath.read(refused, "$.error.details.alerts[0].code");
        mvc.perform(scoped(post("/api/v1/prescriptions/" + second + "/finalize"), clinic)
                .content("{\"acknowledgements\":[{\"code\":\"" + code + "\",\"reason\":\"ok\"}]}")).andExpect(status().isConflict());

        // Cancel the warfarin prescription: finalized ones need a reason and stay on record.
        mvc.perform(scoped(post("/api/v1/prescriptions/" + first + "/cancel"), clinic).content("{}")).andExpect(status().isBadRequest());
        mvc.perform(scoped(post("/api/v1/prescriptions/" + first + "/cancel"), clinic).content("{\"reason\":\"INR too high, stopped\"}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.status").value("CANCELLED"));

        // Other clinics can't see these prescriptions.
        Tenant other = onboard(uniqueEmail("dr.rx.other"), "Other Rx");
        mvc.perform(scoped(get("/api/v1/prescriptions/" + first), other)).andExpect(status().isNotFound());
    }
}
