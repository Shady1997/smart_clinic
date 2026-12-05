package com.smartclinic.directory;

import com.jayway.jsonpath.JsonPath;
import com.smartclinic.support.IntegrationTestBase;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Patients find clinics by city/specialty, see the online discount, and book (connecting with consent). */
class DirectoryIT extends IntegrationTestBase {
    @Autowired MongoTemplate mongoTemplate;

    String city;          // unique per test run: other tests share the database
    Tenant cairo;
    String cairoClinic;
    String doctorId;
    String patient;

    static String schedule(long fee, int discount, boolean prepay) {
        String weekly = String.join(",", Arrays.stream(DayOfWeek.values())
                .map(d -> "{\"day\":\"" + d + "\",\"start\":\"09:00\",\"end\":\"12:00\"}").toList());
        return """
                {"slotMinutes":30,"allowPatientBooking":true,"bookingWindowDays":30,"minNoticeMinutes":60,
                 "consultationFeeMinor":%d,"onlineDiscountPercent":%d,"requirePrepayment":%s,"weekly":[%s],"timeOff":[]}
                """.formatted(fee, discount, prepay, weekly);
    }

    private String addClinic(Tenant t, String name, String clinicCity, String specialty, boolean listed) throws Exception {
        return JsonPath.read(mvc.perform(scoped(post("/api/v1/organizations/" + t.orgId() + "/clinics"), t).content("""
                        {"name":"%s","city":"%s","area":"Nasr City","specialtyCode":"%s","listedInDirectory":%s}
                        """.formatted(name, clinicCity, specialty, listed)))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString(), "$.data.id");
    }

    @BeforeEach
    void setUp() throws Exception {
        city = "Cairo" + UUID.randomUUID().toString().substring(0, 6);
        String email = uniqueEmail("dr.dir");
        cairo = onboard(email, "Directory First");
        doctorId = JsonPath.read(mvc.perform(authed(get("/api/v1/auth/me"), cairo.token())).andReturn().getResponse().getContentAsString(), "$.data.id");
        cairoClinic = addClinic(cairo, "Heart Clinic " + city, city, "CARDIOLOGY", true);
        Tenant there = new Tenant(cairo.token(), cairo.orgId(), cairoClinic);
        mvc.perform(scoped(put("/api/v1/clinics/" + cairoClinic + "/doctors/" + doctorId + "/schedule"), there)
                .content(schedule(30000, 10, false))).andExpect(status().isOk());
        addClinic(cairo, "Hidden Clinic " + city, city, "CARDIOLOGY", false);           // not listed
        Tenant other = onboard(uniqueEmail("dr.dir2"), "Directory Second");                 // another practice in the same city
        addClinic(other, "Skin Clinic " + city, city, "DERMATOLOGY", true);            // listed, no online booking yet

        patient = login(registerPatient()).token();
    }

    private String registerPatient() throws Exception {
        String email = uniqueEmail("pt.dir");
        register(email, "PATIENT");
        String token = login(email).token();
        mvc.perform(authed(put("/api/v1/me/patient-profile"), token).content("{\"fullName\":\"Directory Patient\",\"phone\":\"+201001119999\"}"))
                .andExpect(status().isOk());
        return email;
    }

    @Test
    void searchFiltersByCityAndSpecialtyAndShowsTheOnlineDiscount() throws Exception {
        String res = mvc.perform(authed(get("/api/v1/directory/clinics").param("city", city.toLowerCase()), patient))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        List<String> names = JsonPath.read(res, "$.data.items[*].name");
        assertThat(names).containsExactly("Heart Clinic " + city, "Skin Clinic " + city);   // bookable first; hidden one absent
        assertThat((Integer) JsonPath.read(res, "$.data.items[0].bestOnlineDiscountPercent")).isEqualTo(10);
        assertThat(((Number) JsonPath.read(res, "$.data.items[0].lowestFeeMinor")).longValue()).isEqualTo(30000);
        assertThat(((Number) JsonPath.read(res, "$.data.items[0].lowestOnlinePriceMinor")).longValue()).isEqualTo(27000);
        assertThat((Integer) JsonPath.read(res, "$.data.items[1].bookableDoctors")).isZero();

        String bySpecialty = mvc.perform(authed(get("/api/v1/directory/clinics").param("city", city).param("specialty", "DERMATOLOGY"), patient))
                .andReturn().getResponse().getContentAsString();
        assertThat((List<String>) JsonPath.read(bySpecialty, "$.data.items[*].name")).containsExactly("Skin Clinic " + city);

        String bookable = mvc.perform(authed(get("/api/v1/directory/clinics").param("city", city).param("bookableOnly", "true"), patient))
                .andReturn().getResponse().getContentAsString();
        assertThat((List<String>) JsonPath.read(bookable, "$.data.items[*].name")).containsExactly("Heart Clinic " + city);

        String cities = mvc.perform(authed(get("/api/v1/directory/cities"), patient)).andReturn().getResponse().getContentAsString();
        assertThat((List<String>) JsonPath.read(cities, "$.data")).contains(city);
    }

