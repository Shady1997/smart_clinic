package com.smartclinic.documents.domain;

import com.smartclinic.common.model.BaseDocument;
import lombok.Getter;
import lombok.Setter;
import org.springframework.data.mongodb.core.index.CompoundIndex;
import org.springframework.data.mongodb.core.index.CompoundIndexes;
import org.springframework.data.mongodb.core.mapping.Document;

import java.time.Instant;
import java.time.LocalDate;

/**
 * Blueprint 4.9: metadata only — the file itself is in private object storage under storageKey.
 * Documents are never deleted by users; wrong uploads are marked ENTERED_IN_ERROR and hidden,
 * while the stored file is retained per the country retention profile.
 */
@Getter
@Setter
@Document("medical_documents")
@CompoundIndexes({
        @CompoundIndex(name = "clinic_patient_time", def = "{'clinicId': 1, 'patientId': 1, 'createdAt': -1}"),
        @CompoundIndex(name = "clinic_visit", def = "{'clinicId': 1, 'visitId': 1}"),
        @CompoundIndex(name = "clinic_order", def = "{'clinicId': 1, 'orderId': 1}")
})
public class MedicalDocument extends BaseDocument {
    public enum Status { ACTIVE, ENTERED_IN_ERROR }

    private String organizationId;
    private String clinicId;
    private String patientId;
    private String visitId;
    private String orderId;
    private DocumentType documentType;
    private MediaKind mediaKind;
    private String title;
    private String description;
    /** Date the study/report was produced (may differ from upload date). */
    private LocalDate takenOn;
    private String originalFileName;
    /** Detected from the file's bytes, not taken from the client. */
    private String contentType;
    private long sizeBytes;
    private String sha256;
    private String storageKey;
    private ScanStatus scanStatus;
    /** Name of the virus signature engine result, e.g. "ClamAV"; null when not scanned. */
    private String scannedBy;
    private Instant scannedAt;
    private ExtractionStatus extractionStatus = ExtractionStatus.NOT_APPLICABLE;
    private Status status = Status.ACTIVE;
    private String uploadedBy;
    private String uploadedByName;
    private String removalReason;
    private String removedBy;
    private Instant removedAt;
    /** DICOM files are also stored in the image archive (Orthanc) when it is installed, for the web viewer. */
    private String dicomStatus;
    private String dicomStudyUid;
    private String orthancStudyId;
}
