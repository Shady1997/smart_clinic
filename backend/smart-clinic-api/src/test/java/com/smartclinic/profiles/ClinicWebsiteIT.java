package com.smartclinic.profiles;

import com.jayway.jsonpath.JsonPath;
import com.smartclinic.support.IntegrationTestBase;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.mock.web.MockMultipartFile;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Base64;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/** Doctor and clinic public profiles: draft → preview → publish, optional photos, public page, hide/unhide. */
class ClinicWebsiteIT extends IntegrationTestBase {
    /** A valid 1×1 PNG. */
    static final byte[] PNG = Base64.getDecoder().decode(
            "iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAYAAAAfFcSJAAAADUlEQVR42mNk+M9QDwADhgGAWjR9awAAAABJRU5ErkJggg==");

    @Autowired MongoTemplate mongoTemplate;
    Tenant clinic;
    String doctorId;

    @BeforeEach
    void setUp() throws Exception {
        clinic = onboard(uniqueEmail("dr.web"), "Web Clinic");
        doctorId = JsonPath.read(mvc.perform(authed(get("/api/v1/auth/me"), clinic.token())).andReturn().getResponse().getContentAsString(), "$.data.id");
        mvc.perform(scoped(put("/api/v1/clinics/" + clinic.clinicId() + "/doctors/" + doctorId + "/schedule"), clinic)
                .content(schedule(30000, 10))).andExpect(status().isOk());
    }

    static String schedule(long fee, int discount) {
        String weekly = String.join(",", java.util.Arrays.stream(java.time.DayOfWeek.values())
                .map(d -> "{\"day\":\"" + d + "\",\"start\":\"09:00\",\"end\":\"12:00\"}").toList());
        return """
                {"slotMinutes":30,"allowPatientBooking":true,"bookingWindowDays":30,"minNoticeMinutes":60,
                 "consultationFeeMinor":%d,"onlineDiscountPercent":%d,"requirePrepayment":false,"weekly":[%s],"timeOff":[]}
                """.formatted(fee, discount, weekly);
    }

    private String slug() throws Exception {
        return JsonPath.read(mvc.perform(scoped(get("/api/v1/profiles/clinic"), clinic)).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString(), "$.data.slug");
    }

