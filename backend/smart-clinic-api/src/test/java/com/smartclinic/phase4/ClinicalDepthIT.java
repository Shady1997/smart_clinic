package com.smartclinic.phase4;

import com.jayway.jsonpath.JsonPath;
import com.smartclinic.support.IntegrationTestBase;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;

import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/** Phase 4: dental chart, growth percentiles, vaccinations, body marks, referral letters, critical results, purchasing, AI history. */
class ClinicalDepthIT extends IntegrationTestBase {
    Tenant clinic;
    String childId;
    String visitId;

    @BeforeEach
    void setUp() throws Exception {
        clinic = onboard(uniqueEmail("dr.phase4"), "Phase Four Clinic");
        String dob = LocalDate.now().minusMonths(13).toString();
        childId = JsonPath.read(mvc.perform(scoped(post("/api/v1/patients"), clinic)
                .content("{\"fullName\":\"Laila Samir\",\"phone\":\"01005550044\",\"gender\":\"FEMALE\",\"dateOfBirth\":\"" + dob + "\",\"confirmNotDuplicate\":true}"))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString(), "$.data.id");
        visitId = JsonPath.read(mvc.perform(scoped(post("/api/v1/patients/" + childId + "/visits"), clinic)
                .content("{\"visitType\":\"NEW_PROBLEM\",\"chiefComplaint\":\"Fever and cough\"}")).andReturn().getResponse().getContentAsString(), "$.data.id");
    }

    @Test
    void dentalChartKeepsEachToothAndItsHistory() throws Exception {
        mvc.perform(scoped(put("/api/v1/patients/" + childId + "/dental/teeth/36"), clinic).content("{\"condition\":\"CARIES\",\"surfaces\":[\"o\",\"M\"]}"))
                .andExpect(jsonPath("$.data.teeth['36'].condition").value("CARIES"))
                .andExpect(jsonPath("$.data.teeth['36'].surfaces[0]").value("M"));
        mvc.perform(scoped(put("/api/v1/patients/" + childId + "/dental/teeth/36"), clinic).content("{\"condition\":\"FILLED\",\"surfaces\":[\"O\",\"M\"]}"))
                .andExpect(jsonPath("$.data.history[0].from").value("CARIES"))
                .andExpect(jsonPath("$.data.history[0].to").value("FILLED"));
        mvc.perform(scoped(put("/api/v1/patients/" + childId + "/dental/teeth/19"), clinic).content("{\"condition\":\"MISSING\"}"))
                .andExpect(status().isBadRequest());
        mvc.perform(scoped(put("/api/v1/patients/" + childId + "/dental/teeth/56"), clinic).content("{\"condition\":\"MISSING\"}"))
                .andExpect(status().isBadRequest()); // baby teeth go to 5
    }

    @Test
    void growthPointsGetPercentilesAndVaccinesShowWhatIsDue() throws Exception {
        mvc.perform(scoped(post("/api/v1/patients/" + childId + "/growth"), clinic)
                        .content("{\"measuredOn\":\"" + LocalDate.now() + "\",\"weightKg\":9.0,\"heightCm\":74.5,\"headCm\":45}"))
                .andExpect(status().isOk());
        mvc.perform(scoped(get("/api/v1/patients/" + childId + "/growth"), clinic))
                .andExpect(jsonPath("$.data.canChart").value(true))
                .andExpect(jsonPath("$.data.officialTables").value(false))
                .andExpect(jsonPath("$.data.points[0].percentile.WFA").value(org.hamcrest.Matchers.both(org.hamcrest.Matchers.greaterThan(30.0)).and(org.hamcrest.Matchers.lessThan(70.0))))
                .andExpect(jsonPath("$.data.curves.WFA.length()").value(61));
        mvc.perform(scoped(post("/api/v1/patients/" + childId + "/growth"), clinic).content("{\"measuredOn\":\"" + LocalDate.now().plusDays(2) + "\",\"weightKg\":9}"))
                .andExpect(status().isBadRequest());

        mvc.perform(scoped(get("/api/v1/patients/" + childId + "/vaccinations"), clinic))
                .andExpect(jsonPath("$.data.exampleSchedule").value(true))
                .andExpect(jsonPath("$.data.schedule[0].state").value("OVERDUE"));
        mvc.perform(scoped(post("/api/v1/patients/" + childId + "/vaccinations"), clinic)
                        .content("{\"code\":\"hepb\",\"name\":\"Hepatitis B\",\"doseNumber\":1,\"status\":\"GIVEN_ELSEWHERE\",\"givenOn\":\"" + LocalDate.now().minusMonths(13) + "\"}"))
                .andExpect(jsonPath("$.data.code").value("HEPB"));
        mvc.perform(scoped(post("/api/v1/patients/" + childId + "/vaccinations"), clinic)
                        .content("{\"code\":\"HEPB\",\"name\":\"Hepatitis B\",\"doseNumber\":1,\"givenOn\":\"" + LocalDate.now() + "\"}"))
                .andExpect(status().isBadRequest()); // already recorded
        mvc.perform(scoped(get("/api/v1/patients/" + childId + "/vaccinations"), clinic)).andExpect(jsonPath("$.data.schedule[0].state").value("DONE"));

        mvc.perform(scoped(post("/api/v1/patients/" + childId + "/body-marks"), clinic).content("{\"view\":\"FRONT\",\"x\":0.4,\"y\":0.3,\"kind\":\"RASH\",\"label\":\"Chest rash\"}"))
                .andExpect(status().isOk());
        mvc.perform(scoped(get("/api/v1/patients/" + childId + "/summary-card"), clinic))
                .andExpect(jsonPath("$.data.ageText").value("13m"))
                .andExpect(jsonPath("$.data.bodyMarksActive").value(1))
                .andExpect(jsonPath("$.data.vaccinesOverdue").value(org.hamcrest.Matchers.greaterThan(0)));
    }

