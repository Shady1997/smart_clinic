package com.smartclinic.payments;

import com.jayway.jsonpath.JsonPath;
import com.smartclinic.payments.service.PaymentService;
import com.smartclinic.support.IntegrationTestBase;
import com.smartclinic.tenancy.domain.ClinicMembership;
import com.smartclinic.tenancy.repo.ClinicMembershipRepository;
import com.smartclinic.tenancy.repo.PlatformUserLookup;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.time.*;
import java.util.HexFormat;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Epic 15 on the sandbox gateway: prepaid booking, verified webhooks, replay, mismatch, expiry, late payment, refunds, access. */
class PaymentsIT extends IntegrationTestBase {
    static final ZoneId CAIRO = ZoneId.of("Africa/Cairo");
    static final String SANDBOX_SECRET = "test-sandbox-secret";

    @Autowired PlatformUserLookup userLookup;
    @Autowired ClinicMembershipRepository clinicMembers;
    @Autowired PaymentService paymentService;

    Tenant clinic;
    String doctorId;
    String pt;
    LocalDate day;

    static final String SCHEDULE = """
            {"slotMinutes":30,"allowPatientBooking":true,"bookingWindowDays":30,"minNoticeMinutes":0,
             "consultationFeeMinor":30000,"requirePrepayment":true,"refundCutoffHours":24,"weekly":[%s],"timeOff":[]}"""
            .formatted(String.join(",", java.util.Arrays.stream(DayOfWeek.values())
                    .map(d -> "{\"day\":\"" + d + "\",\"start\":\"09:00\",\"end\":\"12:00\"}").toList()));

    @BeforeEach
    void setUp() throws Exception {
        String doctorEmail = uniqueEmail("dr.pay");
        clinic = onboard(doctorEmail, "Pay Clinic");
        doctorId = userLookup.idForEmail(doctorEmail);
        mvc.perform(scoped(put("/api/v1/clinics/" + clinic.clinicId() + "/doctors/" + doctorId + "/schedule"), clinic).content(SCHEDULE))
                .andExpect(status().isOk());
        String email = uniqueEmail("pt.pay");
        register(email, "PATIENT");
        pt = login(email).token();
        mvc.perform(authed(put("/api/v1/me/patient-profile"), pt).content("{\"fullName\":\"Paying Patient\"}")).andExpect(status().isOk());
        String code = JsonPath.read(mvc.perform(authed(post("/api/v1/me/patient-profile/share-code"), pt))
                .andReturn().getResponse().getContentAsString(), "$.data.code");
        mvc.perform(scoped(post("/api/v1/patients/connect"), clinic).content("{\"code\":\"" + code + "\"}")).andExpect(status().isOk());
        day = LocalDate.now(CAIRO).plusDays(3);
    }

    private Instant at(String hhmm) { return ZonedDateTime.of(day, LocalTime.parse(hhmm), CAIRO).toInstant(); }

    /** Books online and returns [appointmentId, paymentId]. */
    private String[] bookPrepaid(String hhmm) throws Exception {
        String r = mvc.perform(authed(post("/api/v1/me/appointments"), pt).header("Idempotency-Key", UUID.randomUUID().toString()).content(
                        "{\"clinicId\":\"" + clinic.clinicId() + "\",\"doctorId\":\"" + doctorId + "\",\"startAt\":\"" + at(hhmm) + "\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.appointment.status").value("PENDING_PAYMENT"))
                .andReturn().getResponse().getContentAsString();
        assertThat((String) JsonPath.read(r, "$.data.checkoutUrl")).contains("/pay/sandbox/");
        return new String[]{JsonPath.read(r, "$.data.appointment.id"), JsonPath.read(r, "$.data.paymentId")};
    }

    private String payment(String id) throws Exception {
        return mvc.perform(authed(get("/api/v1/me/payments/" + id), pt)).andReturn().getResponse().getContentAsString();
    }

    private String appointmentStatus(String id) throws Exception {
        String list = mvc.perform(authed(get("/api/v1/me/appointments"), pt)).andReturn().getResponse().getContentAsString();
        List<String> s = JsonPath.read(list, "$.data[?(@.id == '" + id + "')].status");
        return s.get(0);
    }