    @Test
    void doctorProfileIsOnlyShownToPatientsAfterPublishing() throws Exception {
        mvc.perform(authed(put("/api/v1/profiles/doctor/me"), clinic.token()).content("""
                {"title":"Dr.","displayName":"Mona Adel","specialtyCode":"DENTISTRY","headline":"Cosmetic dentist",
                 "bio":"Ten years of practice.","education":["Cairo University"],"experienceYears":10,"languages":["Arabic","English"]}
                """)).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.unpublishedChanges").value(true))
                .andExpect(jsonPath("$.data.draft.specialtyCode").value("DENTISTRY"));

        // Preview shows the draft exactly as patients will see it, including the clinic's fee and hours.
        mvc.perform(authed(get("/api/v1/profiles/doctor/me/preview").param("clinicId", clinic.clinicId()), clinic.token()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.name").value("Mona Adel"))
                .andExpect(jsonPath("$.data.feeMinor").value(30000))
                .andExpect(jsonPath("$.data.onlinePriceMinor").value(27000))
                .andExpect(jsonPath("$.data.hours.length()").value(7));

        String slug = slug();
        mvc.perform(get("/api/v1/public/clinics/" + slug)).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.doctors[0].headline").doesNotExist());

        mvc.perform(authed(post("/api/v1/profiles/doctor/me/publish"), clinic.token())).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.unpublishedChanges").value(false));
        mvc.perform(get("/api/v1/public/clinics/" + slug)).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.doctors[0].name").value("Mona Adel"))
                .andExpect(jsonPath("$.data.doctors[0].headline").value("Cosmetic dentist"))
                .andExpect(jsonPath("$.data.doctors[0].bookable").value(true));

        // Unknown specialties are refused.
        mvc.perform(authed(put("/api/v1/profiles/doctor/me"), clinic.token()).content("{\"specialtyCode\":\"MAGIC\"}"))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.error.code").value("VALIDATION_FAILED"));
    }

    @Test
    void clinicPageWithOptionalPhotosCanBePreviewedPublishedAndHidden() throws Exception {
        mvc.perform(scoped(put("/api/v1/profiles/clinic"), clinic).content("""
                {"tagline":"Family care","about":"Open every day.","whatsapp":"+201001234567","mapUrl":"https://maps.google.com/?q=1",
                 "specialtyCodes":["DENTISTRY","LASER"],"services":["Check-up","Whitening"]}
                """)).andExpect(status().isOk());
        String slug = "web-clinic-" + System.nanoTime() % 100000;
        mvc.perform(scoped(put("/api/v1/profiles/clinic/slug"), clinic).content("{\"slug\":\"" + slug + "\"}")).andExpect(status().isOk());
        mvc.perform(scoped(put("/api/v1/profiles/clinic/slug"), clinic).content("{\"slug\":\"admin\"}")).andExpect(status().isBadRequest());

        // Logo upload: real image bytes only.
        mvc.perform(multipart("/api/v1/profiles/clinic/logo").file(new MockMultipartFile("file", "x.png", "image/png", "not an image".getBytes()))
                        .header("Authorization", "Bearer " + clinic.token()).header("X-Organization-Id", clinic.orgId()).header("X-Clinic-Id", clinic.clinicId()))
                .andExpect(status().isUnsupportedMediaType());
        String withLogo = mvc.perform(multipart("/api/v1/profiles/clinic/logo").file(new MockMultipartFile("file", "logo.png", "image/png", PNG))
                        .header("Authorization", "Bearer " + clinic.token()).header("X-Organization-Id", clinic.orgId()).header("X-Clinic-Id", clinic.clinicId()))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        String logoUrl = JsonPath.read(withLogo, "$.data.draftLogoUrl");
        mvc.perform(get(logoUrl)).andExpect(status().isOk()).andExpect(content().contentType("image/png"));

        // Preview has the draft; the public page doesn't until publishing.
        mvc.perform(scoped(get("/api/v1/profiles/clinic/preview"), clinic)).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.tagline").value("Family care")).andExpect(jsonPath("$.data.preview").value(true));
        mvc.perform(get("/api/v1/public/clinics/" + slug)).andExpect(status().isOk()).andExpect(jsonPath("$.data.tagline").doesNotExist());

        mvc.perform(scoped(post("/api/v1/profiles/clinic/publish"), clinic)).andExpect(status().isOk());
        mvc.perform(get("/api/v1/public/clinics/" + slug)).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.tagline").value("Family care"))
                .andExpect(jsonPath("$.data.logoUrl").value(logoUrl))
                .andExpect(jsonPath("$.data.whatsapp").value("+201001234567"));

        // Free times are public; booking needs an account.
        LocalDate day = LocalDate.now(ZoneId.of("Africa/Cairo")).plusDays(2);
        mvc.perform(get("/api/v1/public/clinics/" + slug + "/doctors/" + doctorId + "/availability")
                .param("from", day.toString()).param("to", day.toString())).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.length()").value(6));
        mvc.perform(post("/api/v1/directory/clinics/" + clinic.clinicId() + "/appointments")).andExpect(status().isUnauthorized());

        // Extra specialties are searchable in the directory.
        String patient = patientToken();
        String found = mvc.perform(authed(get("/api/v1/directory/clinics").param("specialty", "LASER").param("q", "Web Clinic"), patient))
                .andReturn().getResponse().getContentAsString();
        assertThat((List<String>) JsonPath.read(found, "$.data.items[*].id")).contains(clinic.clinicId());

        // Hide → the page is gone; show → back.
        mvc.perform(scoped(patch("/api/v1/clinics/" + clinic.clinicId() + "/visibility"), clinic).content("{\"listed\":false}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.listedInDirectory").value(false));
        mvc.perform(get("/api/v1/public/clinics/" + slug)).andExpect(status().isNotFound());
        mvc.perform(scoped(patch("/api/v1/clinics/" + clinic.clinicId() + "/visibility"), clinic).content("{\"listed\":true}"))
                .andExpect(status().isOk());
        mvc.perform(get("/api/v1/public/clinics/" + slug)).andExpect(status().isOk());

        // Removing the logo after publishing keeps it public until the next publish, then deletes it.
        mvc.perform(scoped(delete("/api/v1/profiles/clinic/logo"), clinic)).andExpect(status().isOk());
        mvc.perform(get(logoUrl)).andExpect(status().isOk());
        mvc.perform(scoped(post("/api/v1/profiles/clinic/publish"), clinic)).andExpect(status().isOk());
        mvc.perform(get(logoUrl)).andExpect(status().isNotFound());
    }

    @Test
    void doctorPhotoIsOptionalAndPatientsCannotEditProfiles() throws Exception {
        mvc.perform(multipart("/api/v1/profiles/doctor/me/photo").file(new MockMultipartFile("file", "me.png", "image/png", PNG))
                        .header("Authorization", "Bearer " + clinic.token()))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.draftPhotoUrl").isNotEmpty());
        mvc.perform(authed(delete("/api/v1/profiles/doctor/me/photo"), clinic.token())).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.draftPhotoUrl").doesNotExist());
        assertThat(mongoTemplate.count(new Query(Criteria.where("ownerId").is(doctorId)), "profile_images")).isZero();

        String patient = patientToken();
        mvc.perform(authed(get("/api/v1/profiles/doctor/me"), patient)).andExpect(status().isForbidden());
        mvc.perform(authed(get("/api/v1/profiles/clinic"), patient)
                .header("X-Organization-Id", clinic.orgId()).header("X-Clinic-Id", clinic.clinicId())).andExpect(status().isForbidden());
    }

    @Test
    void printHeaderUsesThePublishedDoctorAndClinicDetails() throws Exception {
        mvc.perform(authed(put("/api/v1/profiles/doctor/me"), clinic.token()).content("{\"title\":\"د.\",\"displayName\":\"منى عادل\",\"specialtyCode\":\"PEDIATRICS\"}"))
                .andExpect(status().isOk());
        mvc.perform(authed(post("/api/v1/profiles/doctor/me/publish"), clinic.token())).andExpect(status().isOk());
        mvc.perform(get("/api/v1/public/print-header").param("clinicId", clinic.clinicId()).param("doctorId", doctorId)).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.clinicName").value("Web Clinic"))
                .andExpect(jsonPath("$.data.doctorTitle").value("د."))
                .andExpect(jsonPath("$.data.doctorName").value("منى عادل"))
                .andExpect(jsonPath("$.data.doctorSpecialtyCode").value("PEDIATRICS"));
    }

    private String patientToken() throws Exception {
        String email = uniqueEmail("pt.web");
        register(email, "PATIENT");
        return login(email).token();
    }
}