    @Test
    void criticalResultsNeedAnAcknowledgementAndShowAsTrends() throws Exception {
        String order = JsonPath.read(mvc.perform(scoped(post("/api/v1/visits/" + visitId + "/orders"), clinic)
                .content("{\"category\":\"LABORATORY\",\"testName\":\"Electrolytes\",\"priority\":\"URGENT\"}")).andReturn().getResponse().getContentAsString(), "$.data.id");
        mvc.perform(scoped(post("/api/v1/orders/" + order + "/result"), clinic).content("""
                {"values":[{"name":"K+","value":"6.9","unit":"mmol/L","refLow":3.5,"refHigh":5.1},{"name":"Sodium","value":"139","unit":"mmol/L","refLow":135,"refHigh":145}]}"""))
                .andExpect(jsonPath("$.data.critical").value(true))
                .andExpect(jsonPath("$.data.criticalValues[0]").value(containsString("critical > 6.2")));
        mvc.perform(scoped(get("/api/v1/labs/critical"), clinic)).andExpect(jsonPath("$.data[0].patientName").value("Laila Samir"));
        mvc.perform(scoped(get("/api/v1/tasks?scope=all"), clinic)).andExpect(jsonPath("$.data[0].source").value("LAB_RESULT"))
                .andExpect(jsonPath("$.data[0].priority").value("HIGH"));
        mvc.perform(scoped(post("/api/v1/orders/" + order + "/acknowledge-critical"), clinic).content("{\"action\":\" \"}")).andExpect(status().isBadRequest());
        mvc.perform(scoped(post("/api/v1/orders/" + order + "/acknowledge-critical"), clinic).content("{\"action\":\"Mother called, sent to ER\"}"))
                .andExpect(jsonPath("$.data.criticalAction").value("Mother called, sent to ER"));
        mvc.perform(scoped(get("/api/v1/labs/critical"), clinic)).andExpect(jsonPath("$.data.length()").value(0));

        String second = JsonPath.read(mvc.perform(scoped(post("/api/v1/visits/" + visitId + "/orders"), clinic)
                .content("{\"category\":\"LABORATORY\",\"testName\":\"Electrolytes\"}")).andReturn().getResponse().getContentAsString(), "$.data.id");
        mvc.perform(scoped(post("/api/v1/orders/" + second + "/result"), clinic).content("{\"values\":[{\"name\":\"K+\",\"value\":\"4.8\",\"unit\":\"mmol/L\"}]}"))
                .andExpect(jsonPath("$.data.critical").doesNotExist());
        mvc.perform(scoped(get("/api/v1/patients/" + childId + "/lab-trends"), clinic))
                .andExpect(jsonPath("$.data[0].name").value("K+"))
                .andExpect(jsonPath("$.data[0].points.length()").value(2))
                .andExpect(jsonPath("$.data[0].change").value(-2.1));
    }

    @Test
    void referralLettersArePrefilledAndLockedWhenIssued() throws Exception {
        mvc.perform(scoped(post("/api/v1/patients/" + childId + "/history"), clinic)
                .content("{\"category\":\"ALLERGY\",\"title\":\"Penicillin\",\"severity\":\"SEVERE\",\"reaction\":\"Rash\"}")).andExpect(status().isOk());
        mvc.perform(scoped(get("/api/v1/patients/" + childId + "/referrals/prefill"), clinic))
                .andExpect(jsonPath("$.data.allergies").value("Penicillin (Rash)"))
                .andExpect(jsonPath("$.data.reason").value("Fever and cough"));
        mvc.perform(scoped(post("/api/v1/patients/" + childId + "/referrals"), clinic).content("{\"reason\":\"x\"}")).andExpect(status().isBadRequest());
        String id = JsonPath.read(mvc.perform(scoped(post("/api/v1/patients/" + childId + "/referrals"), clinic)
                .content("{\"toSpecialty\":\"Paediatric pulmonology\",\"urgency\":\"SOON\",\"reason\":\"Recurrent wheeze\"}"))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString(), "$.data.id");
        mvc.perform(scoped(post("/api/v1/referrals/" + id + "/issue"), clinic))
                .andExpect(jsonPath("$.data.status").value("ISSUED"))
                .andExpect(jsonPath("$.data.number").value(containsString("REF-")));
        mvc.perform(scoped(put("/api/v1/referrals/" + id), clinic).content("{\"toSpecialty\":\"ENT\",\"reason\":\"y\"}")).andExpect(status().isBadRequest());
    }

