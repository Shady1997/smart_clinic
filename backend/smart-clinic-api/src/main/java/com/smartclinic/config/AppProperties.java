package com.smartclinic.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.time.Duration;
import java.util.List;

@ConfigurationProperties(prefix = "app")
public record AppProperties(Security security, Auth auth, Web web, Storage storage, Scanning scanning, Extraction extraction, Jobs jobs, Mail mail, Notifications notifications, Payments payments, Medications medications, Ai ai, Platform platform, Production production, RateLimit rateLimit) {

    public record Security(String jwtSecret, Duration accessTokenTtl, Duration refreshTokenTtl,
                           boolean refreshCookieSecure, String fieldEncryptionKey, String identityHmacKey,
                           List<String> allowedOrigins) {}

    public record Auth(boolean requireEmailVerification, int loginMaxAttempts, Duration loginLockout) {}

    public record Web(String baseUrl) {}

    public record Payments(Duration checkoutExpiry, Sandbox sandbox, Stripe stripe, Paymob paymob) {
        public record Sandbox(boolean enabled, String secret) {}
        public record Stripe(boolean enabled, String secretKey, String webhookSecret) {}
        public record Paymob(boolean enabled, String apiBase, String secretKey, String publicKey, String hmacSecret, String integrationIds) {}
    }

    public record Production(boolean allowUnsafe) {}

    public record RateLimit(int authPerMinute, int webhookPerMinute, boolean trustForwardedFor) {}

    public record Platform(java.util.List<String> adminEmails, boolean requireMfa) {}

    public record Ai(Internal internal, External external, boolean demoEnabled, Duration timeout, int requestsPerHour) {
        public record Internal(boolean enabled, String baseUrl, String apiKey, String model) {}
        public record External(boolean enabled, String apiKey, String model, String baseUrl) {}
    }

    public record Medications(boolean seedDemo, int currentMedicationDays) {}

    public record Mail(String transport, String from) {}

    public record Notifications(int reminderHoursBefore) {}

    public record Jobs(boolean workerEnabled, Duration pollInterval) {}

    public record Scanning(String type, String clamavHost, int clamavPort, Duration timeout) {}

    public record Extraction(boolean enabled, String tesseractCommand, String languages, int maxPages, Duration timeout) {}

    public record Storage(String type, String localRoot, S3 s3) {
        public record S3(String endpoint, String region, String bucket, String accessKey, String secretKey,
                         boolean pathStyle, boolean createBucket) {}
    }
}
