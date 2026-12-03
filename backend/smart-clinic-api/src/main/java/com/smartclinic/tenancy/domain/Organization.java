package com.smartclinic.tenancy.domain;

import com.smartclinic.common.model.BaseDocument;
import lombok.Getter;
import lombok.Setter;
import org.springframework.data.mongodb.core.index.Indexed;
import org.springframework.data.mongodb.core.mapping.Document;

@Getter
@Setter
@Document("organizations")
public class Organization extends BaseDocument {
    private String name;
    @Indexed(unique = true)
    private String slug;
    private OrganizationType type;
    private String countryCode;
    private String defaultCurrency;
    private String defaultLanguage;
    private String timezone;
    private OrganizationStatus status = OrganizationStatus.ACTIVE;
    private String ownerUserId;
    private String subscriptionId;
    private Settings settings = new Settings();

    @Getter
    @Setter
    public static class Settings {
        private boolean allowPatientSelfRegistration = true;
        private boolean requirePatientVerification = true;
        /** Off until the AI module, provider contracts and clinical validation are in place. */
        private boolean aiEnabled = false;
        /** Allows sending de-identified data to external AI providers (patients must also consent). */
        private boolean allowExternalAi = false;
        private boolean allowCrossClinicAccess = false;
        /** When true, members must have completed two-step verification in this session to open the workspace. */
        private boolean requireMfa = false;
    }
}