    @Test
    void purchaseOrdersFillStockAndTransfersMoveItBetweenClinics() throws Exception {
        String item = JsonPath.read(mvc.perform(scoped(post("/api/v1/inventory/items"), clinic)
                .content("{\"name\":\"Amoxicillin 250mg susp\",\"kind\":\"MEDICINE\",\"unit\":\"bottle\",\"reorderLevel\":5}")).andReturn().getResponse().getContentAsString(), "$.data.item.id");
        mvc.perform(scoped(get("/api/v1/inventory/purchase-orders/suggestions"), clinic)).andExpect(jsonPath("$.data[0].suggested").value(10));
        String supplier = JsonPath.read(mvc.perform(scoped(post("/api/v1/inventory/suppliers"), clinic)
                .content("{\"name\":\"Nile Pharma\",\"phone\":\"0223456789\"}")).andReturn().getResponse().getContentAsString(), "$.data.id");
        String po = JsonPath.read(mvc.perform(scoped(post("/api/v1/inventory/purchase-orders"), clinic)
                .content("{\"supplierId\":\"" + supplier + "\",\"lines\":[{\"itemId\":\"" + item + "\",\"quantity\":10,\"unitCostMinor\":3500}]}"))
                .andExpect(jsonPath("$.data.totalMinor").value(35000)).andReturn().getResponse().getContentAsString(), "$.data.id");
        mvc.perform(scoped(post("/api/v1/inventory/purchase-orders/" + po + "/receive"), clinic).content("[{\"line\":0,\"quantity\":4}]"))
                .andExpect(status().isBadRequest()); // not placed yet
        mvc.perform(scoped(post("/api/v1/inventory/purchase-orders/" + po + "/place"), clinic)).andExpect(jsonPath("$.data.number").value(containsString("PO-")));
        String expiry = LocalDate.now().plusMonths(8).toString();
        mvc.perform(scoped(post("/api/v1/inventory/purchase-orders/" + po + "/receive"), clinic)
                        .content("[{\"line\":0,\"quantity\":6,\"batchNo\":\"B1\",\"expiry\":\"" + expiry + "\"}]"))
                .andExpect(jsonPath("$.data.status").value("PARTLY_RECEIVED"));
        mvc.perform(scoped(post("/api/v1/inventory/purchase-orders/" + po + "/receive"), clinic).content("[{\"line\":0,\"quantity\":5}]"))
                .andExpect(status().isBadRequest()); // only 4 left

        String branchId = JsonPath.read(mvc.perform(scoped(post("/api/v1/organizations/" + clinic.orgId() + "/clinics"), clinic)
                .content("{\"name\":\"Branch Two\",\"city\":\"Giza\"}")).andReturn().getResponse().getContentAsString(), "$.data.id");
        Tenant branch = new Tenant(clinic.token(), clinic.orgId(), branchId);
        mvc.perform(scoped(post("/api/v1/inventory/transfers"), clinic).content("{\"toClinicId\":\"" + branchId + "\",\"lines\":[{\"itemId\":\"" + item + "\",\"quantity\":7}]}"))
                .andExpect(status().isBadRequest()); // only 6 in stock
        String tr = JsonPath.read(mvc.perform(scoped(post("/api/v1/inventory/transfers"), clinic)
                        .content("{\"toClinicId\":\"" + branchId + "\",\"lines\":[{\"itemId\":\"" + item + "\",\"quantity\":2}]}"))
                .andExpect(jsonPath("$.data.lines[0].batches[0].batchNo").value("B1")).andReturn().getResponse().getContentAsString(), "$.data.id");
        mvc.perform(scoped(post("/api/v1/inventory/transfers/" + tr + "/receive"), clinic)).andExpect(status().isBadRequest()); // sender can't confirm
        mvc.perform(scoped(post("/api/v1/inventory/transfers/" + tr + "/receive"), branch)).andExpect(jsonPath("$.data.status").value("RECEIVED"));
        mvc.perform(scoped(get("/api/v1/inventory/items"), branch))
                .andExpect(jsonPath("$.data.items[0].item.name").value("Amoxicillin 250mg susp"))
                .andExpect(jsonPath("$.data.items[0].available").value(2))
                .andExpect(jsonPath("$.data.items[0].nextExpiry").value(expiry));
        mvc.perform(scoped(get("/api/v1/inventory/items"), clinic)).andExpect(jsonPath("$.data.items[0].available").value(4));
    }

    @Test
    void aiHistoryStartsEmpty() throws Exception {
        mvc.perform(scoped(get("/api/v1/ai/history?days=30"), clinic))
                .andExpect(jsonPath("$.data.requests").value(0))
                .andExpect(jsonPath("$.data.acceptanceRate").doesNotExist());
    }
}
