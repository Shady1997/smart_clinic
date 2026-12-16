package com.smartclinic.invoicing;

import com.smartclinic.appointments.repo.AppointmentRepository;
import com.smartclinic.audit.AuditOutcome;
import com.smartclinic.audit.AuditService;
import com.smartclinic.authorization.TenantContext;
import com.smartclinic.cashdesk.CashEntry;
import com.smartclinic.cashdesk.CashService;
import com.smartclinic.catalog.CatalogService;
import com.smartclinic.catalog.ServiceItem;
import com.smartclinic.catalog.ServiceItemRepository;
import com.smartclinic.common.error.BusinessException;
import com.smartclinic.common.error.ErrorCode;
import com.smartclinic.invoicing.eta.EtaProperties;
import com.smartclinic.invoicing.eta.EtaReceiptJob;
import com.smartclinic.jobs.JobQueue;
import com.smartclinic.patients.repo.PatientClinicLinkRepository;
import com.smartclinic.patients.service.ClinicSequenceService;
import com.smartclinic.tenancy.repo.ClinicRepository;
import org.springframework.data.domain.Sort;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.*;

/** Patient invoices: draft → issue → payments (through the cash desk) → paid, with instalments and balances. */
@Service
public class PatientInvoiceService {
    public record LineInput(String serviceId, String description, Integer quantity, Long unitPriceMinor, Long discountMinor, Integer taxRatePercent) {}
    public record InvoiceInput(String patientId, String appointmentId, String visitId, String priceList, List<LineInput> lines, String note, LocalDate dueDate) {}
    public record PaymentInput(long amountMinor, CashEntry.Method method) {}
    public record PlanInput(int instalments, LocalDate firstDueDate) {}
    public record Statement(String patientId, String currency, long totalMinor, long paidMinor, long balanceMinor, long overdueMinor, List<PatientInvoice> invoices) {}
    public record ListView(List<PatientInvoice> invoices, long outstandingMinor, long overdueMinor, int overdueCount) {}

    static final int MAX_LINES = 50;
    private final PatientInvoiceRepository repo;
    private final ServiceItemRepository services;
    private final PatientClinicLinkRepository links;
    private final AppointmentRepository appointments;
    private final ClinicRepository clinics;
    private final ClinicSequenceService sequences;
    private final CashService cash;
    private final BillingSettingsRepository settings;
    private final EtaProperties eta;
    private final JobQueue jobs;
    private final MongoTemplate mongo;
    private final AuditService audit;

    public PatientInvoiceService(PatientInvoiceRepository repo, ServiceItemRepository services, PatientClinicLinkRepository links,
                                 AppointmentRepository appointments, ClinicRepository clinics, ClinicSequenceService sequences,
                                 CashService cash, BillingSettingsRepository settings, EtaProperties eta, JobQueue jobs,
                                 MongoTemplate mongo, AuditService audit) {
        this.repo = repo;
        this.services = services;
        this.links = links;
        this.appointments = appointments;
        this.clinics = clinics;
        this.sequences = sequences;
        this.cash = cash;
        this.settings = settings;
        this.eta = eta;
        this.jobs = jobs;
        this.mongo = mongo;
        this.audit = audit;
    }

    public ListView list(TenantContext ctx, PatientInvoice.Status status, boolean overdueOnly, String patientId) {
        Criteria c = Criteria.where("clinicId").is(ctx.clinicId());
        if (status != null) c = c.and("status").is(status);
        if (patientId != null && !patientId.isBlank()) c = c.and("patientId").is(patientId);
        List<PatientInvoice> all = mongo.find(new Query(c).with(Sort.by(Sort.Direction.DESC, "createdAt")).limit(500), PatientInvoice.class);
        LocalDate today = today(ctx);
        List<PatientInvoice> shown = overdueOnly ? all.stream().filter(i -> overdue(i, today) > 0).toList() : all;
        long outstanding = all.stream().filter(PatientInvoiceService::open).mapToLong(PatientInvoice::getBalanceMinor).sum();
        long overdue = all.stream().mapToLong(i -> overdue(i, today)).sum();
        int overdueCount = (int) all.stream().filter(i -> overdue(i, today) > 0).count();
        return new ListView(shown, outstanding, overdue, overdueCount);
    }

    public PatientInvoice get(TenantContext ctx, String id) {
        return repo.findByIdAndClinicId(id, ctx.clinicId()).orElseThrow(() -> new BusinessException(ErrorCode.RECORD_NOT_FOUND, "This invoice was not found."));
    }

