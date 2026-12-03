package com.smartclinic.notifications;

import com.jayway.jsonpath.JsonPath;
import com.smartclinic.appointments.service.AppointmentReminderJob;
import com.smartclinic.jobs.BackgroundJob;
import com.smartclinic.notifications.email.EmailMessage;
import com.smartclinic.notifications.email.EmailTransport;
import com.smartclinic.support.IntegrationTestBase;
import com.smartclinic.tenancy.domain.ClinicMembership;
import com.smartclinic.tenancy.repo.ClinicMembershipRepository;
import com.smartclinic.tenancy.repo.PlatformUserLookup;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;

import java.time.*;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Predicate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Epic 14: in-app notifications, queued emails, preferences, reminders and privacy of staff emails. */
class NotificationsIT extends IntegrationTestBase {
    static final List<EmailMessage> OUTBOX = new CopyOnWriteArrayList<>();
    static final ZoneId CAIRO = ZoneId.of("Africa/Cairo");

    @TestConfiguration
    static class CaptureMail {
        @Bean
        @Primary
        EmailTransport capture() { return OUTBOX::add; }
    }

    @Autowired PlatformUserLookup userLookup;
    @Autowired ClinicMembershipRepository clinicMembers;
    @Autowired AppointmentReminderJob reminderJob;
    @Autowired MongoTemplate mongo;

    Tenant clinic;
    String doctorId;
    String patientEmail;
    String patientToken;
    String patientId;
    LocalDate day;

    static final String SCHEDULE = """
            {"slotMinutes":30,"allowPatientBooking":true,"bookingWindowDays":30,"minNoticeMinutes":0,"weekly":[%s],"timeOff":[]}"""
            .formatted(String.join(",", java.util.Arrays.stream(DayOfWeek.values())
                    .map(d -> "{\"day\":\"" + d + "\",\"start\":\"09:00\",\"end\":\"12:00\"}").toList()));

    @BeforeEach
    void setUp() throws Exception {
        String doctorEmail = uniqueEmail("dr.notify");
        clinic = onboard(doctorEmail, "Notify Clinic");
        doctorId = userLookup.idForEmail(doctorEmail);
        mvc.perform(scoped(put("/api/v1/clinics/" + clinic.clinicId() + "/doctors/" + doctorId + "/schedule"), clinic).content(SCHEDULE))
                .andExpect(status().isOk());

        patientEmail = uniqueEmail("pt.notify");
        register(patientEmail, "PATIENT");
        patientToken = login(patientEmail).token();
        mvc.perform(authed(put("/api/v1/me/patient-profile"), patientToken).content("{\"fullName\":\"Portal Patient\"}")).andExpect(status().isOk());
        String code = JsonPath.read(mvc.perform(authed(post("/api/v1/me/patient-profile/share-code"), patientToken))
                .andReturn().getResponse().getContentAsString(), "$.data.code");
        patientId = JsonPath.read(mvc.perform(scoped(post("/api/v1/patients/connect"), clinic).content("{\"code\":\"" + code + "\"}"))
                .andReturn().getResponse().getContentAsString(), "$.data.id");
        day = LocalDate.now(CAIRO).plusDays(3);
    }

    private Instant at(String hhmm) { return ZonedDateTime.of(day, LocalTime.parse(hhmm), CAIRO).toInstant(); }

    private List<String> types(String token) throws Exception {
        return JsonPath.read(mvc.perform(authed(get("/api/v1/notifications"), token)).andReturn().getResponse().getContentAsString(), "$.data.items[*].type");
    }

    private EmailMessage awaitEmail(Predicate<EmailMessage> p) throws InterruptedException {
        for (int i = 0; i < 30; i++) {
            var m = OUTBOX.stream().filter(p).findFirst();
            if (m.isPresent()) return m.get();
            Thread.sleep(500);
        }
        return null;
    }

    @Test
    void staffBookingNotifiesPatientInAppAndByEmailAndSchedulesReminder() throws Exception {
        assertThat(types(patientToken)).contains("CLINIC_CONNECTED");
        mvc.perform(authed(post("/api/v1/notifications/read-all"), patientToken)).andExpect(status().isOk());

        String apptId = JsonPath.read(mvc.perform(scoped(post("/api/v1/appointments"), clinic).content(
                        "{\"patientId\":\"" + patientId + "\",\"doctorId\":\"" + doctorId + "\",\"startAt\":\"" + at("09:00") + "\"}"))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString(), "$.data.id");

        mvc.perform(authed(get("/api/v1/notifications/unread-count"), patientToken)).andExpect(jsonPath("$.data.count").value(1));
        assertThat(types(patientToken)).first().isEqualTo("APPOINTMENT_CONFIRMED");

        // Default language for this test account is Arabic.
        EmailMessage mail = awaitEmail(m -> m.to().equals(patientEmail.toLowerCase()) && m.subject().startsWith("تأكيد الموعد"));
        assertThat(mail).isNotNull();
        assertThat(mail.html()).contains("dir=\"rtl\"");

        var reminder = mongo.findOne(new Query(Criteria.where("type").is(AppointmentReminderJob.TYPE)
                .and("payload.appointmentId").is(apptId)), BackgroundJob.class);
        assertThat(reminder).isNotNull();
        assertThat(reminder.getRunAt()).isEqualTo(at("09:00").minus(Duration.ofHours(24)));
    }

