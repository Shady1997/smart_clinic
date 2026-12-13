package com.smartclinic.insurance;

import com.smartclinic.audit.AuditOutcome;
import com.smartclinic.audit.AuditService;
import com.smartclinic.authorization.TenantContext;
import com.smartclinic.common.error.BusinessException;
import com.smartclinic.common.error.ErrorCode;
import com.smartclinic.identity.repo.PlatformUserRepository;
import com.smartclinic.patients.repo.PatientClinicLinkRepository;
import com.smartclinic.tenancy.repo.ClinicRepository;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.time.LocalDate;
import java.time.Year;
import java.util.*;

/**
 * Insurance: companies, each patient's coverage (member number, plan, share, validity) and claims that move
 * DRAFT → SUBMITTED → APPROVED / PARTIALLY_APPROVED / REJECTED → PAID, with a full history.
 */
@Service
public class InsuranceService {
    public record CompanyInput(String name, String phone, String email, Integer defaultCoveragePercent, Boolean active, String notes) {}
    public record CoverageInput(String companyId, String memberNumber, String planName, Integer coveragePercent,
                                LocalDate validFrom, LocalDate validTo, Boolean active) {}
    public record LineInput(String description, String code, long amountMinor) {}
    public record ClaimInput(String patientId, String coverageId, String visitId, String appointmentId, LocalDate serviceDate,
                             List<LineInput> lines, String notes) {}
    public record StatusInput(InsuranceClaim.Status status, Long approvedMinor, Long paidMinor, String note) {}
    public record Summary(Map<String, Integer> counts, long awaitingMinor, long approvedUnpaidMinor, long paidThisMonthMinor, String currency) {}

    private static final Map<InsuranceClaim.Status, Set<InsuranceClaim.Status>> NEXT = Map.of(
            InsuranceClaim.Status.DRAFT, EnumSet.of(InsuranceClaim.Status.SUBMITTED),
            InsuranceClaim.Status.SUBMITTED, EnumSet.of(InsuranceClaim.Status.APPROVED, InsuranceClaim.Status.PARTIALLY_APPROVED, InsuranceClaim.Status.REJECTED),
            InsuranceClaim.Status.APPROVED, EnumSet.of(InsuranceClaim.Status.PAID),
            InsuranceClaim.Status.PARTIALLY_APPROVED, EnumSet.of(InsuranceClaim.Status.PAID),
            InsuranceClaim.Status.REJECTED, EnumSet.of(InsuranceClaim.Status.SUBMITTED),
            InsuranceClaim.Status.PAID, EnumSet.noneOf(InsuranceClaim.Status.class));

    private final InsuranceCompanyRepository companies;
    private final PatientCoverageRepository coverages;
    private final InsuranceClaimRepository claims;
    private final PatientClinicLinkRepository links;
    private final ClinicRepository clinics;
    private final PlatformUserRepository users;
    private final AuditService audit;

    public InsuranceService(InsuranceCompanyRepository companies, PatientCoverageRepository coverages, InsuranceClaimRepository claims,
                            PatientClinicLinkRepository links, ClinicRepository clinics, PlatformUserRepository users, AuditService audit) {
        this.companies = companies;
        this.coverages = coverages;
        this.claims = claims;
        this.links = links;
        this.clinics = clinics;
        this.users = users;
        this.audit = audit;
    }

    // ---- Companies ----
    public List<InsuranceCompany> companies(TenantContext ctx) { return companies.findByClinicIdOrderByNameAsc(ctx.clinicId()); }

