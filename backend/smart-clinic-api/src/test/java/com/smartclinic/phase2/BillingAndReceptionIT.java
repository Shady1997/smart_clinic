package com.smartclinic.phase2;

import com.jayway.jsonpath.JsonPath;
import com.smartclinic.appointments.domain.Appointment;
import com.smartclinic.appointments.domain.AppointmentStatus;
import com.smartclinic.support.IntegrationTestBase;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.mock.web.MockMultipartFile;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/** Phase 2: services and prices, invoices with VAT, payments and instalments, tags, merge, import, queue, intake. */
class BillingAndReceptionIT extends IntegrationTestBase {
    @Autowired MongoTemplate mongo;
    Tenant clinic;
    String patientId;

    @BeforeEach
    void setUp() throws Exception {
        clinic = onboard(uniqueEmail("dr.phase2"), "Phase Two Clinic");
        patientId = newPatient("Salma Hassan", "01001112223");
    }

    private String newPatient(String name, String phone) throws Exception {
        return JsonPath.read(mvc.perform(scoped(post("/api/v1/patients"), clinic)
                .content("{\"fullName\":\"" + name + "\",\"phone\":\"" + phone + "\",\"confirmNotDuplicate\":true}"))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString(), "$.data.id");
    }

    @Test
    void invoiceWithVatIsPaidInPartsThroughTheCashDesk() throws Exception {
        String cons = JsonPath.read(mvc.perform(scoped(post("/api/v1/catalog/services"), clinic).content("""
                {"code":"cons","name":"Consultation","category":"CONSULTATION","priceMinor":50000,"taxRatePercent":0,
                 "prices":[{"list":"Insurance A","priceMinor":40000}]}""")).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.code").value("CONS")).andReturn().getResponse().getContentAsString(), "$.data.id");
        String cream = JsonPath.read(mvc.perform(scoped(post("/api/v1/catalog/services"), clinic).content("""
                {"code":"CRM","name":"Skin cream","category":"MEDICATION","priceMinor":10000,"taxRatePercent":14}"""))
                .andReturn().getResponse().getContentAsString(), "$.data.id");
        mvc.perform(scoped(post("/api/v1/catalog/services"), clinic).content("{\"code\":\"CONS\",\"name\":\"Dup\",\"priceMinor\":1}"))
                .andExpect(status().isBadRequest());

        String inv = mvc.perform(scoped(post("/api/v1/invoices"), clinic).content("""
                {"patientId":"%s","priceList":"Insurance A","lines":[{"serviceId":"%s"},{"serviceId":"%s","quantity":2,"discountMinor":5000}]}"""
                .formatted(patientId, cons, cream))).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("DRAFT"))
                .andExpect(jsonPath("$.data.lines[0].unitPriceMinor").value(40000))   // insurance price list
                .andExpect(jsonPath("$.data.lines[1].taxMinor").value(2100))          // 14% of (20000 - 5000)
                .andExpect(jsonPath("$.data.totalMinor").value(57100))
                .andReturn().getResponse().getContentAsString();
        String id = JsonPath.read(inv, "$.data.id");
        mvc.perform(scoped(post("/api/v1/invoices/" + id + "/payments"), clinic).content("{\"amountMinor\":100,\"method\":\"CASH\"}"))
                .andExpect(status().isBadRequest()); // not issued yet
        mvc.perform(scoped(post("/api/v1/invoices/" + id + "/issue"), clinic)).andExpect(jsonPath("$.data.number").value("INV-000001"))
                .andExpect(jsonPath("$.data.status").value("ISSUED"));
        mvc.perform(scoped(put("/api/v1/invoices/" + id + "/instalments"), clinic).content("{\"instalments\":3,\"firstDueDate\":\"" + LocalDate.now().minusDays(1) + "\"}"))
                .andExpect(jsonPath("$.data.instalments.length()").value(3))
                .andExpect(jsonPath("$.data.instalments[2].amountMinor").value(19034)); // 57100 = 19033 + 19033 + 19034
        mvc.perform(scoped(get("/api/v1/invoices").param("overdue", "true"), clinic))
                .andExpect(jsonPath("$.data.overdueMinor").value(19033)).andExpect(jsonPath("$.data.invoices.length()").value(1));
        String paid = mvc.perform(scoped(post("/api/v1/invoices/" + id + "/payments"), clinic).content("{\"amountMinor\":20000,\"method\":\"CASH\"}"))
                .andExpect(jsonPath("$.data.status").value("PARTIALLY_PAID")).andExpect(jsonPath("$.data.balanceMinor").value(37100))
                .andReturn().getResponse().getContentAsString();
        mvc.perform(scoped(post("/api/v1/invoices/" + id + "/payments"), clinic).content("{\"amountMinor\":99999,\"method\":\"CASH\"}"))
                .andExpect(status().isBadRequest()); // more than the balance
        mvc.perform(scoped(get("/api/v1/cash/day"), clinic)).andExpect(jsonPath("$.data.summary.incomeMinor").value(20000));
        mvc.perform(scoped(get("/api/v1/patients/" + patientId + "/statement"), clinic)).andExpect(jsonPath("$.data.balanceMinor").value(37100))
                .andExpect(jsonPath("$.data.overdueMinor").value(0));
        String entry = JsonPath.read(paid, "$.data.payments[0].cashEntryId");
        mvc.perform(scoped(post("/api/v1/invoices/" + id + "/void"), clinic).content("{\"reason\":\"x\"}")).andExpect(status().isBadRequest());
        mvc.perform(scoped(post("/api/v1/invoices/" + id + "/payments/" + entry + "/void"), clinic).content("{\"reason\":\"Wrong amount\"}"))
                .andExpect(jsonPath("$.data.status").value("ISSUED")).andExpect(jsonPath("$.data.balanceMinor").value(57100));
        mvc.perform(scoped(post("/api/v1/invoices/" + id + "/void"), clinic).content("{\"reason\":\"Issued by mistake\"}"))
                .andExpect(jsonPath("$.data.status").value("VOID"));
    }

