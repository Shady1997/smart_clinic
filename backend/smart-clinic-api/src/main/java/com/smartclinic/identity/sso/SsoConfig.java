package com.smartclinic.identity.sso;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.smartclinic.common.model.BaseDocument;
import lombok.Getter;
import lombok.Setter;
import org.springframework.data.mongodb.core.index.Indexed;
import org.springframework.data.mongodb.core.mapping.Document;

import java.util.ArrayList;
import java.util.List;

/** An organization's single sign-on through its own identity provider (OpenID Connect: Keycloak, Microsoft Entra, Google…). */
@Getter
@Setter
@Document("sso_configs")
public class SsoConfig extends BaseDocument {
    @Indexed(unique = true)
    private String organizationId;
    private boolean enabled;
    private String issuer;
    private String clientId;
    @JsonIgnore
    private String clientSecretEncrypted;
    /** People with these email domains see "Sign in with your organization". */
    @Indexed
    private List<String> emailDomains = new ArrayList<>();
    /** The identity provider already asks for a second factor, so its sign-ins count as two-step verified. */
    private boolean trustIdpMfa;
    /** Staff of this organization can't use a password any more (platform admins excepted). */
    private boolean requireSso;
    private String buttonLabel;

    public boolean hasSecret() { return clientSecretEncrypted != null; }
}
