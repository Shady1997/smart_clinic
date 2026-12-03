package com.smartclinic.notifications.email;

import org.junit.jupiter.api.Test;
import org.springframework.context.support.ResourceBundleMessageSource;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class EmailServiceTest {
    private final List<EmailMessage> sent = new ArrayList<>();
    private final EmailService email;

    EmailServiceTest() {
        var ms = new ResourceBundleMessageSource();
        ms.setBasename("i18n/messages");
        ms.setDefaultEncoding("UTF-8");
        ms.setFallbackToSystemLocale(false);
        email = new EmailService(ms, sent::add);
    }

    private static final Map<String, String> MODEL = Map.of("name", "Mona <script>alert(1)</script>", "doctor", "Dr. Salem",
            "clinic", "Cairo Clinic", "when", "Mon 1 Dec, 10:00", "link", "https://app.example/me");

    @Test
    void rendersEnglishWithEscapedHtmlAndLink() {
        email.send("p@example.com", "appointment-booked", "en", MODEL);
        var m = sent.get(0);
        assertThat(m.subject()).isEqualTo("Appointment confirmed: Mon 1 Dec, 10:00");
        assertThat(m.text()).contains("Dr. Salem").contains("https://app.example/me").contains("can't");
        assertThat(m.html()).contains("dir=\"ltr\"").contains("&lt;script&gt;").doesNotContain("<script>alert");
    }

    @Test
    void rendersArabicRightToLeft() {
        email.send("p@example.com", "appointment-reminder", "ar", MODEL);
        var m = sent.get(0);
        assertThat(m.subject()).startsWith("تذكير");
        assertThat(m.html()).contains("dir=\"rtl\"").contains("lang=\"ar\"");
        assertThat(m.language()).isEqualTo("ar");
    }

    @Test
    void staffEmailsCarryNoPatientDetails() {
        email.send("dr@example.com", "staff-update", "en", Map.of("name", "Dr. Salem", "patient", "Mona Ali", "link", "https://app.example/"));
        assertThat(sent.get(0).text()).doesNotContain("Mona Ali");
    }

    @Test
    void unknownTemplateIsRejected() {
        assertThatThrownBy(() -> email.send("x@example.com", "nope", "en", Map.of())).isInstanceOf(IllegalArgumentException.class);
    }
}
