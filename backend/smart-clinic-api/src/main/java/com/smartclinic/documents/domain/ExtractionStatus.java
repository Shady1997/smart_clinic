package com.smartclinic.documents.domain;

/**
 * NOT_APPLICABLE: video/DICOM. UNAVAILABLE: the OCR engine isn't installed on this server.
 * FAILED: the file couldn't be read after all retries.
 */
public enum ExtractionStatus { NOT_APPLICABLE, PENDING, COMPLETED, FAILED, UNAVAILABLE }
