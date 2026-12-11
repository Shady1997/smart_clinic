package com.smartclinic.loyalty;

import com.jayway.jsonpath.JsonPath;
import com.smartclinic.support.IntegrationTestBase;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockMultipartFile;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/** Organization doctors with positions, the points program (earn, use, give back), and the voice assistant. */
class PointsDoctorsAndVoiceIT extends IntegrationTestBase {
    Tenant clinic;
    String doctorId;

    @BeforeEach
    void setUp() throws Exception {
        clinic = onboard(uniqueEmail("dr.points"), "Points Clinic");
        doctorId = JsonPath.read(mvc.perform(authed(get("/api/v1/auth/me"), clinic.token())).andReturn().getResponse().getContentAsString(), "$.data.id");
        String weekly = String.join(",", Arrays.stream(java.time.DayOfWeek.values())
                .map(d -> "{\"day\":\"" + d + "\",\"start\":\"09:00\",\"end\":\"12:00\"}").toList());
        mvc.perform(scoped(put("/api/v1/clinics/" + clinic.clinicId() + "/doctors/" + doctorId + "/schedule"), clinic).content("""
                {"slotMinutes":30,"allowPatientBooking":true,"bookingWindowDays":30,"minNoticeMinutes":60,
                 "consultationFeeMinor":30000,"onlineDiscountPercent":0,"requirePrepayment":false,"weekly":[%s],"timeOff":[]}
                """.formatted(weekly))).andExpect(status().isOk());
    }

    private String firstSlot(int daysAhead) throws Exception {
        String slug = JsonPath.read(mvc.perform(scoped(get("/api/v1/profiles/clinic"), clinic)).andReturn().getResponse().getContentAsString(), "$.data.slug");
        LocalDate day = LocalDate.now(ZoneId.of("Africa/Cairo")).plusDays(daysAhead);
        return JsonPath.read(mvc.perform(get("/api/v1/public/clinics/" + slug + "/doctors/" + doctorId + "/availability")
                .param("from", day.toString()).param("to", day.toString())).andReturn().getResponse().getContentAsString(), "$.data[0].start");
    }

    private int points(String patientId) throws Exception {
        return JsonPath.read(mvc.perform(scoped(get("/api/v1/loyalty/patients/" + patientId), clinic)).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString(), "$.data.points");
    }

    @Test
    void organizationAddsDoctorsWithPositionsThatPatientsSee() throws Exception {
        String org = "/api/v1/organizations/" + clinic.orgId() + "/doctors";
        mvc.perform(scoped(get(org), clinic)).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.doctors[0].userId").value(doctorId));
        mvc.perform(scoped(post(org), clinic).content("{\"email\":\"new.doc." + UUID.randomUUID() + "@example.com\",\"clinicIds\":[\"" + clinic.clinicId() + "\"],\"position\":\"WIZARD\"}"))
                .andExpect(status().isBadRequest());
        mvc.perform(scoped(post(org), clinic).content("{\"email\":\"new.doc." + UUID.randomUUID() + "@example.com\",\"clinicIds\":[\"" + clinic.clinicId() + "\"],\"position\":\"CONSULTANT\"}"))
                .andExpect(status().isOk());
        mvc.perform(scoped(get(org), clinic)).andExpect(jsonPath("$.data.invited[0].position").value("CONSULTANT"));
        // The free trial allows 2 doctors (the owner + the invited one).
        mvc.perform(scoped(post(org), clinic).content("{\"email\":\"third." + UUID.randomUUID() + "@example.com\",\"clinicIds\":[\"" + clinic.clinicId() + "\"],\"position\":\"RESIDENT\"}"))
                .andExpect(status().isPaymentRequired());

        mvc.perform(scoped(put(org + "/" + doctorId + "/position"), clinic).content("{\"position\":\"HEAD_OF_DEPARTMENT\"}")).andExpect(status().isOk());
        mvc.perform(scoped(get("/api/v1/clinics/" + clinic.clinicId() + "/doctors"), clinic))
                .andExpect(jsonPath("$.data[0].position").value("HEAD_OF_DEPARTMENT"));
        String slug = JsonPath.read(mvc.perform(scoped(get("/api/v1/profiles/clinic"), clinic)).andReturn().getResponse().getContentAsString(), "$.data.slug");
        mvc.perform(get("/api/v1/public/clinics/" + slug)).andExpect(jsonPath("$.data.doctors[0].position").value("HEAD_OF_DEPARTMENT"));
    }

