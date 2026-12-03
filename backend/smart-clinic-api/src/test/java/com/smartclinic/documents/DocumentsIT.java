package com.smartclinic.documents;

import com.jayway.jsonpath.JsonPath;
import com.smartclinic.support.IntegrationTestBase;
import com.smartclinic.tenancy.domain.ClinicMembership;
import com.smartclinic.tenancy.repo.ClinicMembershipRepository;
import com.smartclinic.tenancy.repo.PlatformUserLookup;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.request.MockMultipartHttpServletRequestBuilder;

import java.time.Instant;
import java.util.Arrays;
import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/** Epic 07: upload validation, linking, secure streaming, permissions, isolation and retirement. */
class DocumentsIT extends IntegrationTestBase {
    static final byte[] PNG = {(byte) 0x89, 'P', 'N', 'G', 0x0D, 0x0A, 0x1A, 0x0A, 0, 0, 0, 13, 'I', 'H', 'D', 'R', 1, 2, 3, 4};
    static final byte[] PDF = "%PDF-1.4\n1 0 obj << >> endobj\ntrailer << >>\n%%EOF".getBytes();
    static final byte[] EXE = {'M', 'Z', (byte) 0x90, 0, 3, 0, 0, 0};

    @Autowired ClinicMembershipRepository clinicMembers;
    @Autowired PlatformUserLookup userLookup;

    Tenant clinic;
    String patientId;

    @BeforeEach
    void setUp() throws Exception {
        clinic = onboard(uniqueEmail("dr.docs"), "Docs Clinic");
        patientId = JsonPath.read(mvc.perform(scoped(post("/api/v1/patients"), clinic)
                        .content("{\"fullName\":\"Hany Adel\"}"))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString(), "$.data.id");
    }

    private MockMultipartHttpServletRequestBuilder upload(Tenant t, String pid, String name, String declaredType, byte[] bytes) {
        var b = multipart("/api/v1/patients/" + pid + "/documents").file(new MockMultipartFile("file", name, declaredType, bytes));
        b.header("Authorization", "Bearer " + t.token()).header("X-Organization-Id", t.orgId()).header("X-Clinic-Id", t.clinicId());
        return b;
    }

