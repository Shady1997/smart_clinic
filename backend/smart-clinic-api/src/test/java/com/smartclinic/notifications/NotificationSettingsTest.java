package com.smartclinic.notifications;

import com.smartclinic.config.AppProperties;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Notification settings from the single config file, with safe defaults when a value is left empty. */
class NotificationSettingsTest {
    @Test
    void emptyValuesFallBackToDefaults() {
        var n = new AppProperties.Notifications(24, null, null, null);
        assertThat(n.emailOn()).isTrue();
        assertThat(n.retention()).isEqualTo(90);
    }

    @Test
    void valuesFromConfigAreUsed() {
        var n = new AppProperties.Notifications(12, false, List.of(NotificationType.Category.APPOINTMENTS), 30);
        assertThat(n.emailOn()).isFalse();
        assertThat(n.retention()).isEqualTo(30);
        assertThat(n.defaultEmailCategories()).containsExactly(NotificationType.Category.APPOINTMENTS);
        assertThat(new AppProperties.Notifications(24, true, List.of(), 0).retention()).isEqualTo(90);   // nonsense → default
    }
}
