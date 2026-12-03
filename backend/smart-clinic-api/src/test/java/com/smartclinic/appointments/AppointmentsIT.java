package com.smartclinic.appointments;

import com.jayway.jsonpath.JsonPath;
import com.smartclinic.support.IntegrationTestBase;
import com.smartclinic.tenancy.domain.ClinicMembership;
import com.smartclinic.tenancy.repo.ClinicMembershipRepository;
import com.smartclinic.tenancy.repo.PlatformUserLookup;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.time.*;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Epic 11: schedules, availability, booking, double-booking prevention, lifecycle and patient-portal booking. */
class AppointmentsIT extends IntegrationTestBase {
    static final ZoneId CAIRO = ZoneId.of("Africa/Cairo");

    @Autowired ClinicMembershipRepository clinicMembers;
    @Autowired PlatformUserLookup userLookup;

    Tenant clinic;
    String doctorEmail;
    String doctorId;
    String patientA;
    String patientB;
    LocalDate day;

    /** Every day 09:00–12:00 in 30-minute slots, so the test works on any weekday. */
    static final String SCHEDULE = """
            {"slotMinutes":30,"allowPatientBooking":true,"bookingWindowDays":30,"minNoticeMinutes":60,
             "weekly":[%s],"timeOff":[]}""".formatted(String.join(",",
            java.util.Arrays.stream(DayOfWeek.values()).map(d -> "{\"day\":\"" + d + "\",\"start\":\"09:00\",\"end\":\"12:00\"}").toList()));

    @BeforeEach
    void setUp() throws Exception {
        doctorEmail = uniqueEmail("dr.appt");
        clinic = onboard(doctorEmail, "Appointments Clinic");
        doctorId = userLookup.idForEmail(doctorEmail);
        patientA = createPatient(clinic, "Mona Ali");
        patientB = createPatient(clinic, "Karim Samy");
        day = LocalDate.now(CAIRO).plusDays(3);
        mvc.perform(scoped(put("/api/v1/clinics/" + clinic.clinicId() + "/doctors/" + doctorId + "/schedule"), clinic).content(SCHEDULE))
                .andExpect(status().isOk());
    }

    private String createPatient(Tenant t, String name) throws Exception {
        return JsonPath.read(mvc.perform(scoped(post("/api/v1/patients"), t).content("{\"fullName\":\"" + name + "\"}"))
                .andReturn().getResponse().getContentAsString(), "$.data.id");
    }

    private Instant at(String hhmm) {
        return ZonedDateTime.of(day, LocalTime.parse(hhmm), CAIRO).toInstant();
    }

    private String book(Tenant t, String patientId, Instant start, int expectedStatus) throws Exception {
        var r = mvc.perform(scoped(post("/api/v1/appointments"), t).content(
                "{\"patientId\":\"" + patientId + "\",\"doctorId\":\"" + doctorId + "\",\"startAt\":\"" + start + "\",\"reason\":\"Check-up\"}"))
                .andExpect(status().is(expectedStatus)).andReturn().getResponse().getContentAsString();
        return expectedStatus == 200 ? JsonPath.read(r, "$.data.id") : r;
    }

    @Test
    void availabilityAndNoDoubleBooking() throws Exception {
        String avail = mvc.perform(scoped(get("/api/v1/clinics/" + clinic.clinicId() + "/doctors/" + doctorId + "/availability")
                        .param("from", day.toString()).param("to", day.toString()), clinic))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        assertThat((List<?>) JsonPath.read(avail, "$.data")).hasSize(6); // 09:00 … 11:30

        book(clinic, patientA, at("09:30"), 200);
        String conflict = book(clinic, patientB, at("09:30"), 409);
        assertThat(conflict).contains("SLOT_TAKEN");
        book(clinic, patientB, at("09:40"), 400);  // not on the slot grid
        book(clinic, patientB, at("12:00"), 400);  // outside working hours

        String after = mvc.perform(scoped(get("/api/v1/clinics/" + clinic.clinicId() + "/doctors/" + doctorId + "/availability")
                        .param("from", day.toString()).param("to", day.toString()), clinic))
                .andReturn().getResponse().getContentAsString();
        assertThat((List<?>) JsonPath.read(after, "$.data")).hasSize(5);
    }

