package com.smartclinic.identity.sso;

import lombok.Getter;
import lombok.Setter;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.index.Indexed;
import org.springframework.data.mongodb.core.mapping.Document;

import java.time.Instant;

/** One sign-in in progress (10 minutes): what we sent to the identity provider, to check what comes back. */
@Getter
@Setter
@Document("sso_states")
public class SsoState {
    @Id
    private String stateHash;
    private String organizationId;
    private String nonce;
    private String codeVerifier;
    private String browserHash;
    @Indexed(expireAfter = "0s")
    private Instant expiresAt;
}
