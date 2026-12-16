package com.smartclinic.integrations;

import com.smartclinic.common.model.BaseDocument;
import com.fasterxml.jackson.annotation.JsonIgnore;
import lombok.Getter;
import lombok.Setter;
import org.springframework.data.mongodb.core.index.Indexed;
import org.springframework.data.mongodb.core.mapping.Document;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

/**
 * A key another system uses to call the integration API and the FHIR API for one clinic. Only a SHA-256 hash of
 * the key is stored; the key itself is shown once, when it is created.
 */
@Getter
@Setter
@Document("api_keys")
public class ApiKey extends BaseDocument {
    private String organizationId;
    private String clinicId;
    private String name;
    /** First characters, shown in the list so people can tell keys apart. */
    private String prefix;
    @Indexed(unique = true)
    @JsonIgnore
    private String keyHash;
    private List<String> scopes = new ArrayList<>();
    /** Optional: only these addresses may use the key (exact IPs). */
    private List<String> allowedIps = new ArrayList<>();
    private int perMinute = 600;
    private Instant expiresAt;
    private Instant revokedAt;
    private String revokedBy;
    private Instant lastUsedAt;
    private String lastUsedIp;
    private String createdByName;
}
