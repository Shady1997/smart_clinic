package com.smartclinic.identity.service;

import com.smartclinic.audit.AuditOutcome;
import com.smartclinic.audit.AuditService;
import com.smartclinic.common.crypto.Tokens;
import com.smartclinic.common.ratelimit.AttemptLimiter;
import com.smartclinic.identity.mfa.MfaService;
import com.smartclinic.common.error.BusinessException;
import com.smartclinic.common.error.ErrorCode;
import com.smartclinic.config.AppProperties;
import com.smartclinic.identity.domain.*;
import com.smartclinic.identity.repo.OneTimeTokenRepository;
import com.smartclinic.identity.repo.PlatformUserRepository;
import com.smartclinic.identity.repo.RefreshTokenRepository;
import com.smartclinic.notifications.email.EmailService;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.time.Instant;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

@Service
public class AuthService {
    public record TokenPair(String accessToken, long expiresIn, String refreshToken) {}

    /** Either tokens, or (when two-step verification is on) a challenge to complete at /auth/mfa/verify. */
    public record LoginResult(TokenPair tokens, String mfaChallengeToken) {
        public boolean mfaRequired() { return mfaChallengeToken != null; }
    }

    private final PlatformUserRepository users;
    private final RefreshTokenRepository refreshTokens;
    private final OneTimeTokenRepository oneTimeTokens;
    private final PasswordEncoder encoder;
    private final JwtService jwt;
    private final AttemptLimiter limiter;
    private final MfaService mfa;
    private final EmailService email;
    private final AuditService audit;
    private final AppProperties props;
    /** Used to equalize timing when the account does not exist. */
    private final String dummyHash;

    public AuthService(PlatformUserRepository users, RefreshTokenRepository refreshTokens,
                       OneTimeTokenRepository oneTimeTokens, PasswordEncoder encoder, JwtService jwt,
                       AttemptLimiter limiter, MfaService mfa, EmailService email, AuditService audit, AppProperties props) {
        this.users = users;
        this.refreshTokens = refreshTokens;
        this.oneTimeTokens = oneTimeTokens;
        this.encoder = encoder;
        this.jwt = jwt;
        this.limiter = limiter;
        this.mfa = mfa;
        this.email = email;
        this.audit = audit;
        this.props = props;
        this.dummyHash = encoder.encode(UUID.randomUUID().toString());
    }

    static String normalize(String email) { return email.trim().toLowerCase(Locale.ROOT); }

    public PlatformUser register(String rawEmail, String password, String displayName, String phone,
                                 UserType type, String language) {
        if (type == UserType.PLATFORM_ADMIN || type == UserType.STAFF) {
            // Staff join through invitations; admins are provisioned out of band.
            throw new BusinessException(ErrorCode.VALIDATION_FAILED, "This account type cannot self-register.");
        }
        String em = normalize(rawEmail);
        if (users.existsByEmail(em)) {
            throw new BusinessException(ErrorCode.EMAIL_ALREADY_REGISTERED, "An account with this email already exists.");
        }
        var u = new PlatformUser();
        u.setEmail(em);
        u.setPasswordHash(encoder.encode(password));
        u.setDisplayName(displayName.trim());
        u.setPhone(phone);
        u.setUserType(type);
        u.setPreferredLanguage(language == null ? "ar" : language);
        boolean verify = props.auth().requireEmailVerification();
        u.setEmailVerified(!verify);
        u.setStatus(verify ? UserStatus.PENDING_VERIFICATION : UserStatus.ACTIVE);
        u = users.save(u);

        if (verify) {
            String token = createOneTimeToken(u.getId(), OneTimeToken.Purpose.EMAIL_VERIFICATION, Duration.ofHours(24));
            email.send(em, "verify-email", u.getPreferredLanguage(), Map.of("name", u.getDisplayName(),
                    "link", props.web().baseUrl() + "/verify-email?token=" + token));
        }
        audit.recordAs(u.getId(), "USER_REGISTERED", "PlatformUser", u.getId(), AuditOutcome.SUCCESS, Map.of());
        return u;
    }

