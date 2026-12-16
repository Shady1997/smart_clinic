package com.smartclinic.invoicing.eta;

import com.smartclinic.common.crypto.FieldEncryptor;
import com.smartclinic.invoicing.BillingSettingsRepository;
import com.smartclinic.invoicing.PatientInvoice;
import com.smartclinic.invoicing.PatientInvoiceRepository;
import com.smartclinic.jobs.BackgroundJob;
import com.smartclinic.jobs.JobHandler;
import org.springframework.data.domain.Sort;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.stereotype.Component;

import java.time.Instant;

/** Background job ETA_RECEIPT: builds and submits the e-receipt of one issued invoice. Retries with backoff. */
@Component
public class EtaReceiptJob implements JobHandler {
    public static final String TYPE = "ETA_RECEIPT";
    private final PatientInvoiceRepository invoices;
    private final BillingSettingsRepository settings;
    private final EtaClient client;
    private final FieldEncryptor crypto;
    private final MongoTemplate mongo;

    public EtaReceiptJob(PatientInvoiceRepository invoices, BillingSettingsRepository settings, EtaClient client,
                         FieldEncryptor crypto, MongoTemplate mongo) {
        this.invoices = invoices;
        this.settings = settings;
        this.client = client;
        this.crypto = crypto;
        this.mongo = mongo;
    }

    @Override
    public String type() { return TYPE; }

    @Override
    public void handle(BackgroundJob job) throws Exception {
        var inv = invoices.findById(job.getPayload().get("invoiceId")).orElse(null);
        if (inv == null || inv.getEtaReceipt() == null || inv.getEtaReceipt().getStatus() == PatientInvoice.EReceipt.Status.VALID
                || inv.getEtaReceipt().getStatus() == PatientInvoice.EReceipt.Status.SUBMITTED) return;
        var s = settings.findByClinicId(inv.getClinicId()).orElseThrow(() -> new IllegalStateException("no billing settings"));
        // Receipts of one clinic are chained: each carries the previous receipt's UUID.
        PatientInvoice prev = mongo.findOne(new Query(Criteria.where("clinicId").is(inv.getClinicId()).and("etaReceipt.uuid").exists(true)
                .and("_id").ne(inv.getId())).with(Sort.by(Sort.Direction.DESC, "etaReceipt.submittedAt")).limit(1), PatientInvoice.class);
        var receipt = EtaReceiptBuilder.build(inv, s, prev == null ? null : prev.getEtaReceipt().getUuid(), inv.getIssuedAt());
        @SuppressWarnings("unchecked")
        String uuid = (String) ((java.util.Map<String, Object>) receipt.get("header")).get("uuid");
        String secret = s.getEtaClientSecretEncrypted() == null ? "" : crypto.decrypt(s.getEtaClientSecretEncrypted());
        var r = client.submit(s, secret, receipt);
        var e = inv.getEtaReceipt();
        e.setUuid(uuid);
        e.setSubmissionId(r.submissionId());
        e.setSubmittedAt(Instant.now());
        e.setStatus(r.accepted() ? PatientInvoice.EReceipt.Status.SUBMITTED : PatientInvoice.EReceipt.Status.REJECTED);
        e.setError(r.error() == null ? null : r.error().length() > 500 ? r.error().substring(0, 500) : r.error());
        invoices.save(inv);
    }

    @Override
    public void onDead(BackgroundJob job) {
        invoices.findById(job.getPayload().get("invoiceId")).ifPresent(inv -> {
            if (inv.getEtaReceipt() != null) {
                inv.getEtaReceipt().setStatus(PatientInvoice.EReceipt.Status.FAILED);
                inv.getEtaReceipt().setError("Could not reach the Tax Authority after several tries: " + job.getLastError());
                invoices.save(inv);
            }
        });
    }
}