    public InsuranceCompany saveCompany(TenantContext ctx, String id, CompanyInput in) {
        String name = in == null || in.name() == null ? "" : in.name().trim();
        if (name.isEmpty() || name.length() > 120) throw invalid("Enter the company name (up to 120 characters).");
        InsuranceCompany c = id == null ? new InsuranceCompany() : companies.findByIdAndClinicId(id, ctx.clinicId()).orElseThrow(() -> notFound("Insurance company not found."));
        if ((id == null || !c.getName().equalsIgnoreCase(name)) && companies.existsByClinicIdAndNameIgnoreCase(ctx.clinicId(), name)) {
            throw invalid("A company with this name already exists.");
        }
        int pct = in.defaultCoveragePercent() == null ? 80 : in.defaultCoveragePercent();
        if (pct < 0 || pct > 100) throw invalid("The share the company pays must be between 0 and 100%.");
        c.setOrganizationId(ctx.organizationId());
        c.setClinicId(ctx.clinicId());
        c.setName(name);
        c.setPhone(clip(in.phone(), 40));
        c.setEmail(clip(in.email(), 120));
        c.setDefaultCoveragePercent(pct);
        if (in.active() != null) c.setActive(in.active());
        c.setNotes(clip(in.notes(), 500));
        c = companies.save(c);
        audit.record(id == null ? "INSURANCE_COMPANY_CREATED" : "INSURANCE_COMPANY_UPDATED", "INSURANCE_COMPANY", c.getId(), AuditOutcome.SUCCESS, Map.of("name", name));
        return c;
    }

    // ---- Coverage ----
    public List<PatientCoverage> coverage(TenantContext ctx, String patientId) {
        requirePatient(ctx, patientId);
        return coverages.findByClinicIdAndPatientIdOrderByValidFromDesc(ctx.clinicId(), patientId);
    }

    public PatientCoverage saveCoverage(TenantContext ctx, String patientId, String id, CoverageInput in) {
        requirePatient(ctx, patientId);
        InsuranceCompany co = companies.findByIdAndClinicId(in.companyId(), ctx.clinicId()).orElseThrow(() -> invalid("Choose the insurance company."));
        String member = in.memberNumber() == null ? "" : in.memberNumber().trim();
        if (member.isEmpty() || member.length() > 60) throw invalid("Enter the member (card) number.");
        if (in.coveragePercent() != null && (in.coveragePercent() < 0 || in.coveragePercent() > 100)) throw invalid("The share the company pays must be between 0 and 100%.");
        if (in.validFrom() != null && in.validTo() != null && in.validTo().isBefore(in.validFrom())) throw invalid("The end date must be after the start date.");
        PatientCoverage c = id == null ? new PatientCoverage() : coverages.findByIdAndClinicId(id, ctx.clinicId())
                .filter(x -> x.getPatientId().equals(patientId)).orElseThrow(() -> notFound("Coverage not found."));
        c.setOrganizationId(ctx.organizationId());
        c.setClinicId(ctx.clinicId());
        c.setPatientId(patientId);
        c.setCompanyId(co.getId());
        c.setCompanyName(co.getName());
        c.setMemberNumber(member);
        c.setPlanName(clip(in.planName(), 80));
        c.setCoveragePercent(in.coveragePercent());
        c.setValidFrom(in.validFrom());
        c.setValidTo(in.validTo());
        if (in.active() != null) c.setActive(in.active());
        c = coverages.save(c);
        audit.record("INSURANCE_COVERAGE_SAVED", "PATIENT", patientId, AuditOutcome.SUCCESS, Map.of("company", co.getName()));
        return c;
    }

    // ---- Claims ----
    public List<InsuranceClaim> claims(TenantContext ctx, InsuranceClaim.Status status, String patientId) {
        if (patientId != null) { requirePatient(ctx, patientId); return claims.findByClinicIdAndPatientIdOrderByCreatedAtDesc(ctx.clinicId(), patientId); }
        return status == null ? claims.findTop300ByClinicIdOrderByCreatedAtDesc(ctx.clinicId())
                : claims.findTop300ByClinicIdAndStatusOrderByCreatedAtDesc(ctx.clinicId(), status);
    }

    public InsuranceClaim claim(TenantContext ctx, String id) {
        return claims.findByIdAndClinicId(id, ctx.clinicId()).orElseThrow(() -> notFound("Claim not found."));
    }

