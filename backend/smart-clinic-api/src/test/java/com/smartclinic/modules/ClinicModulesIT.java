package com.smartclinic.modules;

import com.jayway.jsonpath.JsonPath;
import com.smartclinic.support.IntegrationTestBase;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/** Lab values with reference ranges, prescription sets, stock (earliest expiry first), insurance claims and the visit scribe. */
class ClinicModulesIT extends IntegrationTestBase {
    Tenant clinic;
    String patientId;
    String visitId;

    @BeforeEach
    void setUp() throws Exception {
        clinic = onboard(uniqueEmail("dr.modules"), "Modules Clinic");
        patientId = JsonPath.read(mvc.perform(scoped(post("/api/v1/patients"), clinic)
                .content("{\"fullName\":\"Module Patient\",\"phone\":\"01001234567\",\"confirmNotDuplicate\":true}"))
                .andReturn().getResponse().getContentAsString(), "$.data.id");
        visitId = JsonPath.read(mvc.perform(scoped(post("/api/v1/patients/" + patientId + "/visits"), clinic)
                .content("{\"visitType\":\"NEW_PROBLEM\",\"chiefComplaint\":\"Tired and thirsty\"}")).andReturn().getResponse().getContentAsString(), "$.data.id");
    }

    @Test
    void labResultsAreFlaggedAgainstTheirRangesAndListedOnTheWorklist() throws Exception {
        String orderId = JsonPath.read(mvc.perform(scoped(post("/api/v1/visits/" + visitId + "/orders"), clinic)
                .content("{\"category\":\"LABORATORY\",\"testName\":\"HbA1c + fasting glucose\",\"priority\":\"ROUTINE\"}"))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString(), "$.data.id");
        mvc.perform(scoped(get("/api/v1/orders"), clinic)).andExpect(jsonPath("$.data[0].order.id").value(orderId))
                .andExpect(jsonPath("$.data[0].patientName").value("Module Patient"));
        mvc.perform(scoped(post("/api/v1/orders/" + orderId + "/result"), clinic).content("""
                {"values":[{"name":"HbA1c","value":"7.8","unit":"%","refLow":4,"refHigh":5.6},
                           {"name":"Fasting glucose","value":"٩٥","unit":"mg/dL","refLow":70,"refHigh":99}]}"""))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.resultValues[0].flag").value("HIGH"))
                .andExpect(jsonPath("$.data.resultValues[1].flag").value("NORMAL"))
                .andExpect(jsonPath("$.data.resultAbnormal").value(true))
                .andExpect(jsonPath("$.data.resultSummary").value(org.hamcrest.Matchers.containsString("HbA1c: 7.8 % (H)")));
        mvc.perform(scoped(get("/api/v1/orders").param("resulted", "true"), clinic)).andExpect(jsonPath("$.data[0].order.id").value(orderId));
    }

    @Test
    void prescriptionSetsAreSharedInTheClinicAndNamesAreUnique() throws Exception {
        String body = "{\"name\":\"Diabetes — first line\",\"items\":[{\"label\":\"Metformin 500 mg\",\"dose\":\"1 tablet\",\"frequency\":\"twice daily\",\"asNeeded\":false}]}";
        String id = JsonPath.read(mvc.perform(scoped(post("/api/v1/prescription-sets"), clinic).content(body)).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString(), "$.data.id");
        mvc.perform(scoped(post("/api/v1/prescription-sets"), clinic).content(body)).andExpect(status().isBadRequest());
        mvc.perform(scoped(post("/api/v1/prescription-sets/" + id + "/used"), clinic)).andExpect(status().isOk());
        mvc.perform(scoped(get("/api/v1/prescription-sets"), clinic)).andExpect(jsonPath("$.data[0].timesUsed").value(1));
        mvc.perform(scoped(delete("/api/v1/prescription-sets/" + id), clinic)).andExpect(status().isOk());
        mvc.perform(scoped(get("/api/v1/prescription-sets"), clinic)).andExpect(jsonPath("$.data.length()").value(0));
    }

    @Test
    void stockGoesOutEarliestExpiryFirstAndExpiredStockIsNeverUsed() throws Exception {
        String id = JsonPath.read(mvc.perform(scoped(post("/api/v1/inventory/items"), clinic)
                .content("{\"name\":\"Paracetamol 500 mg\",\"kind\":\"MEDICINE\",\"unit\":\"box\",\"reorderLevel\":5}"))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString(), "$.data.item.id");
        String base = "/api/v1/inventory/items/" + id;
        mvc.perform(scoped(post(base + "/receive"), clinic).content("{\"quantity\":10,\"batchNo\":\"LATE\",\"expiry\":\"" + LocalDate.now().plusYears(1) + "\"}")).andExpect(status().isOk());
        mvc.perform(scoped(post(base + "/receive"), clinic).content("{\"quantity\":4,\"batchNo\":\"SOON\",\"expiry\":\"" + LocalDate.now().plusDays(20) + "\"}"))
                .andExpect(jsonPath("$.data.available").value(14)).andExpect(jsonPath("$.data.expiringSoon").value(4));
        mvc.perform(scoped(post(base + "/receive"), clinic).content("{\"quantity\":4,\"expiry\":\"" + LocalDate.now().minusDays(1) + "\"}")).andExpect(status().isBadRequest());
        String r = mvc.perform(scoped(post(base + "/dispense"), clinic).content("{\"quantity\":6,\"reason\":\"Given to patient\"}")).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.available").value(8)).andExpect(jsonPath("$.data.low").value(false)).andReturn().getResponse().getContentAsString();
        List<String> batches = JsonPath.read(r, "$.data.item.batches[*].batchNo");
        assertThat(batches).containsExactly("LATE"); // SOON (4) was used up first, then 2 from LATE
        mvc.perform(scoped(post(base + "/dispense"), clinic).content("{\"quantity\":50}")).andExpect(status().isBadRequest());
        mvc.perform(scoped(post(base + "/adjust"), clinic).content("{\"quantity\":-4}")).andExpect(status().isBadRequest()); // reason required
        mvc.perform(scoped(post(base + "/adjust"), clinic).content("{\"quantity\":-4,\"reason\":\"Counted\"}"))
                .andExpect(jsonPath("$.data.available").value(4)).andExpect(jsonPath("$.data.low").value(true));
        mvc.perform(scoped(get(base + "/movements"), clinic)).andExpect(jsonPath("$.data[0].type").value("ADJUSTED"));
        mvc.perform(scoped(get("/api/v1/inventory/items"), clinic)).andExpect(jsonPath("$.data.lowCount").value(1));
    }

