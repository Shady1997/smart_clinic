package com.smartclinic.cashdesk;

import com.jayway.jsonpath.JsonPath;
import com.smartclinic.support.IntegrationTestBase;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Arrays;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/** Cash desk receipts/expenses/voids/day close, income & visit reports, and WhatsApp reminders. */
class CashDeskAndReportsIT extends IntegrationTestBase {
    @Autowired MongoTemplate mongoTemplate;
    Tenant clinic;
    String doctorId;
    String patientId;

    @BeforeEach
    void setUp() throws Exception {
        clinic = onboard(uniqueEmail("dr.cash"), "Cash Clinic");
        doctorId = JsonPath.read(mvc.perform(authed(get("/api/v1/auth/me"), clinic.token())).andReturn().getResponse().getContentAsString(), "$.data.id");
        String weekly = String.join(",", Arrays.stream(java.time.DayOfWeek.values())
                .map(d -> "{\"day\":\"" + d + "\",\"start\":\"09:00\",\"end\":\"12:00\"}").toList());
        mvc.perform(scoped(put("/api/v1/clinics/" + clinic.clinicId() + "/doctors/" + doctorId + "/schedule"), clinic).content("""
                {"slotMinutes":30,"allowPatientBooking":true,"bookingWindowDays":30,"minNoticeMinutes":60,
                 "consultationFeeMinor":20000,"onlineDiscountPercent":0,"requirePrepayment":false,"weekly":[%s],"timeOff":[]}
                """.formatted(weekly))).andExpect(status().isOk());
        patientId = JsonPath.read(mvc.perform(scoped(post("/api/v1/patients"), clinic)
                        .content("{\"fullName\":\"Cash Patient\",\"phone\":\"01001234567\",\"whatsappOptIn\":true,\"confirmNotDuplicate\":true}"))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString(), "$.data.id");
    }

    private String bookAppointment() throws Exception {
        String slug = JsonPath.read(mvc.perform(scoped(get("/api/v1/profiles/clinic"), clinic)).andReturn().getResponse().getContentAsString(), "$.data.slug");
        LocalDate day = LocalDate.now(ZoneId.of("Africa/Cairo")).plusDays(3);
        String start = JsonPath.read(mvc.perform(get("/api/v1/public/clinics/" + slug + "/doctors/" + doctorId + "/availability")
                .param("from", day.toString()).param("to", day.toString())).andReturn().getResponse().getContentAsString(), "$.data[0].start");
        return JsonPath.read(mvc.perform(scoped(post("/api/v1/appointments"), clinic)
                        .content("{\"patientId\":\"" + patientId + "\",\"doctorId\":\"" + doctorId + "\",\"startAt\":\"" + start + "\"}"))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString(), "$.data.id");
    }

    @Test
    void receiptsExpensesVoidsAndClosingTheDay() throws Exception {
        String appointmentId = bookAppointment();
        String receipt = mvc.perform(scoped(post("/api/v1/cash/entries"), clinic).content("""
                {"type":"INCOME","amountMinor":20000,"method":"CASH","category":"CONSULTATION","appointmentId":"%s"}
                """.formatted(appointmentId))).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.patientName").value("Cash Patient"))
                .andExpect(jsonPath("$.data.receiptNumber").value(1))
                .andReturn().getResponse().getContentAsString();
        String receiptId = JsonPath.read(receipt, "$.data.id");

        // The same appointment can't be paid twice.
        mvc.perform(scoped(post("/api/v1/cash/entries"), clinic).content("""
                {"type":"INCOME","amountMinor":20000,"method":"CASH","appointmentId":"%s"}""".formatted(appointmentId)))
                .andExpect(status().isBadRequest());
        mvc.perform(scoped(get("/api/v1/cash/paid-appointments").param("ids", appointmentId), clinic))
                .andExpect(jsonPath("$.data." + appointmentId).value(1));

        mvc.perform(scoped(post("/api/v1/cash/entries"), clinic).content("{\"type\":\"INCOME\",\"amountMinor\":5000,\"method\":\"INSTAPAY\",\"category\":\"LAB\"}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.receiptNumber").value(2));
        mvc.perform(scoped(post("/api/v1/cash/entries"), clinic).content("{\"type\":\"EXPENSE\",\"amountMinor\":3000,\"method\":\"CASH\",\"category\":\"SUPPLIES\",\"description\":\"Gloves\"}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.receiptNumber").doesNotExist());
        mvc.perform(scoped(post("/api/v1/cash/entries"), clinic).content("{\"type\":\"EXPENSE\",\"amountMinor\":0,\"method\":\"CASH\",\"category\":\"RENT\"}"))
                .andExpect(status().isBadRequest());
        String wrong = JsonPath.read(mvc.perform(scoped(post("/api/v1/cash/entries"), clinic)
                .content("{\"type\":\"INCOME\",\"amountMinor\":999,\"method\":\"CARD\"}")).andReturn().getResponse().getContentAsString(), "$.data.id");
        mvc.perform(scoped(post("/api/v1/cash/entries/" + wrong + "/void"), clinic).content("{\"reason\":\"\"}")).andExpect(status().isBadRequest());
        mvc.perform(scoped(post("/api/v1/cash/entries/" + wrong + "/void"), clinic).content("{\"reason\":\"Typed by mistake\"}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.voided").value(true));

        mvc.perform(scoped(get("/api/v1/cash/day"), clinic)).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.entries.length()").value(4))
                .andExpect(jsonPath("$.data.summary.incomeMinor").value(25000))
                .andExpect(jsonPath("$.data.summary.expenseMinor").value(3000))
                .andExpect(jsonPath("$.data.summary.netMinor").value(22000))
                .andExpect(jsonPath("$.data.summary.expectedCashMinor").value(17000));
        mvc.perform(scoped(get("/api/v1/cash/entries/" + receiptId + "/receipt"), clinic)).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.clinicName").value("Cash Clinic"));

        mvc.perform(scoped(post("/api/v1/cash/close"), clinic).content("{\"countedCashMinor\":16500,\"note\":\"Short 5\"}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.differenceMinor").value(-500));
        mvc.perform(scoped(post("/api/v1/cash/entries"), clinic).content("{\"type\":\"INCOME\",\"amountMinor\":100,\"method\":\"CASH\"}"))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.error.code").value("CASH_DAY_CLOSED"));
        mvc.perform(scoped(post("/api/v1/cash/entries/" + receiptId + "/void"), clinic).content("{\"reason\":\"late\"}"))
                .andExpect(status().isConflict());

        // Reports: desk income, expenses, appointments.
        String today = LocalDate.now(ZoneId.of("Africa/Cairo")).toString();
        String to = LocalDate.now(ZoneId.of("Africa/Cairo")).plusDays(5).toString();
        mvc.perform(scoped(get("/api/v1/reports/summary").param("from", today).param("to", to), clinic)).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.totals.deskIncomeMinor").value(25000))
                .andExpect(jsonPath("$.data.totals.expenseMinor").value(3000))
                .andExpect(jsonPath("$.data.totals.netMinor").value(22000))
                .andExpect(jsonPath("$.data.totals.appointments").value(1))
                .andExpect(jsonPath("$.data.totals.newPatients").value(1))
                .andExpect(jsonPath("$.data.days.length()").value(6))
                .andExpect(jsonPath("$.data.doctors[0].incomeMinor").value(20000));
        mvc.perform(scoped(get("/api/v1/reports/summary").param("from", to).param("to", today), clinic)).andExpect(status().isBadRequest());
    }