    @Test
    void tagsMergeAndImport() throws Exception {
        mvc.perform(scoped(put("/api/v1/patients/" + patientId + "/tags"), clinic).content("{\"tags\":[\"Diabetic\",\" VIP \",\"Diabetic\"]}"))
                .andExpect(jsonPath("$.data.tags.length()").value(2));
        mvc.perform(scoped(get("/api/v1/patients").param("tag", "VIP"), clinic)).andExpect(jsonPath("$.data.items[0].id").value(patientId));
        mvc.perform(scoped(get("/api/v1/patients/tags"), clinic)).andExpect(jsonPath("$.data[0]").exists());

        String dup = newPatient("Salma Hasan", "01001112223");
        mvc.perform(scoped(post("/api/v1/invoices"), clinic).content("{\"patientId\":\"" + dup + "\",\"lines\":[{\"description\":\"Dressing\",\"unitPriceMinor\":3000}]}"))
                .andExpect(status().isOk());
        mvc.perform(scoped(get("/api/v1/patients/" + patientId + "/merge/preview").param("mergePatientId", dup), clinic))
                .andExpect(jsonPath("$.data.counts.patient_invoices").value(1));
        mvc.perform(scoped(post("/api/v1/patients/" + patientId + "/merge"), clinic).content("{\"mergePatientId\":\"" + dup + "\",\"reason\":\"Registered twice\"}"))
                .andExpect(jsonPath("$.data.moved.patient_invoices").value(1));
        mvc.perform(scoped(get("/api/v1/patients/" + dup), clinic)).andExpect(status().isNotFound());
        mvc.perform(scoped(get("/api/v1/invoices").param("patientId", patientId), clinic)).andExpect(jsonPath("$.data.invoices.length()").value(1));

        String csv = "Name,Phone,Date of birth,Gender,Tags\n\"Omar, Junior\",01009998887,25/03/2015,male,Child;Asthma\n,0100,,,\nSalma Hassan,01001112223,,,\n";
        var file = new MockMultipartFile("file", "patients.csv", "text/csv", csv.getBytes(StandardCharsets.UTF_8));
        mvc.perform(multipart("/api/v1/imports/patients").file(file).header("Authorization", "Bearer " + clinic.token()).header("X-Organization-Id", clinic.orgId()).header("X-Clinic-Id", clinic.clinicId()))
                .andExpect(jsonPath("$.data.committed").value(false)).andExpect(jsonPath("$.data.rows").value(3))
                .andExpect(jsonPath("$.data.errors").value(1));
        mvc.perform(multipart("/api/v1/imports/patients").file(file).param("commit", "true").header("Authorization", "Bearer " + clinic.token()).header("X-Organization-Id", clinic.orgId()).header("X-Clinic-Id", clinic.clinicId()))
                .andExpect(jsonPath("$.data.ok").value(1)).andExpect(jsonPath("$.data.skipped").value(1));
        mvc.perform(scoped(get("/api/v1/patients").param("tag", "Asthma"), clinic)).andExpect(jsonPath("$.data.items[0].fullName").value("Omar, Junior"));
    }