    public InsuranceClaim createClaim(TenantContext ctx, ClaimInput in) {
        var link = requirePatient(ctx, in.patientId());
        PatientCoverage cov = coverages.findByIdAndClinicId(in.coverageId(), ctx.clinicId())
                .filter(c -> c.getPatientId().equals(in.patientId())).orElseThrow(() -> invalid("Choose the patient's insurance coverage."));
        if (!cov.isActive()) throw invalid("This coverage isn't active.");
        LocalDate service = in.serviceDate() == null ? LocalDate.now() : in.serviceDate();
        if ((cov.getValidFrom() != null && service.isBefore(cov.getValidFrom())) || (cov.getValidTo() != null && service.isAfter(cov.getValidTo()))) {
            throw invalid("The service date is outside the coverage period.");
        }
        if (in.lines() == null || in.lines().isEmpty() || in.lines().size() > 30) throw invalid("Add 1 to 30 services to the claim.");
        InsuranceCompany co = companies.findByIdAndClinicId(cov.getCompanyId(), ctx.clinicId()).orElseThrow(() -> notFound("Insurance company not found."));
        InsuranceClaim c = new InsuranceClaim();
        long total = 0;
        for (LineInput l : in.lines()) {
            String d = l.description() == null ? "" : l.description().trim();
            if (d.isEmpty()) throw invalid("Each service needs a description.");
            if (l.amountMinor() <= 0) throw invalid("Each service needs an amount above zero.");
            var line = new InsuranceClaim.Line();
            line.setDescription(clip(d, 200));
            line.setCode(clip(l.code(), 20));
            line.setAmountMinor(l.amountMinor());
            c.getLines().add(line);
            total += l.amountMinor();
        }
        int pct = cov.getCoveragePercent() != null ? cov.getCoveragePercent() : co.getDefaultCoveragePercent();
        long claimed = Math.round(total * pct / 100.0);
        c.setOrganizationId(ctx.organizationId());
        c.setClinicId(ctx.clinicId());
        c.setClaimNumber(nextNumber(ctx));
        c.setPatientId(in.patientId());
        c.setPatientName(link.getDemographics().getFullName());
        c.setCompanyId(co.getId());
        c.setCompanyName(co.getName());
        c.setCoverageId(cov.getId());
        c.setMemberNumber(cov.getMemberNumber());
        c.setVisitId(in.visitId());
        c.setAppointmentId(in.appointmentId());
        c.setServiceDate(service);
        c.setCurrency(clinics.findById(ctx.clinicId()).map(x -> x.getCurrency()).orElse("EGP"));
        c.setTotalMinor(total);
        c.setCoveragePercent(pct);
        c.setClaimedMinor(claimed);
        c.setPatientShareMinor(total - claimed);
        c.setNotes(clip(in.notes(), 1000));
        c.setCreatedBy(ctx.userId());
        c.setCreatedAt(Instant.now());
        c.setUpdatedAt(c.getCreatedAt());
        event(ctx, c, InsuranceClaim.Status.DRAFT, null);
        c = claims.save(c);
        audit.record("INSURANCE_CLAIM_CREATED", "INSURANCE_CLAIM", c.getId(), AuditOutcome.SUCCESS, Map.of("number", c.getClaimNumber(), "claimed", claimed));
        return c;
    }