    @Test
    void concurrentBookingsOfOneSlotOnlyOneWins() throws Exception {
        String p3 = createPatient(clinic, "Racer Three");
        String p4 = createPatient(clinic, "Racer Four");
        AtomicInteger ok = new AtomicInteger();
        AtomicInteger taken = new AtomicInteger();
        List<CompletableFuture<Void>> runs = java.util.stream.Stream.of(patientA, patientB, p3, p4).map(p -> CompletableFuture.runAsync(() -> {
            try {
                int code = mvc.perform(scoped(post("/api/v1/appointments"), clinic).content(
                        "{\"patientId\":\"" + p + "\",\"doctorId\":\"" + doctorId + "\",\"startAt\":\"" + at("10:00") + "\"}"))
                        .andReturn().getResponse().getStatus();
                if (code == 200) ok.incrementAndGet();
                if (code == 409) taken.incrementAndGet();
            } catch (Exception e) {
                throw new RuntimeException(e);
            }
        })).toList();
        CompletableFuture.allOf(runs.toArray(new CompletableFuture[0])).join();
        assertThat(ok.get()).isEqualTo(1);
        assertThat(taken.get()).isEqualTo(3);
    }

    @Test
    void cancelFreesSlotAndCheckInStartsVisit() throws Exception {
        String id = book(clinic, patientA, at("10:30"), 200);
        mvc.perform(scoped(post("/api/v1/appointments/" + id + "/cancel"), clinic).content("{\"reason\":\"Patient travelling\"}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.status").value("CANCELLED"));
        String id2 = book(clinic, patientB, at("10:30"), 200);  // slot is free again

        mvc.perform(scoped(post("/api/v1/appointments/" + id2 + "/no-show"), clinic)).andExpect(status().isConflict()); // not yet
        mvc.perform(scoped(post("/api/v1/appointments/" + id2 + "/check-in"), clinic))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.status").value("CHECKED_IN"));
        String started = mvc.perform(scoped(post("/api/v1/appointments/" + id2 + "/start-visit"), clinic))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.appointment.status").value("COMPLETED"))
                .andReturn().getResponse().getContentAsString();
        String visitId = JsonPath.read(started, "$.data.visitId");
        mvc.perform(scoped(get("/api/v1/visits/" + visitId), clinic))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.patientId").value(patientB))
                .andExpect(jsonPath("$.data.content.chiefComplaint").value("Check-up"));

        String agenda = mvc.perform(scoped(get("/api/v1/appointments").param("from", day.toString()).param("to", day.toString()), clinic))
                .andReturn().getResponse().getContentAsString();
        assertThat((List<String>) JsonPath.read(agenda, "$.data[*].status")).contains("CANCELLED", "COMPLETED");
    }

    @Test
    void doctorCannotBeDoubleBookedAcrossClinics() throws Exception {
        book(clinic, patientA, at("11:00"), 200);

        // The same doctor also works at a clinic of another organization.
        Tenant other = onboard(uniqueEmail("dr.owner2"), "Second Clinic");
        var cm = new ClinicMembership();
        cm.setOrganizationId(other.orgId());
        cm.setClinicId(other.clinicId());
        cm.setUserId(doctorId);
        cm.setRoles(Set.of("DOCTOR"));
        cm.setJoinedAt(Instant.now());
        clinicMembers.save(cm);
        Tenant doctorAtOther = new Tenant(clinic.token(), other.orgId(), other.clinicId());
        mvc.perform(scoped(put("/api/v1/clinics/" + other.clinicId() + "/doctors/" + doctorId + "/schedule"), doctorAtOther).content(SCHEDULE))
                .andExpect(status().isOk());

        String patientThere = createPatient(other, "Elsewhere Patient");
        mvc.perform(scoped(post("/api/v1/appointments"), other).content(
                        "{\"patientId\":\"" + patientThere + "\",\"doctorId\":\"" + doctorId + "\",\"startAt\":\"" + at("11:00") + "\"}"))
                .andExpect(status().is4xxClientError());   // 400 (not offered) or 409 (taken) — never double-booked

        String availThere = mvc.perform(scoped(get("/api/v1/clinics/" + other.clinicId() + "/doctors/" + doctorId + "/availability")
                        .param("from", day.toString()).param("to", day.toString()), other))
                .andReturn().getResponse().getContentAsString();
        List<String> starts = JsonPath.read(availThere, "$.data[*].start");
        assertThat(starts).doesNotContain(at("11:00").toString());
    }

