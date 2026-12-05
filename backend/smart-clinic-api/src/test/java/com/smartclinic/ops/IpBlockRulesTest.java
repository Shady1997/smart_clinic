package com.smartclinic.ops;

import com.smartclinic.ops.authguard.AuthProtectionProperties;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Method;
import java.time.Duration;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class IpBlockRulesTest {
    private static boolean isPrivate(String ip) throws Exception {
        Method m = Class.forName("com.smartclinic.ops.authguard.IpBlockService").getDeclaredMethod("isPrivate", String.class);
        m.setAccessible(true);
        return (boolean) m.invoke(null, ip);
    }

    @Test
    void onlyPublicInternetAddressesAreBlocked() throws Exception {
        assertThat(isPrivate("127.0.0.1")).isTrue();
        assertThat(isPrivate("192.168.1.20")).isTrue();
        assertThat(isPrivate("10.0.2.2")).isTrue();
        assertThat(isPrivate("172.18.0.1")).isTrue();
        assertThat(isPrivate("fd00::1")).isTrue();
        assertThat(isPrivate("41.33.12.7")).isFalse();
        assertThat(isPrivate("203.0.113.20")).isFalse();
        assertThat(isPrivate("2001:db8::1")).isFalse();
        assertThat(isPrivate("evil.example.com")).isFalse();
    }

    @Test
    void defaultsAreTenAttemptsFifteenMinutesOneHour() {
        var p = new AuthProtectionProperties(null, null, null, null, List.of(" 1.2.3.4 ", ""), null);
        assertThat(p.on()).isTrue();
        assertThat(p.max()).isEqualTo(10);
        assertThat(p.windowOrDefault()).isEqualTo(Duration.ofMinutes(15));
        assertThat(p.blockOrDefault()).isEqualTo(Duration.ofHours(1));
        assertThat(p.allowed()).containsExactly("1.2.3.4");
        assertThat(p.captchaOn()).isFalse();
        var withKeys = new AuthProtectionProperties(true, 10, null, null, null, new AuthProtectionProperties.Captcha(true, "site", "secret", null));
        assertThat(withKeys.captchaOn()).isTrue();
        assertThat(withKeys.captcha().url()).isEqualTo("https://www.google.com/recaptcha/api/siteverify");
    }
}
