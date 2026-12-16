package com.smartclinic.website;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class ReceptionistTest {
    @Test
    void intentsInArabicAndEnglish() {
        assertThat(Receptionist.intent(Receptionist.normalize("عندي ألم في الصدر ومش قادر اتنفس"))).isEqualTo(Receptionist.Intent.EMERGENCY);
        assertThat(Receptionist.intent(Receptionist.normalize("ابني عنده سخونية اديله دوا ايه؟"))).isEqualTo(Receptionist.Intent.MEDICAL);
        assertThat(Receptionist.intent(Receptionist.normalize("مواعيد العيادة ايه؟"))).isEqualTo(Receptionist.Intent.HOURS);
        assertThat(Receptionist.intent(Receptionist.normalize("How much is the consultation?"))).isEqualTo(Receptionist.Intent.PRICE);
        assertThat(Receptionist.intent(Receptionist.normalize("I want to book"))).isEqualTo(Receptionist.Intent.BOOK);
        assertThat(Receptionist.intent(Receptionist.normalize("العنوان فين"))).isEqualTo(Receptionist.Intent.LOCATION);
        assertThat(Receptionist.intent(Receptionist.normalize("hi"))).isEqualTo(Receptionist.Intent.GREETING);
        assertThat(Receptionist.intent(Receptionist.normalize("blue sky"))).isEqualTo(Receptionist.Intent.UNKNOWN);
    }

    @Test
    void money() {
        assertThat(Receptionist.money(40000, "EGP", true)).isEqualTo("400 جنيه");
        assertThat(Receptionist.money(12550, "EGP", false)).isEqualTo("125.50 EGP");
    }
}
