package com.smartclinic.specialty;

import com.jayway.jsonpath.JsonPath;
import com.smartclinic.support.IntegrationTestBase;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Epic 08: built-in templates, values in visits, required fields, custom versions and historical stability. */
class SpecialtyTemplatesIT extends IntegrationTestBase {
    Tenant clinic;
    String patientId;

    @BeforeEach
    void setUp() throws Exception {
        clinic = onboard(uniqueEmail("dr.tpl"), "Template Clinic"); // GENERAL_PRACTICE by default
        patientId = JsonPath.read(mvc.perform(scoped(post("/api/v1/patients"), clinic).content("{\"fullName\":\"Template Patient\"}"))
                .andReturn().getResponse().getContentAsString(), "$.data.id");
    }

    private String startVisit(String templateCode) throws Exception {
        String body = templateCode == null ? "{\"visitType\":\"NEW_PROBLEM\",\"chiefComplaint\":\"Chest pain\"}"
                : "{\"visitType\":\"NEW_PROBLEM\",\"chiefComplaint\":\"Chest pain\",\"templateCode\":\"" + templateCode + "\"}";
        return mvc.perform(scoped(post("/api/v1/patients/" + patientId + "/visits"), clinic).content(body))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
    }

    private String content(String specialtyJson) {
        return "{\"content\":{\"chiefComplaint\":\"Chest pain\",\"assessment\":\"Stable angina\",\"specialtyValues\":" + specialtyJson + "}}";
    }

    @Test
    void builtInTemplatesAndDefaultFromClinicSpecialty() throws Exception {
        String list = mvc.perform(scoped(get("/api/v1/specialty-templates"), clinic)).andReturn().getResponse().getContentAsString();
        assertThat((List<String>) JsonPath.read(list, "$.data[*].code"))
                .contains("GENERAL_PRACTICE", "CARDIOLOGY", "DERMATOLOGY", "PEDIATRICS", "ORTHOPEDICS", "NEUROLOGY");
        assertThat((String) JsonPath.read(startVisit(null), "$.data.templateCode")).isEqualTo("GENERAL_PRACTICE");
        mvc.perform(scoped(post("/api/v1/patients/" + patientId + "/visits"), clinic)
                .content("{\"visitType\":\"NEW_PROBLEM\",\"templateCode\":\"NOPE\"}")).andExpect(status().isNotFound());
    }

    @Test
    void valuesAreValidatedAndRequiredOnFinalize() throws Exception {
        String visitId = JsonPath.read(startVisit("CARDIOLOGY"), "$.data.id");
        mvc.perform(scoped(put("/api/v1/visits/" + visitId), clinic).content(content("{\"lvef\":120}")))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.error.code").value("SPECIALTY_VALUES_INVALID"));
        mvc.perform(scoped(put("/api/v1/visits/" + visitId), clinic).content(content("{\"nyhaClass\":\"V\"}")))
                .andExpect(status().isBadRequest());
        mvc.perform(scoped(put("/api/v1/visits/" + visitId), clinic).content(content("{\"madeUp\":1}")))
                .andExpect(status().isBadRequest());

        // Drafts may be incomplete…
        mvc.perform(scoped(put("/api/v1/visits/" + visitId), clinic).content(content("{\"lvef\":\"55\",\"cardiacHistory\":[\"hypertension\",\"diabetes\"]}")))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.content.specialtyValues.lvef").value(55));
        // …but required fields block finalizing.
        String r = mvc.perform(scoped(post("/api/v1/visits/" + visitId + "/finalize"), clinic).content("{}"))
                .andExpect(status().isBadRequest()).andReturn().getResponse().getContentAsString();
        assertThat((List<String>) JsonPath.read(r, "$.error.details.fields")).contains("chestPainType: required", "nyhaClass: required");

        mvc.perform(scoped(put("/api/v1/visits/" + visitId), clinic).content(content(
                "{\"lvef\":55,\"chestPainType\":\"typical\",\"nyhaClass\":\"II\",\"cardiacHistory\":[\"hypertension\"]}"))).andExpect(status().isOk());
        mvc.perform(scoped(post("/api/v1/visits/" + visitId + "/finalize"), clinic).content("{}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.status").value("FINALIZED"));

        // Amendments record specialty changes like any other field.
        mvc.perform(scoped(post("/api/v1/visits/" + visitId + "/amendments"), clinic).content(
                "{\"reason\":\"Echo report received\",\"content\":{\"chiefComplaint\":\"Chest pain\",\"assessment\":\"Stable angina\","
                        + "\"specialtyValues\":{\"lvef\":48,\"chestPainType\":\"typical\",\"nyhaClass\":\"II\",\"cardiacHistory\":[\"hypertension\"]}}}"))
                .andExpect(status().isOk());
        String amendments = mvc.perform(scoped(get("/api/v1/visits/" + visitId + "/amendments"), clinic)).andReturn().getResponse().getContentAsString();
        assertThat((List<String>) JsonPath.read(amendments, "$.data[0].changedFields")).containsExactly("specialtyValues");
    }

