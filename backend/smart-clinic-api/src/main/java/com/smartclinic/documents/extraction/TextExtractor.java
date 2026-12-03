package com.smartclinic.documents.extraction;

import com.smartclinic.config.AppProperties;
import com.smartclinic.documents.domain.MediaKind;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.rendering.ImageType;
import org.apache.pdfbox.rendering.PDFRenderer;
import org.apache.pdfbox.text.PDFTextStripper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;

/**
 * Text from PDFs (text layer via PDFBox) and from images / scanned PDFs (Tesseract OCR, Arabic + English).
 * Tesseract is invoked as a command-line tool so no native Java bindings are needed.
 */
@Component
public class TextExtractor {
    public record Result(DocumentExtraction.Method method, String text, int pageCount, int pagesProcessed, boolean truncated) {}

    /** Thrown when the OCR engine isn't installed or can't start; extraction is marked UNAVAILABLE. */
    public static class OcrUnavailableException extends Exception {
        public OcrUnavailableException(String m, Throwable c) { super(m, c); }
    }

    /** The file itself can't be read (corrupt, encrypted, unsupported image). Retrying won't help. */
    public static class UnreadableDocumentException extends Exception {
        public UnreadableDocumentException(String m, Throwable c) { super(m, c); }
    }

    private static final Logger log = LoggerFactory.getLogger(TextExtractor.class);
    static final int MAX_CHARS = 200_000;
    /** Below this average per page a PDF is treated as scanned and sent to OCR. */
    private static final int MIN_TEXT_CHARS_PER_PAGE = 40;

    private final AppProperties.Extraction cfg;

    public TextExtractor(AppProperties props) {
        this.cfg = props.extraction();
    }

    public Result extract(MediaKind kind, InputStream content) throws IOException, OcrUnavailableException, UnreadableDocumentException {
        Path tmp = Files.createTempFile("sc-extract-", kind == MediaKind.PDF ? ".pdf" : ".img");
        try {
            Files.copy(content, tmp, java.nio.file.StandardCopyOption.REPLACE_EXISTING);
            return switch (kind) {
                case PDF -> fromPdf(tmp);
                case IMAGE -> {
                    String text = ocr(tmp);
                    yield new Result(DocumentExtraction.Method.OCR, cap(text), 1, 1, text.length() > MAX_CHARS);
                }
                default -> throw new IllegalArgumentException("Not extractable: " + kind);
            };
        } finally {
            Files.deleteIfExists(tmp);
        }
    }

    private Result fromPdf(Path file) throws IOException, OcrUnavailableException, UnreadableDocumentException {
        PDDocument loaded;
        try {
            loaded = Loader.loadPDF(file.toFile());
        } catch (IOException e) {
            throw new UnreadableDocumentException("PDF can't be opened (corrupt or password-protected)", e);
        }
        try (PDDocument pdf = loaded) {
            int pages = pdf.getNumberOfPages();
            String layer = new PDFTextStripper().getText(pdf);
            if (layer.strip().length() >= (long) MIN_TEXT_CHARS_PER_PAGE * Math.max(1, pages)) {
                return new Result(DocumentExtraction.Method.PDF_TEXT, cap(layer.strip()), pages, pages, layer.length() > MAX_CHARS);
            }
            // Scanned PDF: render pages and OCR them.
            int limit = Math.min(pages, Math.max(1, cfg.maxPages()));
            PDFRenderer renderer = new PDFRenderer(pdf);
            List<String> parts = new ArrayList<>();
            for (int i = 0; i < limit; i++) {
                BufferedImage img = renderer.renderImageWithDPI(i, 300, ImageType.GRAY);
                Path png = Files.createTempFile("sc-page-", ".png");
                try {
                    ImageIO.write(img, "png", png.toFile());
                    parts.add(ocr(png).strip());
                } finally {
                    Files.deleteIfExists(png);
                }
            }
            String text = String.join("\n\n", parts);
            return new Result(DocumentExtraction.Method.OCR, cap(text), pages, limit, pages > limit || text.length() > MAX_CHARS);
        }
    }

    private String ocr(Path image) throws IOException, OcrUnavailableException, UnreadableDocumentException {
        ProcessBuilder pb = new ProcessBuilder(cfg.tesseractCommand(), image.toString(), "stdout", "-l", cfg.languages(), "--psm", "3");
        pb.redirectError(ProcessBuilder.Redirect.DISCARD);
        Process p;
        try {
            p = pb.start();
        } catch (IOException e) {
            throw new OcrUnavailableException("Tesseract is not installed", e);
        }
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        Thread reader = new Thread(() -> {
            try { p.getInputStream().transferTo(out); } catch (IOException ignored) { }
        });
        reader.start();
        try {
            if (!p.waitFor(cfg.timeout().toMillis(), TimeUnit.MILLISECONDS)) {
                p.destroyForcibly();
                throw new IOException("OCR timed out");
            }
            reader.join(5_000);
        } catch (InterruptedException e) {
            p.destroyForcibly();
            Thread.currentThread().interrupt();
            throw new IOException("OCR interrupted", e);
        }
        if (p.exitValue() != 0) {
            // Exit code 1 with no output usually means an unsupported image format or a missing language pack.
            log.warn("Tesseract exited with {}", p.exitValue());
            throw new UnreadableDocumentException("OCR could not read the image (exit " + p.exitValue() + ")", null);
        }
        return out.toString(StandardCharsets.UTF_8);
    }

    private static String cap(String s) {
        return s.length() > MAX_CHARS ? s.substring(0, MAX_CHARS) : s;
    }
}
