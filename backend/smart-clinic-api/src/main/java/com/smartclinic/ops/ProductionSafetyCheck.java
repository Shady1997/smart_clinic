package com.smartclinic.ops;

import com.smartclinic.config.AppProperties;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.Profile;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Refuses to start the production profile while development or demo settings are active. Each
 * problem names the environment variable to fix. ALLOW_UNSAFE_PRODUCTION_CONFIG=true downgrades the
 * failure to warnings (staging only).
 */
@Component
@Profile("prod")
public class ProductionSafetyCheck implements ApplicationRunner {
    private static final Logger log = LoggerFactory.getLogger(ProductionSafetyCheck.class);
    private final AppProperties props;
    private final Environment env;

    public ProductionSafetyCheck(AppProperties props, Environment env) {
        this.props = props;
        this.env = env;
    }

    @Override
    public void run(ApplicationArguments args) {
        List<String> problems = problems(props, env.getProperty("server.port", "8080"), env.getProperty("management.server.port"));
        if (problems.isEmpty()) {
            log.info("Production safety check passed");
            return;
        }
        String report = "Production safety check found " + problems.size() + " problem(s):\n  - " + String.join("\n  - ", problems);
        if (props.production() != null && props.production().allowUnsafe()) {
            log.warn("{}\n(ALLOW_UNSAFE_PRODUCTION_CONFIG=true — starting anyway. Never use this with real patients.)", report);
        } else {
            throw new IllegalStateException(report + "\nFix these or see documentation/deployment.md.");
        }
    }

    public static List<String> problems(AppProperties p, String serverPort, String managementPort) {
        List<String> out = new ArrayList<>();
        var sec = p.security();
        if (sec.jwtSecret() == null || sec.jwtSecret().length() < 48 || looksLikePlaceholder(sec.jwtSecret())) {
            out.add("JWT_SECRET must be a random secret of at least 48 characters from your secrets manager");
        }
        if (sec.fieldEncryptionKey() == null || looksLikePlaceholder(sec.fieldEncryptionKey())) out.add("FIELD_ENCRYPTION_KEY must come from your secrets manager/KMS");
        if (sec.identityHmacKey() == null || looksLikePlaceholder(sec.identityHmacKey())) out.add("IDENTITY_HMAC_KEY must come from your secrets manager/KMS");
        if (!sec.refreshCookieSecure()) out.add("REFRESH_COOKIE_SECURE must be true (HTTPS only)");
        if (sec.allowedOrigins() == null || sec.allowedOrigins().stream().anyMatch(o -> o.contains("*") || o.startsWith("http://"))) {
            out.add("ALLOWED_ORIGINS must list your https:// web addresses only (no wildcards, no http://)");
        }
        if (p.web() == null || p.web().baseUrl() == null || !p.web().baseUrl().startsWith("https://")) out.add("WEB_BASE_URL must be your public https:// address");
        if (p.auth() != null && !p.auth().requireEmailVerification()) out.add("REQUIRE_EMAIL_VERIFICATION must be true");
        if (p.storage() == null || !"s3".equals(p.storage().type())) out.add("STORAGE_TYPE must be s3 (encrypted private bucket), not local disk");
        if (p.scanning() == null || !"clamav".equals(p.scanning().type())) out.add("SCANNER_TYPE must be clamav — uploads must be virus-scanned");
        if (p.mail() == null || !"smtp".equals(p.mail().transport())) out.add("MAIL_TRANSPORT must be smtp with a real provider");
        if (p.payments() != null && p.payments().sandbox() != null && p.payments().sandbox().enabled()) out.add("PAYMENT_SANDBOX_ENABLED must be false");
        if (p.ai() != null && p.ai().demoEnabled()) out.add("AI_DEMO_ENABLED must be false (the demo assistant is not an AI model)");
        if (p.medications() != null && p.medications().seedDemo()) out.add("MEDICATIONS_SEED_DEMO must be false — import licensed drug data instead");
        if (p.platform() == null || !p.platform().requireMfa()) out.add("PLATFORM_ADMIN_REQUIRE_MFA must be true");
        if (managementPort == null || managementPort.isBlank() || managementPort.equals(serverPort)) {
            out.add("MANAGEMENT_PORT must differ from the public port so metrics stay internal");
        }
        return out;
    }

    private static boolean looksLikePlaceholder(String s) {
        String l = s.toLowerCase(Locale.ROOT);
        return l.isBlank() || l.contains("change") || l.contains("dev-") || l.contains("example") || l.contains("secret123") || l.contains("test");
    }
}
