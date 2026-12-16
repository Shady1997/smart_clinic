package com.smartclinic.automation;

import com.smartclinic.messaging.PatientMessenger;
import com.smartclinic.notifications.whatsapp.WhatsAppWebhookControllerTestAccess;
import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class AutomationRulesTest {
    @Test
    void clinicalWordsAreRefusedInAutomaticMessages() {
        assertThat(MessageRules.clinical("Your test RESULT is ready")).isTrue();
        assertThat(MessageRules.clinical("نتيجة التحليل جاهزة")).isTrue();
        assertThat(MessageRules.clinical("تذكير بموعدك غدًا في العيادة")).isFalse();
        assertThat(MessageRules.clinical("Hello {firstName}, see you tomorrow")).isFalse();
    }

    @Test
    void placeholdersAreFilledAndUnknownOnesRemoved() {
        assertThat(PatientMessenger.fill("Hi {firstName}, {clinic} {unknown}awaits", Map.of("firstName", "Mona", "clinic", "Nile")))
                .isEqualTo("Hi Mona, Nile awaits");
    }

    @Test
    void whatsappWebhookSignatureIsChecked() {
        String body = "{\"entry\":[]}";
        String sig = WhatsAppWebhookControllerTestAccess.sign(body, "secret");
        assertThat(WhatsAppWebhookControllerTestAccess.valid(body, sig, "secret")).isTrue();
        assertThat(WhatsAppWebhookControllerTestAccess.valid(body, sig, "other")).isFalse();
        assertThat(WhatsAppWebhookControllerTestAccess.valid(body, null, "secret")).isFalse();
    }
}