    public void verifyEmail(String token) {
        var ott = consume(token, OneTimeToken.Purpose.EMAIL_VERIFICATION);
        var u = users.findById(ott.getUserId())
                .orElseThrow(() -> new BusinessException(ErrorCode.INVALID_TOKEN, "This link is invalid or has expired."));
        u.setEmailVerified(true);
        if (u.getStatus() == UserStatus.PENDING_VERIFICATION) u.setStatus(UserStatus.ACTIVE);
        users.save(u);
        audit.recordAs(u.getId(), "EMAIL_VERIFIED", "PlatformUser", u.getId(), AuditOutcome.SUCCESS, Map.of());
    }

    /** Lets an organization that signs in through its identity provider turn off password sign-in for its staff. */
    public interface PasswordLoginPolicy { boolean passwordAllowed(PlatformUser user); }

    private PasswordLoginPolicy passwordPolicy;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    void setPasswordPolicy(PasswordLoginPolicy p) { this.passwordPolicy = p; }

    /** Single sign-on: the identity provider has already checked who the person is. */
    public TokenPair completeSsoLogin(PlatformUser user, boolean mfaVerified, String userAgent) {
        if (user.getStatus() != UserStatus.ACTIVE) {
            throw new BusinessException(ErrorCode.ACCOUNT_SUSPENDED, "This account is not active. Contact support.");
        }
        audit.recordAs(user.getId(), "LOGIN_SSO", "PlatformUser", user.getId(), AuditOutcome.SUCCESS, Map.of("mfa", mfaVerified));
        return completeLogin(user, mfaVerified, userAgent);
    }

    public LoginResult login(String rawEmail, String password, String userAgent) {
        String em = normalize(rawEmail);
        String limitKey = "login:" + em;
        int max = props.auth().loginMaxAttempts();
        if (limiter.isBlocked(limitKey, max)) {
            audit.recordAs(null, "LOGIN", "PlatformUser", null, AuditOutcome.DENIED, Map.of("reason", "LOCKED"));
            throw new BusinessException(ErrorCode.ACCOUNT_LOCKED, "Too many failed attempts. Try again later.");
        }
        var user = users.findByEmail(em).orElse(null);
        boolean ok = encoder.matches(password, user == null ? dummyHash : user.getPasswordHash());
        if (user == null || !ok) {
            limiter.recordFailure(limitKey, props.auth().loginLockout());
            audit.recordAs(user == null ? null : user.getId(), "LOGIN", "PlatformUser",
                    user == null ? null : user.getId(), AuditOutcome.FAILURE, Map.of());
            throw new BusinessException(ErrorCode.INVALID_CREDENTIALS, "Email or password is incorrect.");
        }
        if (user.getStatus() == UserStatus.SUSPENDED || user.getStatus() == UserStatus.DEACTIVATED) {
            throw new BusinessException(ErrorCode.ACCOUNT_SUSPENDED, "This account is not active. Contact support.");
        }
        if (props.auth().requireEmailVerification() && !user.isEmailVerified()) {
            throw new BusinessException(ErrorCode.EMAIL_NOT_VERIFIED, "Verify your email before signing in.");
        }
        limiter.reset(limitKey);
        if (passwordPolicy != null && !user.isPlatformAdmin() && !passwordPolicy.passwordAllowed(user)) {
            audit.recordAs(user.getId(), "LOGIN", "PlatformUser", user.getId(), AuditOutcome.DENIED, Map.of("reason", "SSO_REQUIRED"));
            throw new BusinessException(ErrorCode.PERMISSION_DENIED, "Your organization signs in with single sign-on. Use \"Sign in with your organization\".");
        }
        if (user.isMfaEnabled()) {
            audit.recordAs(user.getId(), "LOGIN_PASSWORD_STEP", "PlatformUser", user.getId(), AuditOutcome.SUCCESS, Map.of());
            return new LoginResult(null, jwt.issueMfaChallenge(user.getId()));
        }
        return new LoginResult(completeLogin(user, false, userAgent), null);
    }

