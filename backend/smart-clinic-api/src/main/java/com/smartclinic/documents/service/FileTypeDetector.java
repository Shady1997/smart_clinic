package com.smartclinic.documents.service;

import com.smartclinic.documents.domain.MediaKind;

import java.nio.charset.StandardCharsets;
import java.util.Optional;

/**
 * Identifies allowed formats from their leading bytes ("magic numbers"). The client-supplied
 * content type and file extension are ignored, so a renamed executable is rejected.
 */
public final class FileTypeDetector {
    public static final int HEAD_BYTES = 160;

    public record Detected(MediaKind kind, String contentType, String extension) {}

    private FileTypeDetector() {}

    public static Optional<Detected> detect(byte[] h, int n) {
        if (n >= 3 && u(h[0]) == 0xFF && u(h[1]) == 0xD8 && u(h[2]) == 0xFF) return of(MediaKind.IMAGE, "image/jpeg", "jpg");
        if (n >= 8 && u(h[0]) == 0x89 && h[1] == 'P' && h[2] == 'N' && h[3] == 'G' && h[4] == 0x0D && h[5] == 0x0A) return of(MediaKind.IMAGE, "image/png", "png");
        if (n >= 12 && ascii(h, 0, 4).equals("RIFF") && ascii(h, 8, 4).equals("WEBP")) return of(MediaKind.IMAGE, "image/webp", "webp");
        if (n >= 6 && (ascii(h, 0, 6).equals("GIF87a") || ascii(h, 0, 6).equals("GIF89a"))) return of(MediaKind.IMAGE, "image/gif", "gif");
        if (n >= 5 && ascii(h, 0, 5).equals("%PDF-")) return of(MediaKind.PDF, "application/pdf", "pdf");
        // DICOM Part 10: 128-byte preamble followed by "DICM".
        if (n >= 132 && ascii(h, 128, 4).equals("DICM")) return of(MediaKind.DICOM, "application/dicom", "dcm");
        if (n >= 12 && ascii(h, 4, 4).equals("ftyp")) {
            String brand = ascii(h, 8, 4);
            if (brand.startsWith("heic") || brand.startsWith("heix") || brand.startsWith("mif1")) return of(MediaKind.IMAGE, "image/heic", "heic");
            if (brand.startsWith("qt")) return of(MediaKind.VIDEO, "video/quicktime", "mov");
            return of(MediaKind.VIDEO, "video/mp4", "mp4");
        }
        if (n >= 4 && u(h[0]) == 0x1A && u(h[1]) == 0x45 && u(h[2]) == 0xDF && u(h[3]) == 0xA3) return of(MediaKind.VIDEO, "video/webm", "webm");
        return Optional.empty();
    }

    private static Optional<Detected> of(MediaKind k, String ct, String ext) { return Optional.of(new Detected(k, ct, ext)); }
    private static int u(byte b) { return b & 0xFF; }
    private static String ascii(byte[] h, int off, int len) {
        if (h.length < off + len) return "";
        return new String(h, off, len, StandardCharsets.ISO_8859_1);
    }
}
