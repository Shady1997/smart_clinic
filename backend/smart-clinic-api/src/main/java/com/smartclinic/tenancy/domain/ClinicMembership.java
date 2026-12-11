package com.smartclinic.tenancy.domain;

import com.smartclinic.common.model.BaseDocument;
import lombok.Getter;
import lombok.Setter;
import org.springframework.data.mongodb.core.index.CompoundIndex;
import org.springframework.data.mongodb.core.index.CompoundIndexes;
import org.springframework.data.mongodb.core.mapping.Document;

import java.time.Instant;
import java.util.Set;

/** One login, many clinics: a doctor gets one of these per clinic they work in. */
@Getter
@Setter
@Document("clinic_memberships")
@CompoundIndexes({
        @CompoundIndex(name = "clinic_user", def = "{'clinicId': 1, 'userId': 1}", unique = true),
        @CompoundIndex(name = "user_org", def = "{'userId': 1, 'organizationId': 1}")
})
public class ClinicMembership extends BaseDocument {
    private String organizationId;
    private String clinicId;
    private String userId;
    /** CLINIC-scope system role names and/or "custom:{roleId}". */
    private Set<String> roles;
    private MembershipStatus status = MembershipStatus.ACTIVE;
    private Instant joinedAt;
    /** For doctors: position shown to patients (DoctorPositions), e.g. CONSULTANT. */
    private String position;
}
