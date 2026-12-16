package com.smartclinic.documents.service;

import com.smartclinic.audit.AuditOutcome;
import com.smartclinic.audit.AuditService;
import com.smartclinic.authorization.TenantContext;
import com.smartclinic.clinical.repo.ExamOrderRepository;
import com.smartclinic.clinical.repo.MedicalVisitRepository;
import com.smartclinic.clinical.service.ClinicalAccess;
import com.smartclinic.common.error.BusinessException;
import com.smartclinic.common.error.ErrorCode;
import com.smartclinic.documents.domain.*;
import com.smartclinic.documents.extraction.DocumentExtraction;
import com.smartclinic.documents.extraction.DocumentExtractionJob;
import com.smartclinic.documents.extraction.DocumentExtractionRepository;
import com.smartclinic.jobs.JobQueue;
import com.smartclinic.config.AppProperties;
import org.springframework.transaction.support.TransactionTemplate;
import com.smartclinic.documents.repo.MedicalDocumentRepository;
import com.smartclinic.documents.storage.DocumentStorage;
import org.bson.types.ObjectId;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import java.io.BufferedInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.security.DigestInputStream;
import java.security.MessageDigest;
import java.time.Instant;
import java.time.LocalDate;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;

/** Epic 07: upload, list, stream and retire medical documents. */
@Service
public class DocumentService {
    public record UploadInput(DocumentType documentType, String title, String description, LocalDate takenOn,
                              String visitId, String orderId) {}
    public record Content(MedicalDocument document, InputStream stream) {}

    private final MedicalDocumentRepository documents;
    private final DocumentStorage storage;
    private final MalwareScanner scanner;
    private final MedicalVisitRepository visits;
    private final ExamOrderRepository orders;
    private final ClinicalAccess access;
    private final AuditService audit;
    private final JobQueue jobs;
    private final DocumentExtractionRepository extractions;
    private final TransactionTemplate tx;
    private final boolean extractionEnabled;

    public DocumentService(MedicalDocumentRepository documents, DocumentStorage storage, MalwareScanner scanner,
                           MedicalVisitRepository visits, ExamOrderRepository orders, ClinicalAccess access, AuditService audit,
                           JobQueue jobs, DocumentExtractionRepository extractions, TransactionTemplate tx, AppProperties props) {
        this.jobs = jobs;
        this.extractions = extractions;
        this.tx = tx;
        this.extractionEnabled = props.extraction() == null || props.extraction().enabled();
        this.documents = documents;
        this.storage = storage;
        this.scanner = scanner;
        this.visits = visits;
        this.orders = orders;
        this.access = access;
        this.audit = audit;
    }

    private org.springframework.context.ApplicationEventPublisher events;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    void setEvents(org.springframework.context.ApplicationEventPublisher events) { this.events = events; }

    /** Published after a document is saved (e.g. so a DICOM file can be sent to the image archive). */
    public record Uploaded(MedicalDocument document) {}

