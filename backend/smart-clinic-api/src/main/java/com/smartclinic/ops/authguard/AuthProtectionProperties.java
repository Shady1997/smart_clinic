package com.smartclinic.ops.authguard;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.time.Duration;
import java.util.List;

/**
 * Protection of sign-in and sign-up (all from .env):
 * after {@code maxAttempts} failed sign-ins / sign-ups from one public IP within {@code window}, that IP is
 * blocked from signing in and signing up for {@code blockDuration}. Optional Google reCAPTCHA v2 ("I'm not a robot").
 */
@ConfigurationProperties(prefix = "app.auth-protection")
public record AuthProtectionProperties(Boolean enabled, Integer maxAttempts, Duration window, Duration blockDuration,
                                       List<String> allowlist, Captcha captcha) {
    public record Captcha(boolean enabled, String siteKey, String secretKey, String verifyUrl) {
        public String url() { return verifyUrl == null || verifyUrl.isBlank() ? "https://www.google.com/recaptcha/api/siteverify" : verifyUrl; }
    }

    public boolean on() { return !Boolean.FALSE.equals(enabled); }
    public int max() { return maxAttempts == null || maxAttempts < 1 ? 10 : maxAttempts; }
    public Duration windowOrDefault() { return window == null ? Duration.ofMinutes(15) : window; }
    public Duration blockOrDefault() { return blockDuration == null ? Duration.ofHours(1) : blockDuration; }
    public List<String> allowed() { return allowlist == null ? List.of() : allowlist.stream().map(String::trim).filter(s -> !s.isEmpty()).toList(); }
    public boolean captchaOn() {
        return captcha != null && captcha.enabled() && captcha.siteKey() != null && !captcha.siteKey().isBlank()
                && captcha.secretKey() != null && !captcha.secretKey().isBlank();
    }
}