    @Test
    void customTemplatesAreVersionedAndHistoryStaysStable() throws Exception {
        // Clone the platform cardiology template into the organization.
        String list = mvc.perform(scoped(get("/api/v1/specialty-templates/manage"), clinic)).andReturn().getResponse().getContentAsString();
        String cardioId = ((List<String>) JsonPath.read(list, "$.data[?(@.code == 'CARDIOLOGY')].id")).get(0);
        String draft = mvc.perform(scoped(post("/api/v1/specialty-templates/manage"), clinic)
                        .content("{\"code\":\"HEART_CLINIC\",\"name\":{\"en\":\"Heart clinic\",\"ar\":\"عيادة القلب\"},\"cloneFromId\":\"" + cardioId + "\"}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.status").value("DRAFT")).andReturn().getResponse().getContentAsString();
        String v1Id = JsonPath.read(draft, "$.data.id");
        mvc.perform(scoped(post("/api/v1/specialty-templates/manage/" + v1Id + "/publish"), clinic)).andExpect(status().isOk());

        String visit = startVisit("HEART_CLINIC");
        assertThat((Integer) JsonPath.read(visit, "$.data.templateVersion")).isEqualTo(1);
        String visitId = JsonPath.read(visit, "$.data.id");

        // Version 2 removes the LVEF field.
        String v2 = mvc.perform(scoped(post("/api/v1/specialty-templates/manage/" + v1Id + "/new-version"), clinic))
                .andExpect(jsonPath("$.data.version").value(2)).andReturn().getResponse().getContentAsString();
        String v2Id = JsonPath.read(v2, "$.data.id");
        Map<String, Object> body = JsonPath.read(v2, "$.data");
        List<Map<String, Object>> sections = (List<Map<String, Object>>) body.get("sections");
        sections.forEach(s -> ((List<Map<String, Object>>) s.get("fields")).removeIf(f -> "lvef".equals(f.get("key"))));
        mvc.perform(scoped(put("/api/v1/specialty-templates/manage/" + v2Id), clinic).content(mapper.writeValueAsString(body))).andExpect(status().isOk());
        mvc.perform(scoped(post("/api/v1/specialty-templates/manage/" + v2Id + "/publish"), clinic)).andExpect(status().isOk());
        // Published versions can't be edited.
        mvc.perform(scoped(put("/api/v1/specialty-templates/manage/" + v2Id), clinic).content(mapper.writeValueAsString(body))).andExpect(status().isConflict());

        // The earlier visit still uses v1 (LVEF still valid there); new visits get v2.
        mvc.perform(scoped(put("/api/v1/visits/" + visitId), clinic).content(content("{\"lvef\":60}"))).andExpect(status().isOk());
        String v1Def = mvc.perform(scoped(get("/api/v1/specialty-templates/" + clinic.orgId() + "/HEART_CLINIC/versions/1"), clinic))
                .andReturn().getResponse().getContentAsString();
        assertThat((List<String>) JsonPath.read(v1Def, "$.data.sections[*].fields[*].key")).contains("lvef");
        assertThat((Integer) JsonPath.read(startVisit("HEART_CLINIC"), "$.data.templateVersion")).isEqualTo(2);

        // Other organizations can't see this template; non-admins can't manage templates.
        Tenant other = onboard(uniqueEmail("dr.tpl.other"), "Other Template Clinic");
        mvc.perform(scoped(get("/api/v1/specialty-templates/" + clinic.orgId() + "/HEART_CLINIC/versions/1"), other)).andExpect(status().isNotFound());
        mvc.perform(scoped(get("/api/v1/specialty-templates/manage/" + v1Id), other)).andExpect(status().isNotFound());
    }
}