    @Test
    void insuranceClaimsFollowTheirStepsAndSplitTheBill() throws Exception {
        String companyId = JsonPath.read(mvc.perform(scoped(post("/api/v1/insurance/companies"), clinic)
                .content("{\"name\":\"Nile Health Insurance\",\"defaultCoveragePercent\":80}")).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString(), "$.data.id");
        String coverageId = JsonPath.read(mvc.perform(scoped(post("/api/v1/insurance/patients/" + patientId + "/coverage"), clinic)
                .content("{\"companyId\":\"" + companyId + "\",\"memberNumber\":\"NH-123456\",\"planName\":\"Gold\",\"coveragePercent\":90}"))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString(), "$.data.id");
        String claim = mvc.perform(scoped(post("/api/v1/insurance/claims"), clinic).content("""
                {"patientId":"%s","coverageId":"%s","visitId":"%s","lines":[{"description":"Consultation","amountMinor":30000},{"description":"HbA1c","amountMinor":20000}]}
                """.formatted(patientId, coverageId, visitId))).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.totalMinor").value(50000)).andExpect(jsonPath("$.data.claimedMinor").value(45000))
                .andExpect(jsonPath("$.data.patientShareMinor").value(5000)).andExpect(jsonPath("$.data.status").value("DRAFT"))
                .andReturn().getResponse().getContentAsString();
        String id = JsonPath.read(claim, "$.data.id");
        String st = "/api/v1/insurance/claims/" + id + "/status";
        mvc.perform(scoped(post(st), clinic).content("{\"status\":\"PAID\"}")).andExpect(status().isBadRequest()); // must be submitted first
        mvc.perform(scoped(post(st), clinic).content("{\"status\":\"SUBMITTED\"}")).andExpect(status().isOk());
        mvc.perform(scoped(post(st), clinic).content("{\"status\":\"PARTIALLY_APPROVED\",\"approvedMinor\":40000}")).andExpect(status().isOk());
        mvc.perform(scoped(post(st), clinic).content("{\"status\":\"PAID\",\"paidMinor\":41000}")).andExpect(status().isBadRequest()); // above approved
        mvc.perform(scoped(post(st), clinic).content("{\"status\":\"PAID\"}")).andExpect(jsonPath("$.data.paidMinor").value(40000))
                .andExpect(jsonPath("$.data.history.length()").value(4));
        mvc.perform(scoped(get("/api/v1/insurance/summary"), clinic)).andExpect(jsonPath("$.data.counts.PAID").value(1));
    }

    @Test
    void scribeDraftsANoteFromTheConversationWithTheClinicsOwnModelOnly() throws Exception {
        String url = "/api/v1/visits/" + visitId + "/scribe";
        String talk = "Patient: I am very thirsty and tired for two weeks. Doctor: blood pressure 130/85, sugar may be high.";
        mvc.perform(scoped(post(url), clinic).content("{\"transcript\":\"" + talk + "\"}"))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.error.code").value("AI_DISABLED"));
        mvc.perform(scoped(put("/api/v1/organizations/" + clinic.orgId() + "/settings"), clinic).content("{\"aiEnabled\":true}")).andExpect(status().isOk());
        mvc.perform(scoped(post("/api/v1/patients/" + patientId + "/consents"), clinic)
                .content("{\"type\":\"AI_PROCESSING\",\"method\":\"IN_CLINIC_VERBAL\"}")).andExpect(status().isOk());
        mvc.perform(scoped(post(url), clinic).content("{\"transcript\":\"too short\"}")).andExpect(status().isBadRequest());
        String r = mvc.perform(scoped(post(url), clinic).content("{\"transcript\":\"" + talk + "\",\"language\":\"en\"}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.demo").value(true))
                .andReturn().getResponse().getContentAsString();
        assertThat((String) JsonPath.read(r, "$.data.objective")).contains("130/85");
        List<String> codes = JsonPath.read(r, "$.data.diagnoses[*].icd10");
        assertThat(codes).contains("E11.9");
        String id = JsonPath.read(r, "$.data.id");
        mvc.perform(scoped(post("/api/v1/scribe/" + id + "/applied"), clinic).content("{\"parts\":[\"objective\",\"diagnoses\",\"nonsense\"]}"))
                .andExpect(status().isOk());
    }
}
