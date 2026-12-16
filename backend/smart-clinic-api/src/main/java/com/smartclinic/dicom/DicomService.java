package com.smartclinic.dicom;

import com.smartclinic.audit.AuditOutcome;
import com.smartclinic.audit.AuditService;
import com.smartclinic.authorization.TenantContext;
import com.smartclinic.config.AppProperties;
import com.smartclinic.common.error.BusinessException;
import com.smartclinic.common.error.ErrorCode;
import com.smartclinic.documents.domain.MediaKind;
import com.smartclinic.documents.domain.MedicalDocument;
import com.smartclinic.documents.repo.MedicalDocumentRepository;
import com.smartclinic.documents.service.DocumentService;
import com.smartclinic.documents.storage.DocumentStorage;
import com.smartclinic.jobs.BackgroundJob;
import com.smartclinic.jobs.JobHandler;
import com.smartclinic.jobs.JobQueue;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Service;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.io.InputStream;
import java.net.URI;
import java.net.URLDecoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.Map;
import java.util.Optional;

/**
 * DICOM images: uploaded .dcm files are copied to the image archive (Orthanc), and a doctor who may see the document
 * gets a 30-minute browser pass for that one study, checked by nginx on every viewer request (see web.conf).
 */
@Service
public class DicomService implements JobHandler {
    public record ViewerLinks(String ohif, String stone, String studyUid) {}
    record Pass(String userId, String clinicId, String studyUid, long expiresAt) {}

    public static final String JOB = "DICOM_FORWARD";
    public static final String COOKIE = "sc_dicom";
    static final Duration PASS_TTL = Duration.ofMinutes(30);

    private final boolean enabled;
    private final String orthancUrl;
    private final String basicAuth;
    private final byte[] passKey;
    private final MedicalDocumentRepository documents;
    private final DocumentStorage storage;
    private final DocumentService documentService;
    private final JobQueue jobs;
    private final ObjectMapper mapper;
    private final AuditService audit;
    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build();

    public DicomService(@Value("${app.dicom.enabled:false}") boolean enabled, @Value("${app.dicom.orthanc-url:http://orthanc:8042}") String orthancUrl,
                        @Value("${app.dicom.username:}") String username, @Value("${app.dicom.password:}") String password,
                        AppProperties props, MedicalDocumentRepository documents, DocumentStorage storage, DocumentService documentService,
                        JobQueue jobs, ObjectMapper mapper, AuditService audit) {
        this.enabled = enabled;
        this.orthancUrl = orthancUrl.replaceAll("/+$", "");
        this.basicAuth = username == null || username.isBlank() ? null
                : "Basic " + Base64.getEncoder().encodeToString((username + ":" + password).getBytes(StandardCharsets.UTF_8));
        this.passKey = sha256("dicom-viewer-pass:" + props.security().jwtSecret());
        this.documents = documents;
        this.storage = storage;
        this.documentService = documentService;
        this.jobs = jobs;
        this.mapper = mapper;
        this.audit = audit;
    }

    public boolean enabled() { return enabled; }

    @EventListener
    public void on(DocumentService.Uploaded e) {
        MedicalDocument d = e.document();
        if (!enabled || d.getMediaKind() != MediaKind.DICOM) return;
        d.setDicomStatus("PENDING");
        documents.save(d);
        jobs.enqueue(JOB, d.getOrganizationId(), d.getClinicId(), Map.of("documentId", d.getId()));
    }

    @Override
    public String type() { return JOB; }

    /** Sends the file to Orthanc and remembers the study it belongs to. Safe to repeat: Orthanc answers AlreadyStored. */
    @Override
    public void handle(BackgroundJob job) throws Exception {
        MedicalDocument d = documents.findById(job.getPayload().get("documentId")).orElse(null);
        if (d == null || !enabled) return;
        byte[] bytes;
        try (InputStream in = storage.get(d.getStorageKey())) { bytes = in.readAllBytes(); }
        HttpResponse<String> r = http.send(request("/instances").header("Content-Type", "application/dicom")
                .POST(HttpRequest.BodyPublishers.ofByteArray(bytes)).build(), HttpResponse.BodyHandlers.ofString());
        if (r.statusCode() / 100 != 2) throw new IllegalStateException("Orthanc answered " + r.statusCode());
        String studyId = mapper.readTree(r.body()).path("ParentStudy").asString();
        HttpResponse<String> s = http.send(request("/studies/" + studyId).GET().build(), HttpResponse.BodyHandlers.ofString());
        if (s.statusCode() / 100 != 2) throw new IllegalStateException("Orthanc answered " + s.statusCode());
        JsonNode tags = mapper.readTree(s.body()).path("MainDicomTags");
        d.setOrthancStudyId(studyId);
        d.setDicomStudyUid(tags.path("StudyInstanceUID").asString());
        d.setDicomStatus("STORED");
        documents.save(d);
    }

