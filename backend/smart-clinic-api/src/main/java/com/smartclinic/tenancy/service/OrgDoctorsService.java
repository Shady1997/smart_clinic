package com.smartclinic.tenancy.service;

import com.smartclinic.authorization.TenantContext;
import com.smartclinic.identity.domain.PlatformUser;
import com.smartclinic.identity.repo.PlatformUserRepository;
import com.smartclinic.profiles.DoctorProfile;
import com.smartclinic.profiles.DoctorProfileRepository;
import com.smartclinic.profiles.ProfileImageService;
import com.smartclinic.tenancy.domain.Clinic;
import com.smartclinic.tenancy.domain.ClinicMembership;
import com.smartclinic.tenancy.domain.Invitation;
import com.smartclinic.tenancy.domain.MembershipStatus;
import com.smartclinic.tenancy.repo.ClinicMembershipRepository;
import com.smartclinic.tenancy.repo.ClinicRepository;
import com.smartclinic.tenancy.repo.InvitationRepository;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.util.*;
import java.util.function.Function;
import java.util.stream.Collectors;

/** All doctors of an organization, across its clinics, with their positions — and the doctors invited but not joined yet. */
@Service
public class OrgDoctorsService {
    public record ClinicPlace(String clinicId, String clinicName, String membershipId, MembershipStatus status) {}
    public record OrgDoctor(String userId, String name, String email, String position, String specialtyCode, String photoUrl,
                            List<ClinicPlace> clinics) {}
    public record PendingDoctor(String invitationId, String email, String clinicId, String clinicName, String position, Instant expiresAt) {}
    public record OrgDoctors(List<OrgDoctor> doctors, List<PendingDoctor> invited) {}

    private final ClinicMembershipRepository members;
    private final InvitationRepository invitations;
    private final ClinicRepository clinics;
    private final PlatformUserRepository users;
    private final DoctorProfileRepository profiles;

    public OrgDoctorsService(ClinicMembershipRepository members, InvitationRepository invitations, ClinicRepository clinics,
                             PlatformUserRepository users, DoctorProfileRepository profiles) {
        this.members = members;
        this.invitations = invitations;
        this.clinics = clinics;
        this.users = users;
        this.profiles = profiles;
    }

    public OrgDoctors list(TenantContext ctx) {
        String orgId = ctx.organizationId();
        Map<String, Clinic> clinicById = clinics.findByOrganizationId(orgId).stream()
                .collect(Collectors.toMap(Clinic::getId, Function.identity(), (a, b) -> a));
        List<ClinicMembership> ms = new ArrayList<>();
        for (MembershipStatus st : List.of(MembershipStatus.ACTIVE, MembershipStatus.SUSPENDED)) {
            members.findByOrganizationIdAndStatus(orgId, st).stream().filter(m -> m.getRoles().contains("DOCTOR")).forEach(ms::add);
        }
        Set<String> ids = ms.stream().map(ClinicMembership::getUserId).collect(Collectors.toCollection(LinkedHashSet::new));
        Map<String, PlatformUser> u = users.findAllById(ids).stream().collect(Collectors.toMap(PlatformUser::getId, Function.identity()));
        Map<String, DoctorProfile> p = profiles.findByUserIdIn(ids).stream().collect(Collectors.toMap(DoctorProfile::getUserId, Function.identity()));
        List<OrgDoctor> out = new ArrayList<>();
        for (String id : ids) {
            var mine = ms.stream().filter(m -> m.getUserId().equals(id)).toList();
            var places = mine.stream().map(m -> new ClinicPlace(m.getClinicId(),
                    Optional.ofNullable(clinicById.get(m.getClinicId())).map(Clinic::getName).orElse(null), m.getId(), m.getStatus())).toList();
            String position = mine.stream().map(ClinicMembership::getPosition).filter(Objects::nonNull).findFirst().orElse(null);
            var pub = Optional.ofNullable(p.get(id)).map(DoctorProfile::getPublished).orElse(null);
            var user = u.get(id);
            String name = pub != null && pub.getDisplayName() != null ? pub.getDisplayName() : user == null ? null : user.getDisplayName();
            out.add(new OrgDoctor(id, name, user == null ? null : user.getEmail(), position,
                    pub == null ? null : pub.getSpecialtyCode(), pub == null ? null : ProfileImageService.url(pub.getPhotoId()), places));
        }
        out.sort(Comparator.comparing((OrgDoctor d) -> Objects.toString(d.name(), "")));
        var pending = invitations.findByOrganizationIdAndStatus(orgId, Invitation.Status.PENDING).stream()
                .filter(i -> i.getRoles().contains("DOCTOR") && i.getExpiresAt().isAfter(Instant.now()))
                .map(i -> new PendingDoctor(i.getId(), i.getEmail(), i.getClinicId(),
                        Optional.ofNullable(clinicById.get(i.getClinicId())).map(Clinic::getName).orElse(null), i.getPosition(), i.getExpiresAt()))
                .toList();
        return new OrgDoctors(out, pending);
    }
}