    @Test
    void patientsEarnPointsOnVisitsAndPaymentsAndUseThemAtTheDesk() throws Exception {
        mvc.perform(scoped(put("/api/v1/loyalty/program"), clinic).content("""
                {"enabled":true,"pointsPerVisit":20,"amountPerPointMinor":1000,"pointValueMinor":100,"minRedeemPoints":10,
                 "maxDiscountPercent":95,"expiryMonths":12,"onlineRedemption":true}""")).andExpect(status().isBadRequest()); // max 90%
        mvc.perform(scoped(put("/api/v1/loyalty/program"), clinic).content("""
                {"enabled":true,"pointsPerVisit":20,"amountPerPointMinor":1000,"pointValueMinor":100,"minRedeemPoints":10,
                 "maxDiscountPercent":50,"expiryMonths":12,"onlineRedemption":true}""")).andExpect(status().isOk());
        String patientId = JsonPath.read(mvc.perform(scoped(post("/api/v1/patients"), clinic)
                .content("{\"fullName\":\"Points Patient\",\"phone\":\"01001234567\",\"confirmNotDuplicate\":true}"))
                .andReturn().getResponse().getContentAsString(), "$.data.id");
        String apptId = JsonPath.read(mvc.perform(scoped(post("/api/v1/appointments"), clinic)
                .content("{\"patientId\":\"" + patientId + "\",\"doctorId\":\"" + doctorId + "\",\"startAt\":\"" + firstSlot(2) + "\"}"))
                .andReturn().getResponse().getContentAsString(), "$.data.id");
        mvc.perform(scoped(post("/api/v1/appointments/" + apptId + "/start-visit"), clinic)).andExpect(status().isOk());
        assertThat(points(patientId)).isEqualTo(20);

        // Pays 300 using 20 points (20 EGP off): receives 280, earns 28 points.
        String entry = mvc.perform(scoped(post("/api/v1/cash/entries"), clinic).content("""
                {"type":"INCOME","amountMinor":30000,"method":"CASH","category":"CONSULTATION","appointmentId":"%s","redeemPoints":20}""".formatted(apptId)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.amountMinor").value(28000))
                .andExpect(jsonPath("$.data.pointsDiscountMinor").value(2000))
                .andReturn().getResponse().getContentAsString();
        assertThat(points(patientId)).isEqualTo(28);
        mvc.perform(scoped(post("/api/v1/cash/entries"), clinic).content("""
                {"type":"INCOME","amountMinor":10000,"method":"CASH","patientId":"%s","redeemPoints":500}""".formatted(patientId)))
                .andExpect(status().isBadRequest()); // not enough points

        // Voiding the receipt undoes both.
        mvc.perform(scoped(post("/api/v1/cash/entries/" + JsonPath.read(entry, "$.data.id") + "/void"), clinic).content("{\"reason\":\"wrong patient\"}"))
                .andExpect(status().isOk());
        assertThat(points(patientId)).isEqualTo(20);
        mvc.perform(scoped(post("/api/v1/loyalty/patients/" + patientId + "/adjust"), clinic).content("{\"points\":5,\"note\":\"Welcome gift\"}"))
                .andExpect(status().isOk());
        assertThat(points(patientId)).isEqualTo(25);
    }

    @Test
    void patientsUsePointsWhenBookingOnlineAndGetThemBackWhenCancelling() throws Exception {
        mvc.perform(scoped(put("/api/v1/loyalty/program"), clinic).content("""
                {"enabled":true,"pointsPerVisit":10,"amountPerPointMinor":0,"pointValueMinor":100,"minRedeemPoints":10,
                 "maxDiscountPercent":50,"expiryMonths":0,"onlineRedemption":true}""")).andExpect(status().isOk());
        String email = uniqueEmail("pt.points");
        register(email, "PATIENT");
        String pt = login(email).token();
        mvc.perform(authed(put("/api/v1/me/patient-profile"), pt).content("{\"fullName\":\"Online Points\"}")).andExpect(status().isOk());
        String code = JsonPath.read(mvc.perform(authed(post("/api/v1/me/patient-profile/share-code"), pt)).andReturn().getResponse().getContentAsString(), "$.data.code");
        String patientId = JsonPath.read(mvc.perform(scoped(post("/api/v1/patients/connect"), clinic).content("{\"code\":\"" + code + "\"}"))
                .andReturn().getResponse().getContentAsString(), "$.data.id");
        mvc.perform(scoped(post("/api/v1/loyalty/patients/" + patientId + "/adjust"), clinic).content("{\"points\":100,\"note\":\"Gift\"}")).andExpect(status().isOk());

        String booked = mvc.perform(authed(post("/api/v1/me/appointments"), pt).header("Idempotency-Key", UUID.randomUUID().toString())
                        .content("{\"clinicId\":\"" + clinic.clinicId() + "\",\"doctorId\":\"" + doctorId + "\",\"startAt\":\"" + firstSlot(3) + "\",\"redeemPoints\":100}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.appointment.priceMinor").value(20000))
                .andExpect(jsonPath("$.data.appointment.pointsRedeemed").value(100))
                .andReturn().getResponse().getContentAsString();
        mvc.perform(authed(get("/api/v1/me/loyalty"), pt)).andExpect(jsonPath("$.data[0].points").value(0));
        mvc.perform(authed(post("/api/v1/me/appointments/" + JsonPath.read(booked, "$.data.appointment.id") + "/cancel"), pt)).andExpect(status().isOk());
        mvc.perform(authed(get("/api/v1/me/loyalty"), pt)).andExpect(jsonPath("$.data[0].points").value(100));
    }

    @Test
    void voiceAssistantUnderstandsTextAndSaysWhenSpeechIsNotSetUp() throws Exception {
        String r = mvc.perform(scoped(post("/api/v1/voice/interpret"), clinic)
                        .content("{\"text\":\"من السبت للخميس من 5 لـ 10 بالليل والجمعة إجازة، مدة الكشف 20 دقيقة\"}"))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        assertThat((List<String>) JsonPath.read(r, "$.data.commands[*].kind")).containsExactly("SET_HOURS", "DAYS_OFF", "SLOT_MINUTES");
        mvc.perform(scoped(get("/api/v1/voice/status"), clinic)).andExpect(jsonPath("$.data.speechToText").value(false));
        mvc.perform(multipart("/api/v1/voice/transcribe").file(new MockMultipartFile("audio", "a.webm", "audio/webm", new byte[]{1, 2, 3}))
                        .header("Authorization", "Bearer " + clinic.token()).header("X-Organization-Id", clinic.orgId()).header("X-Clinic-Id", clinic.clinicId()))
                .andExpect(status().isServiceUnavailable()).andExpect(jsonPath("$.error.code").value("VOICE_UNAVAILABLE"));
    }
}