    @Test
    void patientBooksFromPortalWithShareCode() throws Exception {
        String email = uniqueEmail("portal.patient");
        register(email, "PATIENT");
        String pt = login(email).token();
        mvc.perform(authed(put("/api/v1/me/patient-profile"), pt).content("{\"fullName\":\"Portal Patient\",\"phone\":\"+201001234999\"}"))
                .andExpect(status().isOk());

        // Not connected yet → can't see the clinic's doctors.
        mvc.perform(authed(get("/api/v1/me/clinics/" + clinic.clinicId() + "/doctors"), pt)).andExpect(status().isNotFound());

        String code = JsonPath.read(mvc.perform(authed(post("/api/v1/me/patient-profile/share-code"), pt))
                .andReturn().getResponse().getContentAsString(), "$.data.code");
        mvc.perform(scoped(post("/api/v1/patients/connect"), clinic).content("{\"code\":\"" + code + "\"}")).andExpect(status().isOk());

        String docs = mvc.perform(authed(get("/api/v1/me/clinics/" + clinic.clinicId() + "/doctors"), pt))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        assertThat((List<String>) JsonPath.read(docs, "$.data[*].userId")).contains(doctorId);

        String id = JsonPath.read(mvc.perform(authed(post("/api/v1/me/appointments"), pt).content(
                        "{\"clinicId\":\"" + clinic.clinicId() + "\",\"doctorId\":\"" + doctorId + "\",\"startAt\":\"" + at("09:00") + "\",\"reason\":\"Headache\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.appointment.source").value("PATIENT_PORTAL"))
                .andExpect(jsonPath("$.data.appointment.patientName").value("Portal Patient"))
                .andExpect(jsonPath("$.data.appointment.status").value("BOOKED"))   // no prepayment configured
                .andReturn().getResponse().getContentAsString(), "$.data.appointment.id");

        mvc.perform(authed(get("/api/v1/me/appointments"), pt)).andExpect(jsonPath("$.data[0].id").value(id));
        mvc.perform(authed(post("/api/v1/me/appointments/" + id + "/cancel"), pt))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.status").value("CANCELLED"));

        // Another patient can't cancel someone else's appointment.
        String other = uniqueEmail("portal.other");
        register(other, "PATIENT");
        String ot = login(other).token();
        mvc.perform(authed(put("/api/v1/me/patient-profile"), ot).content("{\"fullName\":\"Other\"}")).andExpect(status().isOk());
        mvc.perform(authed(post("/api/v1/me/appointments/" + id + "/cancel"), ot)).andExpect(status().isNotFound());
    }

    @Test
    void onlyTheDoctorOrAManagerCanChangeASchedule() throws Exception {
        String email = uniqueEmail("reception.appt");
        register(email, "DOCTOR");
        var cm = new ClinicMembership();
        cm.setOrganizationId(clinic.orgId());
        cm.setClinicId(clinic.clinicId());
        cm.setUserId(userLookup.idForEmail(email));
        cm.setRoles(Set.of("RECEPTIONIST"));
        cm.setJoinedAt(Instant.now());
        clinicMembers.save(cm);
        Tenant reception = new Tenant(login(email).token(), clinic.orgId(), clinic.clinicId());

        mvc.perform(scoped(put("/api/v1/clinics/" + clinic.clinicId() + "/doctors/" + doctorId + "/schedule"), reception).content(SCHEDULE))
                .andExpect(status().isForbidden());
        // …but reception can book.
        book(reception, patientA, at("11:30"), 200);
        // Overlapping blocks are rejected.
        mvc.perform(scoped(put("/api/v1/clinics/" + clinic.clinicId() + "/doctors/" + doctorId + "/schedule"), clinic).content("""
                {"slotMinutes":30,"bookingWindowDays":30,"minNoticeMinutes":60,"allowPatientBooking":true,
                 "weekly":[{"day":"MONDAY","start":"09:00","end":"12:00"},{"day":"MONDAY","start":"11:00","end":"13:00"}]}
                """)).andExpect(status().isBadRequest());
    }
}
