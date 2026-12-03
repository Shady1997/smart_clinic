package com.smartclinic.identity.domain;

import lombok.Getter;
import lombok.Setter;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.index.Indexed;
import org.springframework.data.mongodb.core.mapping.Document;

import java.time.Instant;

/**
 * Rotating refresh tokens grouped into a family per login. Reusing a rotated
 * token revokes the whole family (token theft detection).
 */
@Getter
@Setter
@Document("refresh_tokens")
public class RefreshToken {
    @Id
    private String id;
    @Indexed(unique = true)
    private String tokenHash;
    @Indexed
    private String familyId;
    @Indexed
    private String userId;
    private Instant issuedAt;
    @Indexed(expireAfterSeconds = 0)
    private Instant expiresAt;
    private Instant rotatedAt;
    private Instant revokedAt;
    private String userAgent;
    /** Whether this session family completed two-step verification; carried into new access tokens on refresh. */
    private boolean mfaVerified;
}