    public MedicalDocument upload(TenantContext ctx, String patientId, MultipartFile file, UploadInput in) {
        access.requirePatient(ctx, patientId);
        if (file == null || file.isEmpty()) throw new BusinessException(ErrorCode.FILE_EMPTY, "Choose a file to upload.");
        String visitId = blankToNull(in.visitId());
        String orderId = blankToNull(in.orderId());
        if (visitId != null) {
            visits.findByIdAndClinicId(visitId, ctx.clinicId()).filter(v -> v.getPatientId().equals(patientId))
                    .orElseThrow(() -> new BusinessException(ErrorCode.VISIT_NOT_FOUND, "Visit not found for this patient."));
        }
        if (orderId != null) {
            var o = orders.findByIdAndClinicId(orderId, ctx.clinicId()).filter(x -> x.getPatientId().equals(patientId))
                    .orElseThrow(() -> new BusinessException(ErrorCode.ORDER_NOT_FOUND, "Order not found for this patient."));
            if (visitId == null) visitId = o.getVisitId();
        }

        FileTypeDetector.Detected type = detect(file);
        String id = new ObjectId().toHexString();

        // 1. Scan BEFORE anything is stored. Infected → rejected; scanner down → refused (fail closed).
        MalwareScanner.Result scan;
        try (InputStream toScan = file.getInputStream()) {
            scan = scanner.scan(toScan);
        } catch (MalwareScanner.ScannerUnavailableException e) {
            audit.record("DOCUMENT_UPLOAD", "MedicalDocument", id, AuditOutcome.FAILURE, Map.of("reason", "SCANNER_UNAVAILABLE"));
            throw new BusinessException(ErrorCode.SCANNER_UNAVAILABLE,
                    "The virus scanner is not available right now, so the file was not accepted. Try again in a few minutes.");
        } catch (IOException e) {
            throw new IllegalStateException("Could not read upload", e);
        }
        if (scan instanceof MalwareScanner.Infected inf) {
            audit.record("DOCUMENT_REJECTED", "MedicalDocument", id, AuditOutcome.DENIED,
                    Map.of("reason", "MALWARE", "signature", inf.signature(), "patientId", patientId));
            throw new BusinessException(ErrorCode.DOCUMENT_BLOCKED,
                    "This file contains a virus or malware and was rejected. It has not been saved.");
        }

        // 2. Store privately under a server-generated key, computing the checksum on the way.
        String key = ctx.organizationId() + "/" + ctx.clinicId() + "/" + patientId + "/" + id + "." + type.extension();
        String sha256;
        try (InputStream raw = file.getInputStream()) {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            storage.put(key, new DigestInputStream(raw, md), file.getSize(), type.contentType());
            sha256 = HexFormat.of().formatHex(md.digest());
        } catch (IOException | java.security.NoSuchAlgorithmException e) {
            throw new IllegalStateException("Upload failed", e);
        }

        var d = new MedicalDocument();
        d.setId(id);
        d.setOrganizationId(ctx.organizationId());
        d.setClinicId(ctx.clinicId());
        d.setPatientId(patientId);
        d.setVisitId(visitId);
        d.setOrderId(orderId);
        d.setDocumentType(in.documentType());
        d.setMediaKind(type.kind());
        d.setTitle(blankToNull(in.title()) != null ? in.title().trim() : defaultTitle(file.getOriginalFilename()));
        d.setDescription(blankToNull(in.description()));
        d.setTakenOn(in.takenOn());
        d.setOriginalFileName(safeFileName(file.getOriginalFilename(), type.extension()));
        d.setContentType(type.contentType());
        d.setSizeBytes(file.getSize());
        d.setSha256(sha256);
        d.setStorageKey(key);
        boolean scanned = scan instanceof MalwareScanner.Clean;
        d.setScanStatus(scanned ? ScanStatus.CLEAN : ScanStatus.NOT_SCANNED);
        if (scanned) {
            d.setScannedBy("ClamAV");
            d.setScannedAt(Instant.now());
        }
        boolean extractable = extractionEnabled && (type.kind() == MediaKind.PDF || type.kind() == MediaKind.IMAGE);
        d.setExtractionStatus(extractable ? ExtractionStatus.PENDING : ExtractionStatus.NOT_APPLICABLE);
        d.setUploadedBy(ctx.userId());
        d.setUploadedByName(access.displayName(ctx.userId()));
        try {
            // 3. Document + extraction job in one transaction (outbox): neither exists without the other.
            final MedicalDocument toSave = d;
            d = tx.execute(status -> {
                MedicalDocument saved = documents.insert(toSave);
                if (extractable) {
                    jobs.enqueue(DocumentExtractionJob.TYPE, ctx.organizationId(), ctx.clinicId(), Map.of("documentId", saved.getId()));
                }
                return saved;
            });
        } catch (RuntimeException e) {
            storage.delete(key); // never leave orphaned files behind
            throw e;
        }
        audit.record("DOCUMENT_UPLOADED", "MedicalDocument", id, AuditOutcome.SUCCESS,
                Map.of("patientId", patientId, "kind", type.kind().name(), "sizeBytes", file.getSize()));
        if (events != null) events.publishEvent(new Uploaded(d));
        return d;
    }

    public List<MedicalDocument> list(TenantContext ctx, String patientId, boolean includeRemoved) {
        access.requirePatient(ctx, patientId);
        return documents.findByClinicIdAndPatientIdOrderByCreatedAtDesc(ctx.clinicId(), patientId).stream()
                .filter(d -> includeRemoved || d.getStatus() == MedicalDocument.Status.ACTIVE)
                .toList();
    }

    public MedicalDocument get(TenantContext ctx, String id) {
        return require(ctx, id);
    }