    /** Second step of sign-in: a TOTP or recovery code against a valid challenge token. */
    public TokenPair verifyMfa(String challengeToken, String code, String userAgent) {
        String userId = jwt.parseMfaChallenge(challengeToken).orElseThrow(this::invalidSession);
        String limitKey = "mfa:" + userId;
        if (limiter.isBlocked(limitKey, 5)) {
            throw new BusinessException(ErrorCode.ACCOUNT_LOCKED, "Too many wrong codes. Try again in 15 minutes.");
        }
        var user = users.findById(userId).filter(u -> u.getStatus() == UserStatus.ACTIVE && u.isMfaEnabled())
                .orElseThrow(this::invalidSession);
        if (!mfa.verify(user, code)) {
            limiter.recordFailure(limitKey, Duration.ofMinutes(15));
            audit.recordAs(userId, "LOGIN_MFA_STEP", "PlatformUser", userId, AuditOutcome.FAILURE, Map.of());
            throw new BusinessException(ErrorCode.MFA_INVALID_CODE, "That code didn't work. Enter the current code from your app.");
        }
        limiter.reset(limitKey);
        return completeLogin(user, true, userAgent);
    }

    private TokenPair completeLogin(PlatformUser user, boolean mfaVerified, String userAgent) {
        user.setLastLoginAt(Instant.now());
        users.save(user);
        audit.recordAs(user.getId(), "LOGIN", "PlatformUser", user.getId(), AuditOutcome.SUCCESS,
                Map.of("mfa", mfaVerified));
        return issue(user, UUID.randomUUID().toString(), userAgent, mfaVerified);
    }

    public TokenPair refresh(String rawToken, String userAgent) {
        if (rawToken == null) throw invalidSession();
        var rt = refreshTokens.findByTokenHash(Tokens.sha256(rawToken)).orElseThrow(this::invalidSession);
        if (rt.getRevokedAt() != null || rt.getRotatedAt() != null) {
            // Reuse of an old token: assume theft and kill the whole session family.
            revokeFamily(rt.getFamilyId());
            audit.recordAs(rt.getUserId(), "REFRESH_TOKEN_REUSE", "RefreshToken", rt.getId(),
                    AuditOutcome.DENIED, Map.of());
            throw invalidSession();
        }
        if (rt.getExpiresAt().isBefore(Instant.now())) throw invalidSession();
        var user = users.findById(rt.getUserId()).orElseThrow(this::invalidSession);
        if (user.getStatus() != UserStatus.ACTIVE) throw invalidSession();
        rt.setRotatedAt(Instant.now());
        refreshTokens.save(rt);
        // A session that skipped MFA must not inherit an "mfa" claim if MFA was turned on meanwhile.
        return issue(user, rt.getFamilyId(), userAgent, rt.isMfaVerified() && user.isMfaEnabled());
    }

    /**
     * After the user proves possession of their authenticator (enabling MFA), mark the current
     * session family as MFA-verified and return a fresh access token carrying the claim.
     */
    public String elevateSession(String rawRefreshToken, String userId) {
        if (rawRefreshToken == null) throw invalidSession();
        var rt = refreshTokens.findByTokenHash(Tokens.sha256(rawRefreshToken))
                .filter(t -> t.getUserId().equals(userId) && t.getRevokedAt() == null && t.getRotatedAt() == null)
                .orElseThrow(this::invalidSession);
        refreshTokens.findByFamilyId(rt.getFamilyId()).forEach(t -> {
            t.setMfaVerified(true);
            refreshTokens.save(t);
        });
        var user = users.findById(userId).orElseThrow(this::invalidSession);
        return jwt.issueAccessToken(user.getId(), user.getEmail(), user.isPlatformAdmin(), true);
    }

    public void logout(String rawToken) {
        if (rawToken == null) return;
        refreshTokens.findByTokenHash(Tokens.sha256(rawToken)).ifPresent(rt -> {
            revokeFamily(rt.getFamilyId());
            audit.recordAs(rt.getUserId(), "LOGOUT", "PlatformUser", rt.getUserId(), AuditOutcome.SUCCESS, Map.of());
        });
    }

    /** Always succeeds from the caller's view so the endpoint cannot be used to enumerate accounts. */
    public void forgotPassword(String rawEmail) {
        users.findByEmail(normalize(rawEmail)).ifPresent(u -> {
            String token = createOneTimeToken(u.getId(), OneTimeToken.Purpose.PASSWORD_RESET, Duration.ofMinutes(30));
            email.send(u.getEmail(), "reset-password", u.getPreferredLanguage(), Map.of("name", u.getDisplayName(),
                    "link", props.web().baseUrl() + "/reset-password?token=" + token));
        });
    }