    public PatientInvoice create(TenantContext ctx, InvoiceInput in) {
        var inv = new PatientInvoice();
        inv.setOrganizationId(ctx.organizationId());
        inv.setClinicId(ctx.clinicId());
        inv.setCurrency(clinics.findById(ctx.clinicId()).map(c -> c.getCurrency()).orElse("EGP"));
        String patientId = in.patientId();
        if (in.appointmentId() != null && !in.appointmentId().isBlank()) {
            var a = appointments.findByIdAndClinicId(in.appointmentId(), ctx.clinicId())
                    .orElseThrow(() -> new BusinessException(ErrorCode.APPOINTMENT_NOT_FOUND, "Appointment not found."));
            inv.setAppointmentId(a.getId());
            inv.setDoctorName(a.getDoctorName());
            inv.setVisitId(a.getVisitId());
            patientId = a.getPatientId();
        }
        if (patientId == null || patientId.isBlank()) throw invalid("Choose the patient.");
        var link = links.findByClinicIdAndPatientIdAndStatus(ctx.clinicId(), patientId, "ACTIVE")
                .orElseThrow(() -> new BusinessException(ErrorCode.PATIENT_NOT_FOUND, "Patient not found."));
        inv.setPatientId(patientId);
        inv.setPatientName(link.getDemographics() == null ? null : link.getDemographics().getFullName());
        inv.setMedicalRecordNumber(link.getMedicalRecordNumber());
        if (in.visitId() != null && !in.visitId().isBlank()) inv.setVisitId(in.visitId());
        applyEditable(ctx, inv, in);
        inv = repo.save(inv);
        audit.record("INVOICE_DRAFTED", "PatientInvoice", inv.getId(), AuditOutcome.SUCCESS, Map.of("totalMinor", inv.getTotalMinor()));
        return inv;
    }

    public PatientInvoice update(TenantContext ctx, String id, InvoiceInput in) {
        var inv = get(ctx, id);
        if (inv.getStatus() != PatientInvoice.Status.DRAFT) throw invalid("Only draft invoices can be changed. Void it and make a new one.");
        applyEditable(ctx, inv, in);
        return repo.save(inv);
    }

    public PatientInvoice issue(TenantContext ctx, String id) {
        var inv = get(ctx, id);
        if (inv.getStatus() != PatientInvoice.Status.DRAFT) throw invalid("This invoice was already issued.");
        if (inv.getLines().isEmpty()) throw invalid("Add at least one line.");
        inv.setNumber(String.format("INV-%06d", sequences.next(ctx.clinicId(), "patient-invoice")));
        inv.setStatus(inv.getTotalMinor() == 0 ? PatientInvoice.Status.PAID : PatientInvoice.Status.ISSUED);
        inv.setIssuedAt(Instant.now());
        inv.setIssuedBy(ctx.userId());
        var s = settings.findByClinicId(ctx.clinicId()).orElse(null);
        if (inv.getDueDate() == null) inv.setDueDate(today(ctx).plusDays(s == null ? 0 : s.getPaymentTermsDays()));
        boolean sendEta = eta.on() && s != null && s.isEtaEnabled();
        if (sendEta) {
            var e = new PatientInvoice.EReceipt();
            e.setStatus(PatientInvoice.EReceipt.Status.QUEUED);
            inv.setEtaReceipt(e);
        }
        inv = repo.save(inv);
        if (sendEta) jobs.enqueue(EtaReceiptJob.TYPE, ctx.organizationId(), ctx.clinicId(), Map.of("invoiceId", inv.getId()));
        audit.record("INVOICE_ISSUED", "PatientInvoice", inv.getId(), AuditOutcome.SUCCESS,
                Map.of("number", inv.getNumber(), "totalMinor", inv.getTotalMinor(), "eReceipt", sendEta));
        return inv;
    }

    /** Takes a payment at the desk: a numbered cash receipt is recorded, and the invoice balance goes down. */
    public PatientInvoice pay(TenantContext ctx, String id, PaymentInput in) {
        var inv = get(ctx, id);
        if (inv.getStatus() != PatientInvoice.Status.ISSUED && inv.getStatus() != PatientInvoice.Status.PARTIALLY_PAID) {
            throw invalid(inv.getStatus() == PatientInvoice.Status.DRAFT ? "Issue the invoice before taking a payment." : "This invoice has nothing left to pay.");
        }
        if (in.amountMinor() <= 0) throw invalid("Enter an amount greater than zero.");
        if (in.amountMinor() > inv.getBalanceMinor()) throw invalid("The payment is more than the balance.");
        String category = inv.getLines().stream().max(Comparator.comparingLong(PatientInvoice.Line::getTotalMinor))
                .map(PatientInvoice.Line::getCategory).orElse("OTHER");
        CashEntry entry = cash.record(ctx, new CashService.EntryInput(CashEntry.Type.INCOME, in.amountMinor(), in.method(), category,
                "Invoice " + inv.getNumber(), null, inv.getPatientId()));
        var p = new PatientInvoice.Payment();
        p.setCashEntryId(entry.getId());
        p.setReceiptNumber(entry.getReceiptNumber());
        p.setAmountMinor(entry.getAmountMinor());
        p.setMethod(entry.getMethod());
        p.setAt(Instant.now());
        p.setBy(ctx.userId());
        inv.getPayments().add(p);
        InvoiceMath.totals(inv);
        inv.setStatus(inv.getBalanceMinor() == 0 ? PatientInvoice.Status.PAID : PatientInvoice.Status.PARTIALLY_PAID);
        inv = repo.save(inv);
        audit.record("INVOICE_PAYMENT", "PatientInvoice", inv.getId(), AuditOutcome.SUCCESS, Map.of("amountMinor", p.getAmountMinor(), "balanceMinor", inv.getBalanceMinor()));
        return inv;
    }