    @Test
    void onlineBookingNotifiesDoctorWithoutPatientDetailsInEmail() throws Exception {
        mvc.perform(authed(post("/api/v1/me/appointments"), patientToken).content(
                        "{\"clinicId\":\"" + clinic.clinicId() + "\",\"doctorId\":\"" + doctorId + "\",\"startAt\":\"" + at("10:00") + "\"}"))
                .andExpect(status().isOk());

        String list = mvc.perform(authed(get("/api/v1/notifications"), clinic.token())).andReturn().getResponse().getContentAsString();
        assertThat((String) JsonPath.read(list, "$.data.items[0].type")).isEqualTo("ONLINE_BOOKING_RECEIVED");
        assertThat((String) JsonPath.read(list, "$.data.items[0].params.patient")).isEqualTo("Portal Patient");
        assertThat((String) JsonPath.read(list, "$.data.items[0].clinicId")).isEqualTo(clinic.clinicId());

        String doctorEmail = mongo.findById(doctorId, com.smartclinic.identity.domain.PlatformUser.class).getEmail();
        EmailMessage mail = awaitEmail(m -> m.to().equals(doctorEmail));
        assertThat(mail).isNotNull();
        assertThat(mail.text()).doesNotContain("Portal Patient");
        assertThat(mail.html()).doesNotContain("Portal Patient");
    }

    @Test
    void preferencesStopEmailsButNotInAppNotifications() throws Exception {
        mvc.perform(authed(put("/api/v1/notifications/preferences"), patientToken).content("{\"emailCategories\":[]}"))
                .andExpect(status().isOk());
        String id = JsonPath.read(mvc.perform(scoped(post("/api/v1/appointments"), clinic).content(
                        "{\"patientId\":\"" + patientId + "\",\"doctorId\":\"" + doctorId + "\",\"startAt\":\"" + at("11:00") + "\"}"))
                .andReturn().getResponse().getContentAsString(), "$.data.id");
        mvc.perform(scoped(post("/api/v1/appointments/" + id + "/cancel"), clinic).content("{}")).andExpect(status().isOk());

        String list = mvc.perform(authed(get("/api/v1/notifications"), patientToken)).andReturn().getResponse().getContentAsString();
        assertThat((String) JsonPath.read(list, "$.data.items[0].type")).isEqualTo("APPOINTMENT_CANCELLED");
        assertThat((String) JsonPath.read(list, "$.data.items[0].emailStatus")).isEqualTo("NOT_SENT");
    }

    @Test
    void reminderJobSendsOnceAndSkipsMovedAppointments() throws Exception {
        String id = JsonPath.read(mvc.perform(scoped(post("/api/v1/appointments"), clinic).content(
                        "{\"patientId\":\"" + patientId + "\",\"doctorId\":\"" + doctorId + "\",\"startAt\":\"" + at("09:30") + "\"}"))
                .andReturn().getResponse().getContentAsString(), "$.data.id");

        var stale = new BackgroundJob();
        stale.setClinicId(clinic.clinicId());
        stale.setPayload(Map.of("appointmentId", id, "startEpoch", String.valueOf(at("09:00").getEpochSecond())));
        reminderJob.handle(stale);
        assertThat(types(patientToken)).doesNotContain("APPOINTMENT_REMINDER");

        var current = new BackgroundJob();
        current.setClinicId(clinic.clinicId());
        current.setPayload(Map.of("appointmentId", id, "startEpoch", String.valueOf(at("09:30").getEpochSecond())));
        reminderJob.handle(current);
        assertThat(types(patientToken)).first().isEqualTo("APPOINTMENT_REMINDER");
    }

    @Test
    void examResultNotifiesOrderingDoctorAndNotificationsArePrivate() throws Exception {
        String visitId = JsonPath.read(mvc.perform(scoped(post("/api/v1/patients/" + patientId + "/visits"), clinic)
                .content("{\"visitType\":\"NEW_PROBLEM\"}")).andReturn().getResponse().getContentAsString(), "$.data.id");
        String orderId = JsonPath.read(mvc.perform(scoped(post("/api/v1/visits/" + visitId + "/orders"), clinic)
                .content("{\"category\":\"LABORATORY\",\"testName\":\"CBC\"}")).andReturn().getResponse().getContentAsString(), "$.data.id");

        String email2 = uniqueEmail("dr.second");
        register(email2, "DOCTOR");
        var cm = new ClinicMembership();
        cm.setOrganizationId(clinic.orgId());
        cm.setClinicId(clinic.clinicId());
        cm.setUserId(userLookup.idForEmail(email2));
        cm.setRoles(Set.of("DOCTOR"));
        cm.setJoinedAt(Instant.now());
        clinicMembers.save(cm);
        Tenant doctor2 = new Tenant(login(email2).token(), clinic.orgId(), clinic.clinicId());

        mvc.perform(scoped(post("/api/v1/orders/" + orderId + "/result"), doctor2).content("{\"resultSummary\":\"Normal\",\"abnormal\":false}"))
                .andExpect(status().isOk());
        String list = mvc.perform(authed(get("/api/v1/notifications"), clinic.token())).andReturn().getResponse().getContentAsString();
        assertThat((String) JsonPath.read(list, "$.data.items[0].type")).isEqualTo("EXAM_RESULT_RECORDED");
        String notificationId = JsonPath.read(list, "$.data.items[0].id");

        // Someone else can't read or mark the doctor's notification.
        mvc.perform(authed(post("/api/v1/notifications/" + notificationId + "/read"), doctor2.token())).andExpect(status().isNotFound());
        mvc.perform(authed(post("/api/v1/notifications/" + notificationId + "/read"), clinic.token()))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.readAt").exists());
    }
}
