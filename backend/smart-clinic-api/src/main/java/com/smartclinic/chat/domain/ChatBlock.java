package com.smartclinic.chat.domain;

import lombok.Getter;
import lombok.Setter;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.index.CompoundIndex;
import org.springframework.data.mongodb.core.mapping.Document;

import java.time.Instant;

/** Stored separately from sessions so it's enforced (and auditable) even when no session exists. */
@Getter
@Setter
@Document("chat_blocks")
@CompoundIndex(name = "clinic_doctor_patient", def = "{'clinicId': 1, 'doctorId': 1, 'patientId': 1, 'active': 1}")
public class ChatBlock {
    @Id
    private String id;
    private String organizationId;
    private String clinicId;
    private String doctorId;
    private String patientId;
    private String reason;
    private boolean active = true;
    private String createdBy;
    private Instant createdAt;
    private String liftedBy;
    private Instant liftedAt;
}