    /** A payment taken by mistake: its cash receipt is voided too, and the balance goes back up. */
    public PatientInvoice voidPayment(TenantContext ctx, String id, String cashEntryId, String reason) {
        var inv = get(ctx, id);
        var p = inv.getPayments().stream().filter(x -> x.getCashEntryId().equals(cashEntryId) && !x.isVoided()).findFirst()
                .orElseThrow(() -> invalid("This payment was not found on the invoice."));
        if (reason == null || reason.isBlank()) throw invalid("Give a reason.");
        cash.voidEntry(ctx, cashEntryId, reason);
        p.setVoided(true);
        p.setVoidReason(reason.strip());
        InvoiceMath.totals(inv);
        inv.setStatus(inv.getPaidMinor() == 0 ? PatientInvoice.Status.ISSUED : PatientInvoice.Status.PARTIALLY_PAID);
        return repo.save(inv);
    }

    public PatientInvoice plan(TenantContext ctx, String id, PlanInput in) {
        var inv = get(ctx, id);
        if (inv.getStatus() == PatientInvoice.Status.DRAFT || inv.getStatus() == PatientInvoice.Status.VOID || inv.getStatus() == PatientInvoice.Status.PAID) {
            throw invalid("Instalments can be set on an issued invoice with a balance.");
        }
        if (in.instalments() == 0 || in.instalments() == 1) {
            inv.setInstalments(new ArrayList<>());
        } else {
            if (in.instalments() < 2 || in.instalments() > 24) throw invalid("Choose between 2 and 24 instalments.");
            LocalDate first = in.firstDueDate() == null ? today(ctx) : in.firstDueDate();
            // The plan covers the whole invoice; what was already paid counts towards the first instalments.
            inv.setInstalments(new ArrayList<>(InvoiceMath.plan(inv.getTotalMinor(), in.instalments(), first)));
        }
        InvoiceMath.totals(inv);
        inv = repo.save(inv);
        audit.record("INVOICE_PLAN_SET", "PatientInvoice", inv.getId(), AuditOutcome.SUCCESS, Map.of("instalments", inv.getInstalments().size()));
        return inv;
    }

    public PatientInvoice voidInvoice(TenantContext ctx, String id, String reason) {
        var inv = get(ctx, id);
        if (inv.getStatus() == PatientInvoice.Status.VOID) return inv;
        if (inv.getPaidMinor() > 0) throw invalid("Void the payments on this invoice first.");
        if (reason == null || reason.isBlank()) throw invalid("Give a reason.");
        inv.setStatus(PatientInvoice.Status.VOID);
        inv.setVoidedAt(Instant.now());
        inv.setVoidReason(reason.strip());
        inv = repo.save(inv);
        audit.record("INVOICE_VOIDED", "PatientInvoice", inv.getId(), AuditOutcome.SUCCESS, Map.of("number", String.valueOf(inv.getNumber())));
        return inv;
    }

    public Statement statement(TenantContext ctx, String patientId) {
        var list = repo.findByClinicIdAndPatientIdOrderByCreatedAtDesc(ctx.clinicId(), patientId).stream()
                .filter(i -> i.getStatus() != PatientInvoice.Status.DRAFT && i.getStatus() != PatientInvoice.Status.VOID).toList();
        return statementOf(patientId, list, today(ctx));
    }

    /** Patient portal: the signed-in patient's own issued invoices, in every clinic. */
    public Statement mine(String patientId) {
        var list = repo.findByPatientIdAndStatusInOrderByIssuedAtDesc(patientId,
                List.of(PatientInvoice.Status.ISSUED, PatientInvoice.Status.PARTIALLY_PAID, PatientInvoice.Status.PAID));
        return statementOf(patientId, list, LocalDate.now(ZoneId.of("Africa/Cairo")));
    }

