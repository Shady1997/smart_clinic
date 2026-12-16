package com.smartclinic.phase5;

import com.smartclinic.appointments.domain.Appointment;
import com.smartclinic.appointments.domain.AppointmentStatus;
import com.smartclinic.dicom.DicomAccess;
import com.smartclinic.intelligence.IntelligenceAccess;
import com.smartclinic.integrations.IntegrationsAccess;
import com.smartclinic.knowledge.KnowledgeAccess;
import com.smartclinic.knowledge.KnowledgeArticle;
import com.smartclinic.platform.FeatureFlag;
import com.smartclinic.platform.PlatformAccess;
import org.junit.jupiter.api.Test;

import java.net.InetAddress;
import java.time.Instant;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class PlatformLogicTest {
    @Test
    void webhooksNeverPointAtPrivateNetworks() throws Exception {
        for (String ip : List.of("127.0.0.1", "10.1.2.3", "172.16.0.9", "192.168.1.1", "169.254.169.254", "100.64.0.1", "0.0.0.0", "::1", "fd00::1")) {
            assertThat(IntegrationsAccess.isPrivate(InetAddress.getByName(ip))).as(ip).isTrue();
        }
        assertThat(IntegrationsAccess.isPrivate(InetAddress.getByName("8.8.8.8"))).isFalse();
    }

    @Test
    void webhookSignaturesAreHmacSha256() {
        // echo -n '1700000000.{"a":1}' | openssl dgst -sha256 -hmac whsec_test
        assertThat(IntegrationsAccess.sign("whsec_test", "1700000000.{\"a\":1}")).hasSize(64).matches("[0-9a-f]+");
        assertThat(IntegrationsAccess.sign("whsec_test", "x")).isNotEqualTo(IntegrationsAccess.sign("whsec_other", "x"));
    }

    @Test
    void featureFlagsRollOutToTheSameOrganizationsEveryTime() {
        var f = new FeatureFlag();
        f.setKey("new-calendar");
        f.setEnabled(true);
        f.setRolloutPercent(30);
        int on = 0;
        for (int i = 0; i < 1000; i++) if (PlatformAccess.evaluate(f, "org-" + i)) on++;
        assertThat(on).isBetween(220, 380);
        assertThat(PlatformAccess.evaluate(f, "org-7")).isEqualTo(PlatformAccess.evaluate(f, "org-7"));
        f.setDisabledOrganizations(List.of("org-7"));
        assertThat(PlatformAccess.evaluate(f, "org-7")).isFalse();
        f.setEnabled(false);
        f.setEnabledOrganizations(List.of("org-9"));
        assertThat(PlatformAccess.evaluate(f, "org-9")).isTrue();
        assertThat(PlatformAccess.evaluate(f, "org-10")).isFalse();
    }

    @Test
    void theViewerPassOnlyOpensItsOwnStudy() {
        String uid = "1.2.840.113619.2.55.3";
        assertThat(DicomAccess.allowed(uid, "/ohif/viewer?StudyInstanceUIDs=" + uid)).isTrue();
        assertThat(DicomAccess.allowed(uid, "/ohif/assets/app.js")).isTrue();
        assertThat(DicomAccess.allowed(uid, "/ohif/viewer?StudyInstanceUIDs=9.9.9")).isFalse();
        assertThat(DicomAccess.allowed(uid, "/dicom-web/studies/" + uid + "/series")).isTrue();
        assertThat(DicomAccess.allowed(uid, "/dicom-web/studies/9.9.9/series")).isFalse();
        assertThat(DicomAccess.allowed(uid, "/dicom-web/studies")).isFalse(); // listing everything
        assertThat(DicomAccess.allowed(uid, "/dicom-web/studies?StudyInstanceUID=" + uid)).isTrue();
        assertThat(DicomAccess.allowed(uid, "/dicom-web/studies/" + uid + "/../9.9.9")).isFalse();
        assertThat(DicomAccess.allowed(uid, "/patients")).isFalse(); // Orthanc's own REST API
    }

    @Test
    void knowledgeSearchUnderstandsArabicSpelling() {
        assertThat(KnowledgeAccess.words("هل يوجد موقف للسيارات؟")).contains("موقف", "سيارات");
        var a = new KnowledgeArticle();
        a.setTitle("موقف السيارات");
        a.setBody("يوجد موقف مجاني خلف العيادة.");
        a.setTags(List.of("parking"));
        assertThat(KnowledgeAccess.score(a, KnowledgeAccess.words("أين أركن السيارة؟ موقف"))).isGreaterThanOrEqualTo(3);
        assertThat(KnowledgeAccess.score(a, KnowledgeAccess.words("Do you have parking?"))).isEqualTo(2);
    }

    @Test
    void noShowRiskRisesWithPastNoShowsAndLongLeadTimes() {
        ZoneId zone = ZoneId.of("Africa/Cairo");
        Instant now = Instant.now();
        List<Appointment> past = new ArrayList<>();
        for (int i = 0; i < 40; i++) past.add(appt("p" + (i % 10), now.minus(i + 1, ChronoUnit.DAYS), AppointmentStatus.COMPLETED, null));
        past.add(appt("risky", now.minus(50, ChronoUnit.DAYS), AppointmentStatus.NO_SHOW, null));
        past.add(appt("risky", now.minus(40, ChronoUnit.DAYS), AppointmentStatus.NO_SHOW, null));
        past.add(appt("risky", now.minus(30, ChronoUnit.DAYS), AppointmentStatus.COMPLETED, null));
        var risky = appt("risky", now.plus(2, ChronoUnit.DAYS), AppointmentStatus.BOOKED, now.minus(40, ChronoUnit.DAYS));
        var regular = appt("p1", now.plus(2, ChronoUnit.DAYS), AppointmentStatus.BOOKED, now.minus(1, ChronoUnit.DAYS));
        var risks = IntelligenceAccess.risks(past, List.of(regular, risky), zone);
        assertThat(risks.getFirst().patientId()).isEqualTo("risky");
        assertThat(risks.getFirst().level()).isEqualTo(com.smartclinic.intelligence.IntelligenceService.Level.HIGH);
        assertThat(risks.getFirst().factors()).extracting(f -> f.code()).contains("PAST_NO_SHOWS", "BOOKED_LONG_AGO");
        assertThat(risks.getLast().percent()).isLessThan(15);
        int[][] grid = IntelligenceAccess.demand(past, zone);
        assertThat(java.util.Arrays.stream(grid).flatMapToInt(java.util.Arrays::stream).sum()).isEqualTo(past.size());
    }

    private static Appointment appt(String patient, Instant start, AppointmentStatus status, Instant created) {
        var a = new Appointment();
        a.setId(patient + start.toEpochMilli());
        a.setPatientId(patient);
        a.setDoctorId("d1");
        a.setStartAt(start);
        a.setEndAt(start.plusSeconds(1200));
        a.setStatus(status);
        a.setCreatedAt(created);
        return a;
    }
}
