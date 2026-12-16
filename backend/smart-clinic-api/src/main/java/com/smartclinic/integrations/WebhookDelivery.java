package com.smartclinic.integrations;

import lombok.Getter;
import lombok.Setter;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.index.CompoundIndex;
import org.springframework.data.mongodb.core.index.Indexed;
import org.springframework.data.mongodb.core.mapping.Document;

import java.time.Instant;

/** One event sent (or being sent) to one webhook. Kept 30 days. */
@Getter
@Setter
@Document("webhook_deliveries")
@CompoundIndex(name = "endpoint_time", def = "{'endpointId': 1, 'createdAt': -1}")
public class WebhookDelivery {
    public enum Status { PENDING, DELIVERED, FAILED }

    @Id
    private String id;
    private String endpointId;
    private String clinicId;
    private String event;
    private String body;
    private Status status = Status.PENDING;
    private int attempts;
    private Integer responseCode;
    private String error;
    private Instant createdAt;
    private Instant deliveredAt;
    @Indexed(expireAfter = "30d")
    private Instant expireAt;
}