    private static String sign(String body) throws Exception {
        Mac mac = Mac.getInstance("HmacSHA256");
        mac.init(new SecretKeySpec(SANDBOX_SECRET.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
        return HexFormat.of().formatHex(mac.doFinal(body.getBytes(StandardCharsets.UTF_8)));
    }

    private String webhook(String body, String signature) throws Exception {
        return mvc.perform(post("/api/v1/payments/webhooks/sandbox").contentType(MediaType.APPLICATION_JSON)
                        .header("X-Sandbox-Signature", signature).content(body))
                .andReturn().getResponse().getContentAsString();
    }

    private String event(String eventId, String type, String reference, String paymentId, long amount) {
        return "{\"id\":\"" + eventId + "\",\"type\":\"" + type + "\",\"reference\":\"" + reference + "\",\"transactionId\":\"txn_" + eventId
                + "\",\"paymentId\":\"" + paymentId + "\",\"amountMinor\":" + amount + ",\"currency\":\"EGP\"}";
    }

    @Test
    void prepaidBookingIsConfirmedOnlyByVerifiedPayment() throws Exception {
        String[] ids = bookPrepaid("09:00");
        // The slot is held while paying.
        String avail = mvc.perform(scoped(get("/api/v1/clinics/" + clinic.clinicId() + "/doctors/" + doctorId + "/availability")
                .param("from", day.toString()).param("to", day.toString()), clinic)).andReturn().getResponse().getContentAsString();
        assertThat((List<String>) JsonPath.read(avail, "$.data[*].start")).doesNotContain(at("09:00").toString());

        // A forged webhook is rejected.
        String ref = JsonPath.read(payment(ids[1]), "$.data.providerReference");
        String forged = event("evt_forged", "payment.paid", ref, ids[1], 30000);
        mvc.perform(post("/api/v1/payments/webhooks/sandbox").contentType(MediaType.APPLICATION_JSON)
                .header("X-Sandbox-Signature", "00ff").content(forged)).andExpect(status().isBadRequest());
        assertThat((String) JsonPath.read(payment(ids[1]), "$.data.status")).isEqualTo("PENDING");

        // The sandbox checkout page completes the payment through the signed-webhook path.
        mvc.perform(authed(post("/api/v1/me/payments/" + ids[1] + "/sandbox-complete"), pt).content("{\"success\":true}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.status").value("PAID"));
        assertThat(appointmentStatus(ids[0])).isEqualTo("BOOKED");
        List<String> types = JsonPath.read(mvc.perform(authed(get("/api/v1/notifications"), pt)).andReturn().getResponse().getContentAsString(),
                "$.data.items[*].type");
        assertThat(types).contains("APPOINTMENT_CONFIRMED");
    }

    @Test
    void replayedAndMismatchedEventsChangeNothing() throws Exception {
        String[] ids = bookPrepaid("09:30");
        String ref = JsonPath.read(payment(ids[1]), "$.data.providerReference");

        String wrongAmount = event("evt_amt", "payment.paid", ref, ids[1], 100);
        assertThat(webhook(wrongAmount, sign(wrongAmount))).contains("AMOUNT_MISMATCH");
        assertThat((String) JsonPath.read(payment(ids[1]), "$.data.status")).isEqualTo("PENDING");

        String paid = event("evt_once", "payment.paid", ref, ids[1], 30000);
        assertThat(webhook(paid, sign(paid))).contains("APPLIED");
        assertThat(webhook(paid, sign(paid))).contains("DUPLICATE");
        assertThat((String) JsonPath.read(payment(ids[1]), "$.data.status")).isEqualTo("PAID");
    }

    @Test
    void unpaidHoldExpiresAndLatePaymentRetakesTheSlot() throws Exception {
        String[] ids = bookPrepaid("10:00");
        paymentService.expireIfUnpaid(ids[1]);
        assertThat((String) JsonPath.read(payment(ids[1]), "$.data.status")).isEqualTo("EXPIRED");
        assertThat(appointmentStatus(ids[0])).isEqualTo("CANCELLED");

        String ref = JsonPath.read(payment(ids[1]), "$.data.providerReference");
        String late = event("evt_late", "payment.paid", ref, ids[1], 30000);
        assertThat(webhook(late, sign(late))).contains("APPLIED");
        assertThat(appointmentStatus(ids[0])).isEqualTo("BOOKED");   // slot was still free
    }

    @Test
    void latePaymentForATakenSlotIsRefundedAutomatically() throws Exception {
        String[] ids = bookPrepaid("10:30");
        paymentService.expireIfUnpaid(ids[1]);
        String patientId = JsonPath.read(mvc.perform(scoped(post("/api/v1/patients"), clinic).content("{\"fullName\":\"Walk In\"}"))
                .andReturn().getResponse().getContentAsString(), "$.data.id");
        mvc.perform(scoped(post("/api/v1/appointments"), clinic).content(
                "{\"patientId\":\"" + patientId + "\",\"doctorId\":\"" + doctorId + "\",\"startAt\":\"" + at("10:30") + "\"}"))
                .andExpect(status().isOk());

        String ref = JsonPath.read(payment(ids[1]), "$.data.providerReference");
        String late = event("evt_late2", "payment.paid", ref, ids[1], 30000);
        webhook(late, sign(late));
        assertThat((String) JsonPath.read(payment(ids[1]), "$.data.status")).isEqualTo("REFUNDED");
        assertThat(appointmentStatus(ids[0])).isEqualTo("CANCELLED");
    }

    @Test
    void cancellationsRefundAndStaffCanRefundManually() throws Exception {
        String[] a1 = bookPrepaid("11:00");
        mvc.perform(authed(post("/api/v1/me/payments/" + a1[1] + "/sandbox-complete"), pt).content("{\"success\":true}")).andExpect(status().isOk());
        mvc.perform(authed(post("/api/v1/me/appointments/" + a1[0] + "/cancel"), pt)).andExpect(status().isOk());
        assertThat((String) JsonPath.read(payment(a1[1]), "$.data.status")).isEqualTo("REFUNDED"); // 3 days ahead ≥ 24 h cut-off

        String[] a2 = bookPrepaid("11:30");
        mvc.perform(authed(post("/api/v1/me/payments/" + a2[1] + "/sandbox-complete"), pt).content("{\"success\":true}")).andExpect(status().isOk());
        mvc.perform(scoped(post("/api/v1/payments/" + a2[1] + "/refund"), clinic).content("{\"amountMinor\":10000,\"reason\":\"Goodwill\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("PARTIALLY_REFUNDED"))
                .andExpect(jsonPath("$.data.refundedMinor").value(10000));
        mvc.perform(scoped(post("/api/v1/payments/" + a2[1] + "/refund"), clinic).content("{\"amountMinor\":50000}"))
                .andExpect(status().isBadRequest());
        List<String> types = JsonPath.read(mvc.perform(authed(get("/api/v1/notifications"), pt)).andReturn().getResponse().getContentAsString(),
                "$.data.items[*].type");
        assertThat(types).contains("PAYMENT_REFUNDED");
    }

    @Test
    void failedPaymentReleasesTheSlotAndAccessIsScoped() throws Exception {
        String[] ids = bookPrepaid("09:00");
        mvc.perform(authed(post("/api/v1/me/payments/" + ids[1] + "/sandbox-complete"), pt).content("{\"success\":false}"))
                .andExpect(jsonPath("$.data.status").value("FAILED"));
        assertThat(appointmentStatus(ids[0])).isEqualTo("CANCELLED");

        // Receptionist: no payment access. Other clinic: not found. Other patient: not found.
        String email = uniqueEmail("rec.pay");
        register(email, "DOCTOR");
        var cm = new ClinicMembership();
        cm.setOrganizationId(clinic.orgId());
        cm.setClinicId(clinic.clinicId());
        cm.setUserId(userLookup.idForEmail(email));
        cm.setRoles(Set.of("RECEPTIONIST"));
        cm.setJoinedAt(Instant.now());
        clinicMembers.save(cm);
        Tenant reception = new Tenant(login(email).token(), clinic.orgId(), clinic.clinicId());
        mvc.perform(scoped(get("/api/v1/payments"), reception)).andExpect(status().isForbidden());

        Tenant other = onboard(uniqueEmail("dr.pay.other"), "Elsewhere Pay");
        mvc.perform(scoped(get("/api/v1/payments/" + ids[1]), other)).andExpect(status().isNotFound());

        String otherPt = uniqueEmail("pt.other");
        register(otherPt, "PATIENT");
        mvc.perform(authed(get("/api/v1/me/payments/" + ids[1]), login(otherPt).token())).andExpect(status().isNotFound());
    }
}