    public Content open(TenantContext ctx, String id, boolean download) {
        var d = require(ctx, id);
        audit.record(download ? "DOCUMENT_DOWNLOADED" : "DOCUMENT_VIEWED", "MedicalDocument", id, AuditOutcome.SUCCESS,
                Map.of("patientId", d.getPatientId()));
        return new Content(d, storage.get(d.getStorageKey()));
    }

    public DocumentExtraction extraction(TenantContext ctx, String id) {
        var d = require(ctx, id);
        audit.record("DOCUMENT_TEXT_VIEWED", "MedicalDocument", id, AuditOutcome.SUCCESS, Map.of("patientId", d.getPatientId()));
        return extractions.findByDocumentIdAndClinicId(id, ctx.clinicId()).orElse(null);
    }

    /** Re-queues extraction, e.g. after installing Tesseract or after a failure. */
    public MedicalDocument retryExtraction(TenantContext ctx, String id) {
        var d = require(ctx, id);
        if (d.getMediaKind() != MediaKind.PDF && d.getMediaKind() != MediaKind.IMAGE) {
            throw new BusinessException(ErrorCode.EXTRACTION_NOT_AVAILABLE, "Text can only be extracted from PDFs and images.");
        }
        if (d.getExtractionStatus() == ExtractionStatus.PENDING) return d;
        d.setExtractionStatus(ExtractionStatus.PENDING);
        final MedicalDocument toSave = d;
        d = tx.execute(status -> {
            MedicalDocument saved = documents.save(toSave);
            jobs.enqueue(DocumentExtractionJob.TYPE, ctx.organizationId(), ctx.clinicId(), Map.of("documentId", saved.getId()));
            return saved;
        });
        audit.record("DOCUMENT_EXTRACTION_RETRY", "MedicalDocument", id, AuditOutcome.SUCCESS, Map.of());
        return d;
    }

    public MedicalDocument markEnteredInError(TenantContext ctx, String id, String reason) {
        var d = require(ctx, id);
        if (d.getStatus() == MedicalDocument.Status.ENTERED_IN_ERROR) return d;
        d.setStatus(MedicalDocument.Status.ENTERED_IN_ERROR);
        d.setRemovalReason(reason.trim());
        d.setRemovedBy(ctx.userId());
        d.setRemovedAt(Instant.now());
        d = documents.save(d);
        audit.record("DOCUMENT_ENTERED_IN_ERROR", "MedicalDocument", id, AuditOutcome.SUCCESS, Map.of("patientId", d.getPatientId()));
        return d;
    }

    private MedicalDocument require(TenantContext ctx, String id) {
        var d = documents.findByIdAndClinicId(id, ctx.clinicId()).orElseThrow(() -> {
            audit.record("DOCUMENT_ACCESS", "MedicalDocument", id, AuditOutcome.DENIED, Map.of("reason", "NOT_IN_CLINIC"));
            return new BusinessException(ErrorCode.DOCUMENT_NOT_FOUND, "Document not found.");
        });
        access.requirePatient(ctx, d.getPatientId());
        return d;
    }

    private static FileTypeDetector.Detected detect(MultipartFile file) {
        try (InputStream in = new BufferedInputStream(file.getInputStream())) {
            byte[] head = new byte[FileTypeDetector.HEAD_BYTES];
            int n = in.readNBytes(head, 0, head.length);
            return FileTypeDetector.detect(head, n).orElseThrow(() -> new BusinessException(ErrorCode.UNSUPPORTED_FILE_TYPE,
                    "Only images (JPEG, PNG, WebP, HEIC, GIF), PDF, DICOM and videos (MP4, MOV, WebM) can be uploaded."));
        } catch (IOException e) {
            throw new IllegalStateException("Could not read upload", e);
        }
    }

    /** Keeps a readable name for downloads, stripped of paths and control characters, with the detected extension. */
    static String safeFileName(String original, String ext) {
        String base = original == null ? "document" : original.replaceAll(".*[/\\\\]", "");
        base = base.replaceAll("[\\p{Cntrl}\"<>:|?*]", "").trim();
        int dot = base.lastIndexOf('.');
        if (dot > 0) base = base.substring(0, dot);
        if (base.isBlank()) base = "document";
        if (base.length() > 120) base = base.substring(0, 120);
        return base + "." + ext;
    }

    private static String defaultTitle(String original) {
        String n = safeFileName(original, "x");
        return n.substring(0, n.length() - 2);
    }

    private static String blankToNull(String s) { return s == null || s.isBlank() ? null : s.trim(); }
}
