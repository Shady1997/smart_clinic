package com.smartclinic.dicom;

/** Test access to package-private helpers. */
public final class DicomAccess {
    private DicomAccess() {}
    public static boolean allowed(String uid, String uri) { return DicomService.allowed(uid, uri); }
}
