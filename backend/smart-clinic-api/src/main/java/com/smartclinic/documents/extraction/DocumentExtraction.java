package com.smartclinic.documents.extraction;

import lombok.Getter;
import lombok.Setter;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.index.Indexed;
import org.springframework.data.mongodb.core.mapping.Document;

import java.time.Instant;

/**
 * Machine-extracted text of a document (blueprint collection document_extractions).
 * Kept separate from the document metadata because it can be large. It is unreviewed,
 * automatically generated text and must be shown as such; the original file remains the source of truth.
 */
@Getter
@Setter
@Document("document_extractions")
public class DocumentExtraction {
    public enum Method { PDF_TEXT, OCR }

    @Id
    private String id;
    @Indexed(unique = true)
    private String documentId;
    private String organizationId;
    private String clinicId;
    private String patientId;
    private Method method;
    private String languages;
    private int pageCount;
    private int pagesProcessed;
    private boolean truncated;
    private String text;
    private int characterCount;
    private Instant completedAt;
}
