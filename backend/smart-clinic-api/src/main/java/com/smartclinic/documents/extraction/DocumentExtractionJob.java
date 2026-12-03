package com.smartclinic.documents.extraction;

import com.smartclinic.audit.AuditOutcome;
import com.smartclinic.audit.AuditService;
import com.smartclinic.documents.domain.ExtractionStatus;
import com.smartclinic.documents.domain.MedicalDocument;
import com.smartclinic.documents.repo.MedicalDocumentRepository;
import com.smartclinic.documents.storage.DocumentStorage;
import com.smartclinic.jobs.BackgroundJob;
import com.smartclinic.jobs.JobHandler;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;
import org.springframework.stereotype.Component;

import java.io.InputStream;
import java.time.Instant;
import java.util.Map;

/** Runs text extraction for one document. Idempotent: re-running replaces the previous extraction. */
@Component
public class DocumentExtractionJob implements JobHandler {
    public static final String TYPE = "DOCUMENT_TEXT_EXTRACTION";

    private final MedicalDocumentRepository documents;
    private final DocumentExtractionRepository extractions;
    private final DocumentStorage storage;
    private final TextExtractor extractor;
    private final MongoTemplate mongo;
    private final AuditService audit;
    private final String languages;

    public DocumentExtractionJob(MedicalDocumentRepository documents, DocumentExtractionRepository extractions,
                                 DocumentStorage storage, TextExtractor extractor, MongoTemplate mongo, AuditService audit,
                                 com.smartclinic.config.AppProperties props) {
        this.languages = props.extraction().languages();
        this.documents = documents;
        this.extractions = extractions;
        this.storage = storage;
        this.extractor = extractor;
        this.mongo = mongo;
        this.audit = audit;
    }

    @Override
    public String type() { return TYPE; }

    @Override
    public void handle(BackgroundJob job) throws Exception {
        String docId = job.getPayload().get("documentId");
        // Tenant is carried by the job and re-validated here: the document must belong to that clinic.
        MedicalDocument d = documents.findByIdAndClinicId(docId, job.getClinicId()).orElse(null);
        if (d == null || d.getStatus() != MedicalDocument.Status.ACTIVE) return;

        TextExtractor.Result r;
        try (InputStream in = storage.get(d.getStorageKey())) {
            r = extractor.extract(d.getMediaKind(), in);
        } catch (TextExtractor.OcrUnavailableException e) {
            setStatus(d.getId(), ExtractionStatus.UNAVAILABLE);
            return; // not retried: installing the engine and pressing "retry" is the fix
        } catch (TextExtractor.UnreadableDocumentException e) {
            setStatus(d.getId(), ExtractionStatus.FAILED);
            return; // not retried: the file itself can't be read
        }

        var x = extractions.findByDocumentId(d.getId()).orElseGet(DocumentExtraction::new);
        x.setDocumentId(d.getId());
        x.setOrganizationId(d.getOrganizationId());
        x.setClinicId(d.getClinicId());
        x.setPatientId(d.getPatientId());
        x.setMethod(r.method());
        x.setLanguages(r.method() == DocumentExtraction.Method.OCR ? extractorLanguages() : null);
        x.setPageCount(r.pageCount());
        x.setPagesProcessed(r.pagesProcessed());
        x.setTruncated(r.truncated());
        x.setText(r.text());
        x.setCharacterCount(r.text().length());
        x.setCompletedAt(Instant.now());
        extractions.save(x);
        setStatus(d.getId(), ExtractionStatus.COMPLETED);
        audit.recordScoped(null, d.getOrganizationId(), d.getClinicId(), "DOCUMENT_TEXT_EXTRACTED", "MedicalDocument",
                d.getId(), AuditOutcome.SUCCESS, Map.of("method", r.method().name(), "characters", r.text().length()));
    }

    @Override
    public void onDead(BackgroundJob job) {
        setStatus(job.getPayload().get("documentId"), ExtractionStatus.FAILED);
    }

    private String extractorLanguages() {
        return languages;
    }

    private void setStatus(String docId, ExtractionStatus status) {
        mongo.updateFirst(new Query(Criteria.where("_id").is(docId)), new Update().set("extractionStatus", status), MedicalDocument.class);
    }
}
