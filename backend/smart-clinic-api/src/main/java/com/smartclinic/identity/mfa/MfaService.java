package com.smartclinic.identity.mfa;

import com.smartclinic.audit.AuditOutcome;
import com.smartclinic.audit.AuditService;
import com.smartclinic.common.crypto.FieldEncryptor;
import com.smartclinic.common.crypto.Tokens;
import com.smartclinic.common.error.BusinessException;
import com.smartclinic.common.error.ErrorCode;
import com.smartclinic.identity.domain.PlatformUser;
import com.smartclinic.identity.repo.PlatformUserRepository;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.time.Instant;
import java.util.*;

/** Two-step verification with TOTP and single-use recovery codes (SC-016). */
@Service
public class MfaService {
    public record SetupResponse(String secret, String otpauthUri) {}

    private static final String ISSUER = "Smart Clinic";
    private static final int RECOVERY_CODES = 10;
    private static final String RECOVERY_ALPHABET = "abcdefghjkmnpqrstuvwxyz23456789";
    private static final SecureRandom RANDOM = new SecureRandom();

    private final PlatformUserRepository users;
    private final FieldEncryptor crypto;
    private final PasswordEncoder encoder;
    private final AuditService audit;

    public MfaService(PlatformUserRepository users, FieldEncryptor crypto, PasswordEncoder encoder, AuditService audit) {
        this.users = users;
        this.crypto = crypto;
        this.encoder = encoder;
        this.audit = audit;
    }

    public SetupResponse beginSetup(String userId) {
        var u = load(userId);
        if (u.isMfaEnabled()) throw new BusinessException(ErrorCode.MFA_ALREADY_ENABLED, "Two-step verification is already on.");
        String secret = Totp.newSecret();
        u.setMfaPendingSecretEncrypted(crypto.encrypt(secret));
        users.save(u);
        String label = URLEncoder.encode(ISSUER + ":" + u.getEmail(), StandardCharsets.UTF_8).replace("+", "%20");
        String uri = "otpauth://totp/" + label + "?secret=" + secret
                + "&issuer=" + URLEncoder.encode(ISSUER, StandardCharsets.UTF_8).replace("+", "%20")
                + "&algorithm=SHA1&digits=" + Totp.DIGITS + "&period=" + Totp.PERIOD_SECONDS;
        return new SetupResponse(secret, uri);
    }

    /** Confirms the authenticator works, turns MFA on and returns recovery codes (shown once). */
    public List<String> enable(String userId, String code) {
        var u = load(userId);
        if (u.isMfaEnabled()) throw new BusinessException(ErrorCode.MFA_ALREADY_ENABLED, "Two-step verification is already on.");
        if (u.getMfaPendingSecretEncrypted() == null) {
            throw new BusinessException(ErrorCode.MFA_SETUP_NOT_STARTED, "Start setup again to get a new code.");
        }
        String secret = crypto.decrypt(u.getMfaPendingSecretEncrypted());
        long step = Totp.verify(secret, code, Instant.now().getEpochSecond(), 1)
                .orElseThrow(MfaService::invalidCode);
        u.setMfaSecretEncrypted(u.getMfaPendingSecretEncrypted());
        u.setMfaPendingSecretEncrypted(null);
        u.setMfaLastUsedStep(step);
        u.setMfaEnabled(true);
        u.setMfaEnabledAt(Instant.now());
        List<String> codes = newRecoveryCodes(u);
        users.save(u);
        audit.recordAs(userId, "MFA_ENABLED", "PlatformUser", userId, AuditOutcome.SUCCESS, Map.of());
        return codes;
    }

    public void disable(String userId, String password, String code) {
        var u = load(userId);
        if (!u.isMfaEnabled()) throw new BusinessException(ErrorCode.MFA_NOT_ENABLED, "Two-step verification is already off.");
        if (!encoder.matches(password, u.getPasswordHash())) {
            throw new BusinessException(ErrorCode.INVALID_CREDENTIALS, "Password is incorrect.");
        }
        if (!verify(u, code)) throw invalidCode();
        u.setMfaEnabled(false);
        u.setMfaSecretEncrypted(null);
        u.setMfaLastUsedStep(null);
        u.setMfaRecoveryCodeHashes(new ArrayList<>());
        u.setMfaEnabledAt(null);
        users.save(u);
        audit.recordAs(userId, "MFA_DISABLED", "PlatformUser", userId, AuditOutcome.SUCCESS, Map.of());
    }

    public List<String> regenerateRecoveryCodes(String userId, String code) {
        var u = load(userId);
        if (!u.isMfaEnabled()) throw new BusinessException(ErrorCode.MFA_NOT_ENABLED, "Turn on two-step verification first.");
        if (!verify(u, code)) throw invalidCode();
        List<String> codes = newRecoveryCodes(u);
        users.save(u);
        audit.recordAs(userId, "MFA_RECOVERY_CODES_REGENERATED", "PlatformUser", userId, AuditOutcome.SUCCESS, Map.of());
        return codes;
    }

    public boolean isEnabled(String userId) {
        return load(userId).isMfaEnabled();
    }

    public int remainingRecoveryCodes(String userId) {
        return load(userId).getMfaRecoveryCodeHashes().size();
    }

    /**
     * Accepts a current TOTP code (each time step only once) or an unused recovery code,
     * which is consumed. Persists the user when state changes.
     */
    public boolean verify(PlatformUser u, String input) {
        if (input == null || u.getMfaSecretEncrypted() == null) return false;
        String code = input.trim().replace(" ", "");
        if (code.matches("^\\d{6}$")) {
            var step = Totp.verify(crypto.decrypt(u.getMfaSecretEncrypted()), code, Instant.now().getEpochSecond(), 1);
            if (step.isEmpty()) return false;
            if (u.getMfaLastUsedStep() != null && step.getAsLong() <= u.getMfaLastUsedStep()) return false;
            u.setMfaLastUsedStep(step.getAsLong());
            users.save(u);
            return true;
        }
        String hash = Tokens.sha256(code.toLowerCase(Locale.ROOT).replace("-", ""));
        if (u.getMfaRecoveryCodeHashes().remove(hash)) {
            users.save(u);
            audit.recordAs(u.getId(), "MFA_RECOVERY_CODE_USED", "PlatformUser", u.getId(), AuditOutcome.SUCCESS,
                    Map.of("remaining", u.getMfaRecoveryCodeHashes().size()));
            return true;
        }
        return false;
    }

    private List<String> newRecoveryCodes(PlatformUser u) {
        List<String> plain = new ArrayList<>();
        List<String> hashes = new ArrayList<>();
        for (int i = 0; i < RECOVERY_CODES; i++) {
            StringBuilder b = new StringBuilder();
            for (int j = 0; j < 10; j++) {
                if (j == 5) b.append('-');
                b.append(RECOVERY_ALPHABET.charAt(RANDOM.nextInt(RECOVERY_ALPHABET.length())));
            }
            plain.add(b.toString());
            hashes.add(Tokens.sha256(b.toString().replace("-", "")));
        }
        u.setMfaRecoveryCodeHashes(hashes);
        return plain;
    }

    private PlatformUser load(String userId) {
        return users.findById(userId)
                .orElseThrow(() -> new BusinessException(ErrorCode.UNAUTHENTICATED, "Sign in to continue."));
    }

    private static BusinessException invalidCode() {
        return new BusinessException(ErrorCode.MFA_INVALID_CODE, "That code didn't work. Enter the current code from your app.");
    }
}
