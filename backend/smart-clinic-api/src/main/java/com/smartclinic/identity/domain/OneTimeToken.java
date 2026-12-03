package com.smartclinic.identity.domain;

import lombok.Getter;
import lombok.Setter;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.index.Indexed;
import org.springframework.data.mongodb.core.mapping.Document;

import java.time.Instant;

/** Email verification and password reset tokens. Only the hash is stored; TTL index cleans them up. */
@Getter
@Setter
@Document("one_time_tokens")
public class OneTimeToken {
    public enum Purpose { EMAIL_VERIFICATION, PASSWORD_RESET }

    @Id
    private String id;
    @Indexed(unique = true)
    private String tokenHash;
    private String userId;
    private Purpose purpose;
    @Indexed(expireAfterSeconds = 0)
    private Instant expiresAt;
    private Instant usedAt;
}