    @Override
    public void onDead(BackgroundJob job) {
        documents.findById(job.getPayload().get("documentId")).ifPresent(d -> {
            d.setDicomStatus("FAILED");
            documents.save(d);
        });
    }

    /** For a doctor allowed to see the document: viewer addresses and the pass (set as an HttpOnly cookie by the controller). */
    public Map.Entry<ViewerLinks, String> openViewer(TenantContext ctx, String documentId) {
        if (!enabled) throw new BusinessException(ErrorCode.VALIDATION_FAILED, "The image viewer is not installed on this server.");
        MedicalDocument d = documentService.get(ctx, documentId);
        if (d.getMediaKind() != MediaKind.DICOM) throw new BusinessException(ErrorCode.VALIDATION_FAILED, "Only DICOM files open in the image viewer.");
        if (d.getDicomStudyUid() == null) throw new BusinessException(ErrorCode.VALIDATION_FAILED, "This scan is still being prepared for the viewer. Try again in a minute.");
        String uid = d.getDicomStudyUid();
        String pass = sign(new Pass(ctx.userId(), ctx.clinicId(), uid, Instant.now().plus(PASS_TTL).getEpochSecond()));
        audit.record("DICOM_VIEWED", "MedicalDocument", documentId, AuditOutcome.SUCCESS, Map.of("patientId", d.getPatientId()));
        return Map.entry(new ViewerLinks("/ohif/viewer?StudyInstanceUIDs=" + uid, "/stone-webviewer/index.html?study=" + uid, uid), pass);
    }

    /**
     * nginx asks this for every viewer request. Allowed: the viewer's own files, and DICOMweb requests that name the
     * study on the pass. Anything that could list other studies is refused.
     */
    public boolean authorize(String passValue, String originalUri) {
        Optional<Pass> p = verify(passValue);
        if (p.isEmpty() || originalUri == null) return false;
        return allowed(p.get().studyUid(), originalUri);
    }

    /** The access rule for one study, on the address the browser asked for. */
    static boolean allowed(String uid, String originalUri) {
        String uri = URLDecoder.decode(originalUri, StandardCharsets.UTF_8);
        String path = uri.contains("?") ? uri.substring(0, uri.indexOf('?')) : uri;
        if (path.contains("..")) return false;
        if (path.startsWith("/ohif/") || path.startsWith("/stone-webviewer/")) {
            // Viewer pages and assets; if a study is named in the address it must be the one on the pass.
            return !uri.contains("StudyInstanceUIDs=") && !uri.contains("study=") || uri.contains(uid);
        }
        if (path.startsWith("/dicom-web/studies/")) return path.startsWith("/dicom-web/studies/" + uid + "/") || path.equals("/dicom-web/studies/" + uid);
        if (path.equals("/dicom-web/studies") || path.equals("/dicom-web/series") || path.equals("/dicom-web/instances")) {
            return uri.contains("StudyInstanceUID=" + uid);
        }
        return false;
    }

    String sign(Pass p) {
        String body = Base64.getUrlEncoder().withoutPadding().encodeToString(
                (p.userId() + "|" + p.clinicId() + "|" + p.studyUid() + "|" + p.expiresAt()).getBytes(StandardCharsets.UTF_8));
        return body + "." + Base64.getUrlEncoder().withoutPadding().encodeToString(hmac(body));
    }

    Optional<Pass> verify(String token) {
        if (token == null || !token.contains(".")) return Optional.empty();
        String body = token.substring(0, token.indexOf('.'));
        byte[] sig;
        try {
            sig = Base64.getUrlDecoder().decode(token.substring(token.indexOf('.') + 1));
        } catch (IllegalArgumentException e) {
            return Optional.empty();
        }
        if (!MessageDigest.isEqual(sig, hmac(body))) return Optional.empty();
        String[] f = new String(Base64.getUrlDecoder().decode(body), StandardCharsets.UTF_8).split("\\|");
        if (f.length != 4) return Optional.empty();
        long exp = Long.parseLong(f[3]);
        if (exp < Instant.now().getEpochSecond()) return Optional.empty();
        return Optional.of(new Pass(f[0], f[1], f[2], exp));
    }

    private byte[] hmac(String s) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(passKey, "HmacSHA256"));
            return mac.doFinal(s.getBytes(StandardCharsets.UTF_8));
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    private HttpRequest.Builder request(String path) {
        var b = HttpRequest.newBuilder(URI.create(orthancUrl + path)).timeout(Duration.ofSeconds(60));
        if (basicAuth != null) b.header("Authorization", basicAuth);
        return b;
    }

    private static byte[] sha256(String s) {
        try {
            return MessageDigest.getInstance("SHA-256").digest(s.getBytes(StandardCharsets.UTF_8));
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }
}
