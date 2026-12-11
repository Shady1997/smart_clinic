package com.smartclinic.tenancy.domain;

import com.smartclinic.common.model.BaseDocument;
import lombok.Getter;
import lombok.Setter;
import org.springframework.data.mongodb.core.index.CompoundIndex;
import org.springframework.data.mongodb.core.index.Indexed;
import org.springframework.data.mongodb.core.mapping.Document;

import java.time.Instant;
import java.util.Set;

@Getter
@Setter
@Document("invitations")
@CompoundIndex(name = "clinic_email", def = "{'clinicId': 1, 'email': 1, 'status': 1}")
public class Invitation extends BaseDocument {
    public enum Status { PENDING, ACCEPTED, REVOKED, EXPIRED }

    private String organizationId;
    private String clinicId;
    private String email;
    private Set<String> roles;
    @Indexed(unique = true)
    private String tokenHash;
    private Status status = Status.PENDING;
    private Instant expiresAt;
    private String invitedBy;
    private String acceptedBy;
    /** Position the invited doctor will have (DoctorPositions). */
    private String position;
}