    public void resetPassword(String token, String newPassword) {
        var ott = consume(token, OneTimeToken.Purpose.PASSWORD_RESET);
        var u = users.findById(ott.getUserId()).orElseThrow(this::invalidSession);
        u.setPasswordHash(encoder.encode(newPassword));
        users.save(u);
        refreshTokens.findByUserIdAndRevokedAtIsNull(u.getId()).forEach(rt -> {
            rt.setRevokedAt(Instant.now());
            refreshTokens.save(rt);
        });
        audit.recordAs(u.getId(), "PASSWORD_RESET", "PlatformUser", u.getId(), AuditOutcome.SUCCESS, Map.of());
    }

    private TokenPair issue(PlatformUser user, String familyId, String userAgent, boolean mfaVerified) {
        String raw = Tokens.newToken();
        var rt = new RefreshToken();
        rt.setTokenHash(Tokens.sha256(raw));
        rt.setFamilyId(familyId);
        rt.setUserId(user.getId());
        rt.setIssuedAt(Instant.now());
        rt.setExpiresAt(Instant.now().plus(props.security().refreshTokenTtl()));
        rt.setUserAgent(userAgent == null ? null : userAgent.substring(0, Math.min(200, userAgent.length())));
        rt.setMfaVerified(mfaVerified);
        refreshTokens.save(rt);
        return new TokenPair(jwt.issueAccessToken(user.getId(), user.getEmail(), user.isPlatformAdmin(), mfaVerified),
                jwt.accessTtlSeconds(), raw);
    }

    private void revokeFamily(String familyId) {
        refreshTokens.findByFamilyId(familyId).forEach(t -> {
            if (t.getRevokedAt() == null) {
                t.setRevokedAt(Instant.now());
                refreshTokens.save(t);
            }
        });
    }

    private String createOneTimeToken(String userId, OneTimeToken.Purpose purpose, Duration ttl) {
        String raw = Tokens.newToken();
        var t = new OneTimeToken();
        t.setTokenHash(Tokens.sha256(raw));
        t.setUserId(userId);
        t.setPurpose(purpose);
        t.setExpiresAt(Instant.now().plus(ttl));
        oneTimeTokens.save(t);
        return raw;
    }

    private OneTimeToken consume(String raw, OneTimeToken.Purpose purpose) {
        var t = oneTimeTokens.findByTokenHash(Tokens.sha256(raw))
                .filter(x -> x.getPurpose() == purpose && x.getUsedAt() == null
                        && x.getExpiresAt().isAfter(Instant.now()))
                .orElseThrow(() -> new BusinessException(ErrorCode.INVALID_TOKEN, "This link is invalid or has expired."));
        t.setUsedAt(Instant.now());
        oneTimeTokens.save(t);
        return t;
    }

    private BusinessException invalidSession() {
        return new BusinessException(ErrorCode.INVALID_TOKEN, "Your session has ended. Sign in again.");
    }

    /** The signed-in person edits their own name, mobile number and language. A blank phone removes it. */
    public com.smartclinic.identity.domain.PlatformUser updateProfile(String userId, String displayName, String phone, String language) {
        var u = users.findById(userId).orElseThrow(() -> new BusinessException(ErrorCode.UNAUTHENTICATED, "Sign in to continue."));
        if (displayName != null && !displayName.isBlank()) u.setDisplayName(displayName.strip());
        u.setPhone(normalizePhone(phone));
        if (language != null && language.matches("ar|en")) u.setPreferredLanguage(language);
        u = users.save(u);
        audit.recordAs(userId, "USER_PROFILE_UPDATED", "PlatformUser", userId, AuditOutcome.SUCCESS, Map.of());
        return u;
    }

    /** "+20 100 123 4567", "0020-100…" or Arabic-Indic digits → "+201001234567"; blank → null. */
    public static String normalizePhone(String phone) {
        if (phone == null || phone.isBlank()) return null;
        String p = com.smartclinic.common.model.Digits.toAscii(phone.strip()).replaceAll("[\\s\\-().]", "");
        if (p.startsWith("00")) p = "+" + p.substring(2);
        if (!p.matches("^\\+[1-9]\\d{6,14}$")) {
            throw new BusinessException(ErrorCode.VALIDATION_FAILED, "Use international format, e.g. +201001234567");
        }
        return p;
    }
}
