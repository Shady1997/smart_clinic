package com.smartclinic.documents.service;

/** Public access to the document module's file-name sanitiser for other modules (e.g. chat attachments). */
public final class DocumentServiceNames {
    private DocumentServiceNames() {}

    public static String safe(String original, String ext) {
        return DocumentService.safeFileName(original, ext);
    }
}
