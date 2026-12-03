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
@Document("organization_memberships")
@CompoundIndex(name = "org_user", def = "{'organizationId': 1, 'userId': 1}", unique = true)
public class OrganizationMembership extends BaseDocument {
    private String organizationId;
    @Indexed
    private String userId;
    /** ORGANIZATION-scope system roles, e.g. ORG_OWNER. Empty for plain clinic staff. */
    private Set<String> roles;
    private MembershipStatus status = MembershipStatus.ACTIVE;
    private Instant joinedAt;
}