    @Test
    void patientsAndOutsidersCannotUseTheCashDesk() throws Exception {
        String email = uniqueEmail("pt.cash");
        register(email, "PATIENT");
        String patient = login(email).token();
        mvc.perform(authed(get("/api/v1/cash/day"), patient).header("X-Organization-Id", clinic.orgId()).header("X-Clinic-Id", clinic.clinicId()))
                .andExpect(status().isForbidden());
        Tenant other = onboard(uniqueEmail("dr.cash2"), "Other Cash");
        mvc.perform(authed(get("/api/v1/reports/summary"), other.token()).header("X-Organization-Id", clinic.orgId()).header("X-Clinic-Id", clinic.clinicId()))
                .andExpect(status().isForbidden());
    }

    @Test
    void whatsAppConfirmationIsQueuedOnlyWhenTheClinicTurnedItOnAndThePatientAgreed() throws Exception {
        bookAppointment();
        assertThat(whatsappJobs()).isZero(); // clinic switch is off by default

        mvc.perform(scoped(patch("/api/v1/clinics/" + clinic.clinicId() + "/whatsapp"), clinic).content("{\"enabled\":true}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.whatsappReminders").value(true));
        bookAppointmentOn(4);
        assertThat(whatsappJobs()).isEqualTo(1);

        // Patient withdraws consent → nothing more is queued.
        mongoTemplate.updateMulti(new Query(Criteria.where("patientId").is(patientId)), new Update().unset("demographics.whatsappOptIn"), "patient_clinic_links");
        bookAppointmentOn(5);
        assertThat(whatsappJobs()).isEqualTo(1);
    }

    private void bookAppointmentOn(int daysAhead) throws Exception {
        String slug = JsonPath.read(mvc.perform(scoped(get("/api/v1/profiles/clinic"), clinic)).andReturn().getResponse().getContentAsString(), "$.data.slug");
        LocalDate day = LocalDate.now(ZoneId.of("Africa/Cairo")).plusDays(daysAhead);
        String start = JsonPath.read(mvc.perform(get("/api/v1/public/clinics/" + slug + "/doctors/" + doctorId + "/availability")
                .param("from", day.toString()).param("to", day.toString())).andReturn().getResponse().getContentAsString(), "$.data[0].start");
        mvc.perform(scoped(post("/api/v1/appointments"), clinic)
                .content("{\"patientId\":\"" + patientId + "\",\"doctorId\":\"" + doctorId + "\",\"startAt\":\"" + start + "\"}")).andExpect(status().isOk());
    }

    private long whatsappJobs() {
        return mongoTemplate.count(new Query(Criteria.where("type").is("WHATSAPP_MESSAGE").and("clinicId").is(clinic.clinicId())), "background_jobs");
    }
}
