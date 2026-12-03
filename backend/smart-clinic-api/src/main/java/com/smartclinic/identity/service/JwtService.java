package com.smartclinic.identity.service;

import com.smartclinic.config.AppProperties;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.JwtException;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import org.springframework.stereotype.Service;

import javax.crypto.SecretKey;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.Date;
import java.util.Optional;
import java.util.UUID;

/**
 * Two token types, distinguished by the "typ" claim so one can never be used as the other:
 *  - access: short-lived API token. Deliberately has NO organization, clinic or permission
 *    claims; tenant authority is resolved server-side on every request.
 *  - mfa_challenge: 5-minute token proving the password step passed; only accepted by /auth/mfa/verify.
 */
@Service
public class JwtService {
    private static final String ISSUER = "smart-clinic";
    private static final String TYP_ACCESS = "access";
    private static final String TYP_MFA = "mfa_challenge";
    private static final Duration MFA_CHALLENGE_TTL = Duration.ofMinutes(5);
    private final SecretKey key;
    private final AppProperties props;

    public JwtService(AppProperties props) {
        this.props = props;
        String secret = props.security().jwtSecret();
        if (secret == null || secret.getBytes(StandardCharsets.UTF_8).length < 32) {
            throw new IllegalStateException("JWT_SECRET must be configured with at least 32 bytes (for local development, run with the \"dev\" profile: -Dspring.profiles.active=dev)");
        }
        this.key = Keys.hmacShaKeyFor(secret.getBytes(StandardCharsets.UTF_8));
    }

    public String issueAccessToken(String userId, String email, boolean platformAdmin, boolean mfa) {
        Instant now = Instant.now();
        return Jwts.builder()
                .id(UUID.randomUUID().toString())
                .issuer(ISSUER)
                .subject(userId)
                .claim("typ", TYP_ACCESS)
                .claim("email", email)
                .claim("pa", platformAdmin)
                .claim("mfa", mfa)
                .issuedAt(Date.from(now))
                .expiration(Date.from(now.plus(props.security().accessTokenTtl())))
                .signWith(key)
                .compact();
    }

    public String issueMfaChallenge(String userId) {
        Instant now = Instant.now();
        return Jwts.builder()
                .id(UUID.randomUUID().toString())
                .issuer(ISSUER)
                .subject(userId)
                .claim("typ", TYP_MFA)
                .issuedAt(Date.from(now))
                .expiration(Date.from(now.plus(MFA_CHALLENGE_TTL)))
                .signWith(key)
                .compact();
    }

    public Optional<AuthUser> parse(String token) {
        return claims(token, TYP_ACCESS).map(c -> new AuthUser(c.getSubject(), c.get("email", String.class),
                Boolean.TRUE.equals(c.get("pa", Boolean.class)), Boolean.TRUE.equals(c.get("mfa", Boolean.class))));
    }

    /** @return the user id if the challenge token is valid and unexpired. */
    public Optional<String> parseMfaChallenge(String token) {
        return claims(token, TYP_MFA).map(Claims::getSubject);
    }

    private Optional<Claims> claims(String token, String expectedType) {
        try {
            Claims c = Jwts.parser().verifyWith(key).requireIssuer(ISSUER).build()
                    .parseSignedClaims(token).getPayload();
            return expectedType.equals(c.get("typ", String.class)) ? Optional.of(c) : Optional.empty();
        } catch (JwtException | IllegalArgumentException e) {
            return Optional.empty();
        }
    }

    public long accessTtlSeconds() {
        return props.security().accessTokenTtl().toSeconds();
    }
}