    @Test
    void uploadDetectsTypeFromContentAndStreamsBack() throws Exception {
        String body = mvc.perform(upload(clinic, patientId, "chest-xray.png", "application/octet-stream", PNG)
                        .param("documentType", "IMAGING").param("title", "Chest X-ray PA").param("takenOn", "2026-11-20"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.mediaKind").value("IMAGE"))
                .andExpect(jsonPath("$.data.contentType").value("image/png"))
                .andExpect(jsonPath("$.data.scanStatus").value("NOT_SCANNED"))
                .andExpect(jsonPath("$.data.storageKey").exists())
                .andReturn().getResponse().getContentAsString();
        String id = JsonPath.read(body, "$.data.id");
        assertThat((String) JsonPath.read(body, "$.data.sha256")).hasSize(64);

        byte[] back = mvc.perform(get("/api/v1/documents/" + id + "/content")
                        .header("Authorization", "Bearer " + clinic.token())
                        .header("X-Organization-Id", clinic.orgId()).header("X-Clinic-Id", clinic.clinicId()))
                .andExpect(status().isOk())
                .andExpect(header().string("Content-Type", "image/png"))
                .andExpect(header().string("X-Content-Type-Options", "nosniff"))
                .andExpect(header().string("Cache-Control", org.hamcrest.Matchers.containsString("no-store")))
                .andReturn().getResponse().getContentAsByteArray();
        assertThat(Arrays.equals(back, PNG)).isTrue();
    }

    @Test
    void rejectsDisallowedAndDisguisedFiles() throws Exception {
        mvc.perform(upload(clinic, patientId, "setup.exe", "application/x-msdownload", EXE).param("documentType", "OTHER"))
                .andExpect(status().isUnsupportedMediaType())
                .andExpect(jsonPath("$.error.code").value("UNSUPPORTED_FILE_TYPE"));
        // An executable renamed to .pdf with a PDF content type is still rejected.
        mvc.perform(upload(clinic, patientId, "lab-report.pdf", "application/pdf", EXE).param("documentType", "LAB_REPORT"))
                .andExpect(status().isUnsupportedMediaType());
        mvc.perform(upload(clinic, patientId, "empty.pdf", "application/pdf", new byte[0]).param("documentType", "LAB_REPORT"))
                .andExpect(status().isBadRequest());
        mvc.perform(upload(clinic, patientId, "r.pdf", "application/pdf", PDF).param("documentType", "NOT_A_TYPE"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void attachesToVisitAndOrderOfSamePatientOnly() throws Exception {
        String visitId = JsonPath.read(mvc.perform(scoped(post("/api/v1/patients/" + patientId + "/visits"), clinic)
                .content("{\"visitType\":\"NEW_PROBLEM\"}")).andReturn().getResponse().getContentAsString(), "$.data.id");
        String orderId = JsonPath.read(mvc.perform(scoped(post("/api/v1/visits/" + visitId + "/orders"), clinic)
                .content("{\"category\":\"LABORATORY\",\"testName\":\"CBC\"}")).andReturn().getResponse().getContentAsString(), "$.data.id");

        mvc.perform(upload(clinic, patientId, "cbc.pdf", "application/pdf", PDF)
                        .param("documentType", "LAB_REPORT").param("orderId", orderId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.orderId").value(orderId))
                .andExpect(jsonPath("$.data.visitId").value(visitId))
                .andExpect(jsonPath("$.data.mediaKind").value("PDF"));

        // The order belongs to another patient → refused.
        String other = JsonPath.read(mvc.perform(scoped(post("/api/v1/patients"), clinic).content("{\"fullName\":\"Other Person\"}"))
                .andReturn().getResponse().getContentAsString(), "$.data.id");
        mvc.perform(upload(clinic, other, "cbc.pdf", "application/pdf", PDF)
                        .param("documentType", "LAB_REPORT").param("orderId", orderId))
                .andExpect(status().isNotFound());
    }

    @Test
    void permissionsIsolationAndRetirement() throws Exception {
        String id = JsonPath.read(mvc.perform(upload(clinic, patientId, "photo.png", "image/png", PNG)
                .param("documentType", "CLINICAL_PHOTO")).andReturn().getResponse().getContentAsString(), "$.data.id");

        // Another organization: neither metadata nor content.
        Tenant other = onboard(uniqueEmail("dr.docs.other"), "Elsewhere");
        mvc.perform(scoped(get("/api/v1/documents/" + id), other)).andExpect(status().isNotFound());
        mvc.perform(scoped(get("/api/v1/documents/" + id + "/content"), other)).andExpect(status().isNotFound());
        mvc.perform(upload(other, patientId, "x.png", "image/png", PNG).param("documentType", "OTHER")).andExpect(status().isNotFound());

        // Receptionist: no document permissions at all.
        Tenant reception = member("reception", "RECEPTIONIST");
        mvc.perform(scoped(get("/api/v1/patients/" + patientId + "/documents"), reception)).andExpect(status().isForbidden());

        // Medical assistant: can upload and list, but opening file content needs DOCUMENT_DOWNLOAD.
        Tenant assistant = member("assistant.docs", "MEDICAL_ASSISTANT");
        mvc.perform(upload(assistant, patientId, "scan.pdf", "application/pdf", PDF).param("documentType", "REFERRAL")).andExpect(status().isOk());
        mvc.perform(scoped(get("/api/v1/documents/" + id + "/content"), assistant)).andExpect(status().isForbidden());

        // Entered in error: hidden by default, kept on record.
        mvc.perform(scoped(post("/api/v1/documents/" + id + "/entered-in-error"), clinic).content("{\"reason\":\"Wrong patient\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("ENTERED_IN_ERROR"));
        String visible = mvc.perform(scoped(get("/api/v1/patients/" + patientId + "/documents"), clinic))
                .andReturn().getResponse().getContentAsString();
        assertThat((List<String>) JsonPath.read(visible, "$.data[*].id")).doesNotContain(id);
        String all = mvc.perform(scoped(get("/api/v1/patients/" + patientId + "/documents").param("includeRemoved", "true"), clinic))
                .andReturn().getResponse().getContentAsString();
        assertThat((List<String>) JsonPath.read(all, "$.data[*].id")).contains(id);
    }

    /** Builds a small but valid one-page PDF with a text layer (correct xref offsets). */
    static byte[] textPdf(String line) {
        String content = "BT /F1 12 Tf 72 720 Td (" + line + ") Tj ET";
        String[] objs = {
                "<< /Type /Catalog /Pages 2 0 R >>",
                "<< /Type /Pages /Kids [3 0 R] /Count 1 >>",
                "<< /Type /Page /Parent 2 0 R /MediaBox [0 0 612 792] /Contents 4 0 R /Resources << /Font << /F1 5 0 R >> >> >>",
                "<< /Length " + content.length() + " >>\nstream\n" + content + "\nendstream",
                "<< /Type /Font /Subtype /Type1 /BaseFont /Helvetica >>"};
        StringBuilder pdf = new StringBuilder("%PDF-1.4\n");
        int[] offsets = new int[objs.length];
        for (int i = 0; i < objs.length; i++) {
            offsets[i] = pdf.length();
            pdf.append(i + 1).append(" 0 obj\n").append(objs[i]).append("\nendobj\n");
        }
        int xref = pdf.length();
        pdf.append("xref\n0 ").append(objs.length + 1).append("\n0000000000 65535 f \n");
        for (int o : offsets) pdf.append(String.format("%010d 00000 n \n", o));
        pdf.append("trailer\n<< /Size ").append(objs.length + 1).append(" /Root 1 0 R >>\nstartxref\n").append(xref).append("\n%%EOF\n");
        return pdf.toString().getBytes(java.nio.charset.StandardCharsets.ISO_8859_1);
    }

    @Test
    void pdfTextIsExtractedInTheBackground() throws Exception {
        String line = "Hemoglobin 13.2 g/dL  WBC 7.8  Platelets 250  Glucose 92 mg/dL";
        String id = JsonPath.read(mvc.perform(upload(clinic, patientId, "cbc.pdf", "application/pdf", textPdf(line))
                        .param("documentType", "LAB_REPORT"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.extractionStatus").value("PENDING"))
                .andReturn().getResponse().getContentAsString(), "$.data.id");

        String status = "PENDING";
        for (int i = 0; i < 30 && status.equals("PENDING"); i++) {
            Thread.sleep(1000);
            status = JsonPath.read(mvc.perform(scoped(get("/api/v1/documents/" + id), clinic))
                    .andReturn().getResponse().getContentAsString(), "$.data.extractionStatus");
        }
        assertThat(status).isEqualTo("COMPLETED");
        String x = mvc.perform(scoped(get("/api/v1/documents/" + id + "/extraction"), clinic))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        assertThat((String) JsonPath.read(x, "$.data.method")).isEqualTo("PDF_TEXT");
        assertThat((String) JsonPath.read(x, "$.data.text")).contains("Hemoglobin 13.2");

        // Extracted text is file content: assistants (no DOCUMENT_DOWNLOAD) can't read it.
        Tenant assistant = member("assistant.ocr", "MEDICAL_ASSISTANT");
        mvc.perform(scoped(get("/api/v1/documents/" + id + "/extraction"), assistant)).andExpect(status().isForbidden());
    }

    @Test
    void imagesAreQueuedForOcr() throws Exception {
        String id = JsonPath.read(mvc.perform(upload(clinic, patientId, "report.png", "image/png", PNG)
                        .param("documentType", "LAB_REPORT"))
                .andExpect(jsonPath("$.data.extractionStatus").value("PENDING"))
                .andReturn().getResponse().getContentAsString(), "$.data.id");
        String status = "PENDING";
        for (int i = 0; i < 30 && status.equals("PENDING"); i++) {
            Thread.sleep(1000);
            status = JsonPath.read(mvc.perform(scoped(get("/api/v1/documents/" + id), clinic))
                    .andReturn().getResponse().getContentAsString(), "$.data.extractionStatus");
        }
        // UNAVAILABLE when Tesseract isn't installed on the test machine; FAILED/COMPLETED otherwise
        // (the tiny test PNG has no real pixels). Either way the job finished and didn't hang.
        assertThat(status).isIn("UNAVAILABLE", "FAILED", "COMPLETED");
    }

    private Tenant member(String prefix, String role) throws Exception {
        String email = uniqueEmail(prefix);
        register(email, "DOCTOR");
        var cm = new ClinicMembership();
        cm.setOrganizationId(clinic.orgId());
        cm.setClinicId(clinic.clinicId());
        cm.setUserId(userLookup.idForEmail(email));
        cm.setRoles(Set.of(role));
        cm.setJoinedAt(Instant.now());
        clinicMembers.save(cm);
        return new Tenant(login(email).token(), clinic.orgId(), clinic.clinicId());
    }
}
