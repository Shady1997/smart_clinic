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

/** An address another system gave us to be told when things happen at the clinic. Requests are signed with the secret. */
@Getter
@Setter
@Document("webhook_endpoints")
public class WebhookEndpoint extends BaseDocument {
    private String organizationId;
    @Indexed
    private String clinicId;
    private String name;
    private String url;
    private List<String> events = new ArrayList<>();
    /** Encrypted signing secret. */
    @JsonIgnore
    private String secretEncrypted;
    private boolean active = true;
    private int consecutiveFailures;
    private String disabledReason;
    private Instant lastDeliveryAt;
    private Integer lastStatus;
}
