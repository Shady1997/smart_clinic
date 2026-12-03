package com.smartclinic.followup;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class RedFlagDetectorTest {
    @Test
    void detectsEmergencySignsInEnglishAndArabic() {
        assertThat(RedFlagDetector.detect("my chest pain came back when climbing stairs")).containsExactly("CHEST_PAIN");
        assertThat(RedFlagDetector.detect("Had a seizure this morning")).containsExactly("SEIZURE");
        assertThat(RedFlagDetector.detect("عندي ضيق في التنفس من امبارح")).containsExactly("DIFFICULTY_BREATHING");
        assertThat(RedFlagDetector.detect("صدري واجعني جامد")).containsExactly("CHEST_PAIN");
        assertThat(RedFlagDetector.detect("اغمي عليا في الحمام")).containsExactly("LOSS_OF_CONSCIOUSNESS");
        assertThat(RedFlagDetector.detect("حصلي نزيف بعد العملية")).containsExactly("SEVERE_BLEEDING");
        assertThat(RedFlagDetector.detect("أحس إني عايز أنهي حياتي")).containsExactly("SELF_HARM");
        assertThat(RedFlagDetector.detect("my lips swelling after the new pill")).containsExactly("SEVERE_ALLERGIC_REACTION");
    }

    @Test
    void noFalseAlarmsOnOrdinaryUpdates() {
        assertThat(RedFlagDetector.detect("I feel fit and much better today")).isEmpty();
        assertThat(RedFlagDetector.detect("I'm fine, the cough is less")).isEmpty();
        assertThat(RedFlagDetector.detect("الحمد لله أحسن كتير")).isEmpty();
        assertThat(RedFlagDetector.detect("Mild headache, no fever")).isEmpty();
    }
}