    @Test
    void selfCheckInGivesANumberAndTheBoardShowsNoNames() throws Exception {
        String display = mvc.perform(scoped(get("/api/v1/reception/display"), clinic)).andReturn().getResponse().getContentAsString();
        String token = JsonPath.read(display, "$.data.token");
        var a = new Appointment();
        a.setOrganizationId(clinic.orgId());
        a.setClinicId(clinic.clinicId());
        a.setPatientId(patientId);
        a.setPatientName("Salma Hassan");
        a.setDoctorId("doc-1");
        a.setDoctorName("Dr. Nour");
        a.setTimezone("Africa/Cairo");
        a.setStartAt(LocalDate.now(ZoneId.of("Africa/Cairo")).atTime(23, 30).atZone(ZoneId.of("Africa/Cairo")).toInstant());
        a.setEndAt(a.getStartAt().plusSeconds(900));
        a.setStatus(AppointmentStatus.BOOKED);
        mongo.insert(a);

        mvc.perform(post("/api/v1/public/display/" + token + "/check-in").contentType("application/json").content("{\"phone\":\"0100 999 0000\"}"))
                .andExpect(status().isNotFound());
        mvc.perform(post("/api/v1/public/display/" + token + "/check-in").contentType("application/json").content("{\"phone\":\"+20 100 111 2223\"}"))
                .andExpect(jsonPath("$.data.number").value(1)).andExpect(jsonPath("$.data.doctorName").value("Dr. Nour"));
        String board = mvc.perform(get("/api/v1/public/display/" + token + "/board")).andExpect(jsonPath("$.data.waiting[0].number").value(1))
                .andReturn().getResponse().getContentAsString();
        assertThat(board).doesNotContain("Salma");
        mvc.perform(scoped(post("/api/v1/reception/queue/call-next"), clinic).content("{\"room\":\"Room 2\"}")).andExpect(jsonPath("$.data.number").value(1));
        mvc.perform(get("/api/v1/public/display/" + token + "/board")).andExpect(jsonPath("$.data.nowServing[0].room").value("Room 2"))
                .andExpect(jsonPath("$.data.waiting.length()").value(0));
        mvc.perform(get("/api/v1/public/display/not-a-token/board")).andExpect(status().isNotFound());
    }

    @Test
    void intakeFormIsAnsweredByLink() throws Exception {
        String tpl = JsonPath.read(mvc.perform(scoped(post("/api/v1/intake/templates/starter"), clinic)).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString(), "$.data.id");
        String sent = mvc.perform(scoped(post("/api/v1/intake/requests"), clinic).content("{\"templateId\":\"" + tpl + "\",\"patientId\":\"" + patientId + "\"}"))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        String path = JsonPath.read(sent, "$.data.path");
        String token = path.substring(path.lastIndexOf('/') + 1);
        mvc.perform(get("/api/v1/public/intake/" + token)).andExpect(jsonPath("$.data.patientFirstName").value("Salma"))
                .andExpect(jsonPath("$.data.submitted").value(false));
        mvc.perform(post("/api/v1/public/intake/" + token).contentType("application/json").content("{\"reason\":\"Rash\"}"))
                .andExpect(status().isBadRequest()); // consent missing
        mvc.perform(post("/api/v1/public/intake/" + token).contentType("application/json")
                .content("{\"reason\":\"Rash on arms\",\"conditions\":[\"Asthma\"],\"smoker\":false,\"consent\":true}")).andExpect(status().isOk());
        mvc.perform(scoped(get("/api/v1/patients/" + patientId + "/intake"), clinic)).andExpect(jsonPath("$.data[0].status").value("SUBMITTED"))
                .andExpect(jsonPath("$.data[0].answers.reason").value("Rash on arms"));
        mvc.perform(post("/api/v1/public/intake/" + token).contentType("application/json").content("{\"reason\":\"again\",\"consent\":true}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void anInvoiceIsOnlyVisibleToItsClinic() throws Exception {
        Tenant other = onboard(uniqueEmail("dr.other"), "Other Clinic");
        String id = JsonPath.read(mvc.perform(scoped(post("/api/v1/invoices"), clinic).content("{\"patientId\":\"" + patientId + "\",\"lines\":[{\"description\":\"X\",\"unitPriceMinor\":100}]}"))
                .andReturn().getResponse().getContentAsString(), "$.data.id");
        mvc.perform(scoped(get("/api/v1/invoices/" + id), other)).andExpect(status().isNotFound());
        assertThat(List.of(Instant.now())).isNotEmpty();
    }
}