    private static Statement statementOf(String patientId, List<PatientInvoice> list, LocalDate today) {
        long total = list.stream().mapToLong(PatientInvoice::getTotalMinor).sum();
        long paid = list.stream().mapToLong(PatientInvoice::getPaidMinor).sum();
        long overdue = list.stream().mapToLong(i -> overdue(i, today)).sum();
        String currency = list.isEmpty() ? null : list.get(0).getCurrency();
        return new Statement(patientId, currency, total, paid, total - paid, overdue, list);
    }

    static boolean open(PatientInvoice i) {
        return i.getStatus() == PatientInvoice.Status.ISSUED || i.getStatus() == PatientInvoice.Status.PARTIALLY_PAID;
    }

    /** Unpaid amount whose due date has passed. */
    static long overdue(PatientInvoice i, LocalDate today) {
        if (!open(i)) return 0;
        if (i.getInstalments().isEmpty()) return i.getDueDate() != null && i.getDueDate().isBefore(today) ? i.getBalanceMinor() : 0;
        return InvoiceMath.dueBy(i, today.minusDays(1));
    }

    private void applyEditable(TenantContext ctx, PatientInvoice inv, InvoiceInput in) {
        List<LineInput> lines = in.lines() == null ? List.of() : in.lines();
        if (lines.size() > MAX_LINES) throw invalid("An invoice can have up to " + MAX_LINES + " lines.");
        inv.setPriceList(in.priceList() == null || in.priceList().isBlank() ? null : in.priceList().strip());
        Map<String, ServiceItem> byId = new HashMap<>();
        var ids = lines.stream().map(LineInput::serviceId).filter(Objects::nonNull).toList();
        if (!ids.isEmpty()) services.findByClinicIdAndIdIn(ctx.clinicId(), ids).forEach(s -> byId.put(s.getId(), s));
        List<PatientInvoice.Line> out = new ArrayList<>();
        for (LineInput li : lines) {
            var l = new PatientInvoice.Line();
            int qty = li.quantity() == null ? 1 : li.quantity();
            if (qty < 1 || qty > 1000) throw invalid("Quantity must be between 1 and 1000.");
            l.setQuantity(qty);
            if (li.serviceId() != null) {
                ServiceItem s = byId.get(li.serviceId());
                if (s == null) throw invalid("A service on this invoice was not found.");
                l.setServiceId(s.getId());
                l.setCode(s.getCode());
                l.setDescription(li.description() == null || li.description().isBlank() ? s.getName() : li.description().strip());
                l.setCategory(s.getCategory());
                l.setUnitPriceMinor(li.unitPriceMinor() != null ? li.unitPriceMinor() : CatalogService.priceFor(s, inv.getPriceList()));
                l.setTaxRatePercent(li.taxRatePercent() != null ? li.taxRatePercent() : s.getTaxRatePercent());
                l.setEtaItemCode(s.getEtaItemCode());
            } else {
                if (li.description() == null || li.description().isBlank()) throw invalid("Describe every line.");
                if (li.unitPriceMinor() == null) throw invalid("Enter a price for every line.");
                l.setDescription(li.description().strip());
                l.setCategory("OTHER");
                l.setUnitPriceMinor(li.unitPriceMinor());
                l.setTaxRatePercent(li.taxRatePercent() == null ? 0 : li.taxRatePercent());
            }
            if (l.getDescription().length() > 200) throw invalid("A line description is too long.");
            if (l.getUnitPriceMinor() < 0 || l.getUnitPriceMinor() > 100_000_000L) throw invalid("Enter a price of zero or more.");
            if (l.getTaxRatePercent() < 0 || l.getTaxRatePercent() > 30) throw invalid("Enter a valid VAT rate.");
            l.setDiscountMinor(li.discountMinor() == null ? 0 : li.discountMinor());
            if (l.getDiscountMinor() < 0 || l.getDiscountMinor() > l.getUnitPriceMinor() * qty) throw invalid("A discount can't be more than the line price.");
            out.add(l);
        }
        inv.setLines(out);
        inv.setNote(in.note() == null || in.note().isBlank() ? null : in.note().strip());
        if (inv.getNote() != null && inv.getNote().length() > 500) throw invalid("The note is too long.");
        inv.setDueDate(in.dueDate());
        InvoiceMath.totals(inv);
    }

    private LocalDate today(TenantContext ctx) {
        String tz = clinics.findById(ctx.clinicId()).map(c -> c.getTimezone()).orElse(null);
        return LocalDate.now(ZoneId.of(tz == null || tz.isBlank() ? "Africa/Cairo" : tz));
    }

    static BusinessException invalid(String m) { return new BusinessException(ErrorCode.VALIDATION_FAILED, m); }
}
