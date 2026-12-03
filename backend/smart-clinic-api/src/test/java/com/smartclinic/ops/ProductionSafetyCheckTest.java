package com.smartclinic.ops;

import com.smartclinic.config.AppProperties;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class ProductionSafetyCheckTest {
    static AppProperties props(boolean safe) {
        String secret = safe ? "q8Zr2Lw9xN4vB7mK1pT6yH3sD0fG5jC8aE2uR7iO9nW4zX1b" : "dev-secret";
        return new AppProperties(
                new AppProperties.Security(secret, Duration.ofMinutes(15), Duration.ofDays(14), safe, safe ? "kms:key-1" : "change-me", safe ? "kms:hmac-1" : null,
                        safe ? List.of("https://app.smartclinic.example") : List.of("http://localhost:5173")),
                new AppProperties.Auth(safe, 5, Duration.ofMinutes(15)),
                new AppProperties.Web(safe ? "https://app.smartclinic.example" : "http://localhost:5173"),
                new AppProperties.Storage(safe ? "s3" : "local", "./data", null),
                new AppProperties.Scanning(safe ? "clamav" : "none", "clamav", 3310, Duration.ofSeconds(60)),
                null, null,
                new AppProperties.Mail(safe ? "smtp" : "log", "x"),
                null,
                new AppProperties.Payments(Duration.ofMinutes(15), new AppProperties.Payments.Sandbox(!safe, "s"), null, null),
                new AppProperties.Medications(!safe, 30),
                new AppProperties.Ai(null, null, !safe, Duration.ofSeconds(60), 60),
                new AppProperties.Platform(List.of("a@b.c"), safe),
                new AppProperties.Production(false),
                null);
    }

    @Test
    void developmentSettingsAreAllReported() {
        var problems = ProductionSafetyCheck.problems(props(false), "8080", null);
        assertThat(problems).hasSizeGreaterThanOrEqualTo(14);
        assertThat(String.join("\n", problems)).contains("JWT_SECRET", "PAYMENT_SANDBOX_ENABLED", "AI_DEMO_ENABLED", "MEDICATIONS_SEED_DEMO",
                "SCANNER_TYPE", "MAIL_TRANSPORT", "STORAGE_TYPE", "ALLOWED_ORIGINS", "MANAGEMENT_PORT", "PLATFORM_ADMIN_REQUIRE_MFA");
    }

    @Test
    void aProperProductionConfigurationPasses() {
        assertThat(ProductionSafetyCheck.problems(props(true), "8080", "8081")).isEmpty();
    }
}