    @Test
    void bookingConnectsThePatientWithConsentAndKeepsTheDiscountedPrice() throws Exception {
        LocalDate day = LocalDate.now(ZoneId.of("Africa/Cairo")).plusDays(3);
        String slots = mvc.perform(authed(get("/api/v1/directory/clinics/" + cairoClinic + "/doctors/" + doctorId + "/availability")
                        .param("from", day.toString()).param("to", day.toString()), patient))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        String start = JsonPath.read(slots, "$.data[0].start");

        // Consent is required the first time.
        mvc.perform(authed(post("/api/v1/directory/clinics/" + cairoClinic + "/appointments"), patient)
                        .content("{\"doctorId\":\"" + doctorId + "\",\"startAt\":\"" + start + "\",\"consentToShareProfile\":false}"))
                .andExpect(status().isBadRequest());

        mvc.perform(authed(post("/api/v1/directory/clinics/" + cairoClinic + "/appointments"), patient)
                        .content("{\"doctorId\":\"" + doctorId + "\",\"startAt\":\"" + start + "\",\"reason\":\"Check-up\",\"consentToShareProfile\":true}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.appointment.status").value("BOOKED"))
                .andExpect(jsonPath("$.data.appointment.feeMinor").value(30000))
                .andExpect(jsonPath("$.data.appointment.onlineDiscountPercent").value(10))
                .andExpect(jsonPath("$.data.appointment.priceMinor").value(27000));

        // The clinic now appears among the patient's clinics, and the clinic sees the appointment.
        String conns = mvc.perform(authed(get("/api/v1/me/clinic-connections"), patient)).andReturn().getResponse().getContentAsString();
        assertThat((List<String>) JsonPath.read(conns, "$.data[*].clinicId")).contains(cairoClinic);
        String detail = mvc.perform(authed(get("/api/v1/directory/clinics/" + cairoClinic), patient)).andReturn().getResponse().getContentAsString();
        assertThat((Boolean) JsonPath.read(detail, "$.data.clinic.connected")).isTrue();
    }

    @Test
    void prepaidOnlineBookingChargesTheDiscountedPrice() throws Exception {
        Tenant there = new Tenant(cairo.token(), cairo.orgId(), cairoClinic);
        mvc.perform(scoped(put("/api/v1/clinics/" + cairoClinic + "/doctors/" + doctorId + "/schedule"), there)
                .content(schedule(40000, 25, true))).andExpect(status().isOk());
        LocalDate day = LocalDate.now(ZoneId.of("Africa/Cairo")).plusDays(4);
        String start = JsonPath.read(mvc.perform(authed(get("/api/v1/directory/clinics/" + cairoClinic + "/doctors/" + doctorId + "/availability")
                .param("from", day.toString()).param("to", day.toString()), patient)).andReturn().getResponse().getContentAsString(), "$.data[0].start");
        String booked = mvc.perform(authed(post("/api/v1/directory/clinics/" + cairoClinic + "/appointments"), patient)
                        .content("{\"doctorId\":\"" + doctorId + "\",\"startAt\":\"" + start + "\",\"consentToShareProfile\":true}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.appointment.status").value("PENDING_PAYMENT"))
                .andReturn().getResponse().getContentAsString();
        String paymentId = JsonPath.read(booked, "$.data.paymentId");
        mvc.perform(authed(get("/api/v1/me/payments/" + paymentId), patient))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.amountMinor").value(30000));   // 400.00 − 25 %
    }

    @Test
    void discountAboveFiftyPercentIsRefusedAndSuspendedOrganizationsDisappear() throws Exception {
        Tenant there = new Tenant(cairo.token(), cairo.orgId(), cairoClinic);
        mvc.perform(scoped(put("/api/v1/clinics/" + cairoClinic + "/doctors/" + doctorId + "/schedule"), there)
                        .content(schedule(30000, 60, false)))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.error.code").value("SCHEDULE_INVALID"));

        mongoTemplate.updateFirst(new Query(Criteria.where("_id").is(cairo.orgId())), new Update().set("status", "SUSPENDED"), "organizations");
        // The suspended practice's clinic disappears; the other practice in the same city is unaffected.
        String res = mvc.perform(authed(get("/api/v1/directory/clinics").param("city", city), patient))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        assertThat((List<String>) JsonPath.read(res, "$.data.items[*].name")).containsExactly("Skin Clinic " + city);
        mvc.perform(authed(get("/api/v1/directory/clinics/" + cairoClinic), patient)).andExpect(status().isNotFound());
    }
}