    public InsuranceClaim changeStatus(TenantContext ctx, String id, StatusInput in) {
        InsuranceClaim c = claim(ctx, id);
        if (in.status() == null || !NEXT.get(c.getStatus()).contains(in.status())) {
            throw invalid("This claim can't move to that status from where it is now.");
        }
        switch (in.status()) {
            case APPROVED -> c.setApprovedMinor(c.getClaimedMinor());
            case PARTIALLY_APPROVED -> {
                if (in.approvedMinor() == null || in.approvedMinor() <= 0 || in.approvedMinor() >= c.getClaimedMinor()) {
                    throw invalid("Enter the approved amount (more than zero and less than the claimed amount).");
                }
                c.setApprovedMinor(in.approvedMinor());
            }
            case REJECTED -> {
                if (in.note() == null || in.note().isBlank()) throw invalid("Give the reason the company gave.");
                c.setApprovedMinor(0L);
                c.setRejectionReason(clip(in.note(), 500));
            }
            case PAID -> {
                long approved = c.getApprovedMinor() == null ? c.getClaimedMinor() : c.getApprovedMinor();
                long paid = in.paidMinor() == null ? approved : in.paidMinor();
                if (paid <= 0 || paid > approved) throw invalid("The paid amount must be more than zero and not above the approved amount.");
                c.setPaidMinor(paid);
            }
            case SUBMITTED -> c.setRejectionReason(null);
            default -> { }
        }
        c.setStatus(in.status());
        c.setUpdatedAt(Instant.now());
        event(ctx, c, in.status(), clip(in.note(), 500));
        c = claims.save(c);
        audit.record("INSURANCE_CLAIM_" + in.status().name(), "INSURANCE_CLAIM", c.getId(), AuditOutcome.SUCCESS, Map.of("number", c.getClaimNumber()));
        return c;
    }

    public Summary summary(TenantContext ctx) {
        List<InsuranceClaim> all = claims.findTop300ByClinicIdOrderByCreatedAtDesc(ctx.clinicId());
        Map<String, Integer> counts = new TreeMap<>();
        for (InsuranceClaim.Status s : InsuranceClaim.Status.values()) counts.put(s.name(), 0);
        long awaiting = 0, approvedUnpaid = 0, paidMonth = 0;
        LocalDate monthStart = LocalDate.now().withDayOfMonth(1);
        for (InsuranceClaim c : all) {
            counts.merge(c.getStatus().name(), 1, Integer::sum);
            if (c.getStatus() == InsuranceClaim.Status.SUBMITTED) awaiting += c.getClaimedMinor();
            if (c.getStatus() == InsuranceClaim.Status.APPROVED || c.getStatus() == InsuranceClaim.Status.PARTIALLY_APPROVED) approvedUnpaid += c.getApprovedMinor() == null ? 0 : c.getApprovedMinor();
            if (c.getStatus() == InsuranceClaim.Status.PAID && c.getUpdatedAt() != null && !c.getUpdatedAt().isBefore(monthStart.atStartOfDay(java.time.ZoneOffset.UTC).toInstant())) paidMonth += c.getPaidMinor();
        }
        String currency = clinics.findById(ctx.clinicId()).map(x -> x.getCurrency()).orElse("EGP");
        return new Summary(counts, awaiting, approvedUnpaid, paidMonth, currency);
    }

    private String nextNumber(TenantContext ctx) {
        return "CLM-" + Year.now().getValue() + "-" + String.format("%05d", claims.countByClinicId(ctx.clinicId()) + 1);
    }

    private void event(TenantContext ctx, InsuranceClaim c, InsuranceClaim.Status s, String note) {
        var e = new InsuranceClaim.Event();
        e.setStatus(s);
        e.setNote(note);
        e.setByName(users.findById(ctx.userId()).map(u -> u.getDisplayName()).orElse(null));
        e.setAt(Instant.now());
        c.getHistory().add(e);
    }

    private com.smartclinic.patients.domain.PatientClinicLink requirePatient(TenantContext ctx, String patientId) {
        if (patientId == null) throw invalid("Choose the patient.");
        return links.findByClinicIdAndPatientIdAndStatus(ctx.clinicId(), patientId, "ACTIVE")
                .orElseThrow(() -> new BusinessException(ErrorCode.PATIENT_NOT_FOUND, "Patient not found."));
    }

    private static String clip(String s, int max) {
        if (s == null) return null;
        s = s.trim();
        return s.isEmpty() ? null : s.length() > max ? s.substring(0, max) : s;
    }

    private static BusinessException invalid(String m) { return new BusinessException(ErrorCode.VALIDATION_FAILED, m); }
    private static BusinessException notFound(String m) { return new BusinessException(ErrorCode.RECORD_NOT_FOUND, m); }
}
