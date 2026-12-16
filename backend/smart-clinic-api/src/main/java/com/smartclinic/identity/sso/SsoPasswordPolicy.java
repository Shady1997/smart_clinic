package com.smartclinic.identity.sso;

import com.smartclinic.identity.domain.PlatformUser;
import com.smartclinic.identity.service.AuthService;
import com.smartclinic.tenancy.domain.MembershipStatus;
import com.smartclinic.tenancy.repo.ClinicMembershipRepository;
import com.smartclinic.tenancy.repo.OrganizationMembershipRepository;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.stereotype.Component;

import java.util.HashSet;
import java.util.Set;

/** Password sign-in is refused for staff of an organization that requires single sign-on. */
@Component
public class SsoPasswordPolicy implements AuthService.PasswordLoginPolicy {
    private final MongoTemplate mongo;
    private final OrganizationMembershipRepository orgMembers;
    private final ClinicMembershipRepository clinicMembers;

    public SsoPasswordPolicy(MongoTemplate mongo, OrganizationMembershipRepository orgMembers, ClinicMembershipRepository clinicMembers) {
        this.mongo = mongo;
        this.orgMembers = orgMembers;
        this.clinicMembers = clinicMembers;
    }

    @Override
    public boolean passwordAllowed(PlatformUser user) {
        Set<String> orgs = new HashSet<>();
        orgMembers.findByUserIdAndStatus(user.getId(), MembershipStatus.ACTIVE).forEach(m -> orgs.add(m.getOrganizationId()));
        clinicMembers.findByUserIdAndStatus(user.getId(), MembershipStatus.ACTIVE).forEach(m -> orgs.add(m.getOrganizationId()));
        if (orgs.isEmpty()) return true;
        return !mongo.exists(new Query(Criteria.where("organizationId").in(orgs).and("enabled").is(true).and("requireSso").is(true)), SsoConfig.class);
    }
}
