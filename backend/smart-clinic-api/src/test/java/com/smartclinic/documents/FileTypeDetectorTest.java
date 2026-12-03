package com.smartclinic.documents;

import com.smartclinic.documents.domain.MediaKind;
import com.smartclinic.documents.service.FileTypeDetector;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;

import static org.assertj.core.api.Assertions.assertThat;

class FileTypeDetectorTest {
    static byte[] bytes(int... b) { byte[] out = new byte[Math.max(b.length, 16)]; for (int i = 0; i < b.length; i++) out[i] = (byte) b[i]; return out; }
    static byte[] ascii(String s) { byte[] out = new byte[Math.max(s.length(), 16)]; System.arraycopy(s.getBytes(StandardCharsets.ISO_8859_1), 0, out, 0, s.length()); return out; }

    @Test
    void recognisesAllowedTypesByContentNotName() {
        assertThat(FileTypeDetector.detect(bytes(0xFF, 0xD8, 0xFF, 0xE0), 16).orElseThrow().contentType()).isEqualTo("image/jpeg");
        assertThat(FileTypeDetector.detect(bytes(0x89, 'P', 'N', 'G', 0x0D, 0x0A, 0x1A, 0x0A), 16).orElseThrow().extension()).isEqualTo("png");
        assertThat(FileTypeDetector.detect(ascii("%PDF-1.7"), 16).orElseThrow().kind()).isEqualTo(MediaKind.PDF);
        assertThat(FileTypeDetector.detect(ascii("GIF89a"), 16).orElseThrow().contentType()).isEqualTo("image/gif");
        assertThat(FileTypeDetector.detect(ascii("RIFF\0\0\0\0WEBP"), 16).orElseThrow().contentType()).isEqualTo("image/webp");
        assertThat(FileTypeDetector.detect(ascii("\0\0\0\u0018ftypheic"), 16).orElseThrow().contentType()).isEqualTo("image/heic");
        assertThat(FileTypeDetector.detect(ascii("\0\0\0\u0018ftypisom"), 16).orElseThrow().kind()).isEqualTo(MediaKind.VIDEO);
        byte[] dicom = new byte[140];
        System.arraycopy("DICM".getBytes(StandardCharsets.ISO_8859_1), 0, dicom, 128, 4);
        assertThat(FileTypeDetector.detect(dicom, 140).orElseThrow().kind()).isEqualTo(MediaKind.DICOM);
    }

    @Test
    void rejectsExecutablesScriptsAndTruncatedHeaders() {
        assertThat(FileTypeDetector.detect(ascii("MZ\u0090\0"), 16)).isEmpty();                 // Windows executable
        assertThat(FileTypeDetector.detect(ascii("<html><script>"), 16)).isEmpty();
        assertThat(FileTypeDetector.detect(ascii("PK\u0003\u0004"), 16)).isEmpty();             // zip / docx
        assertThat(FileTypeDetector.detect(bytes(0xFF, 0xD8, 0xFF), 2)).isEmpty();             // only 2 bytes read
        assertThat(FileTypeDetector.detect(new byte[0], 0)).isEmpty();
    }
}
