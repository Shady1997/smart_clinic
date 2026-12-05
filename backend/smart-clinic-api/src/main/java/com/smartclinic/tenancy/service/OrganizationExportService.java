package com.smartclinic.tenancy.service;

import com.smartclinic.audit.AuditOutcome;
import com.smartclinic.audit.AuditService;
import com.smartclinic.authorization.SystemRole;
import com.smartclinic.authorization.TenantContext;
import com.smartclinic.common.error.BusinessException;
import com.smartclinic.common.error.ErrorCode;
import org.bson.Document;
import org.bson.json.JsonMode;
import org.bson.json.JsonWriterSettings;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.io.OutputStream;
import java.io.Writer;
import java.io.OutputStreamWriter;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

/**
 * The organization owner downloads all of the organization's data as JSON files in one ZIP: the clinic's data
 * belongs to the clinic. Uploaded files (scans, photos) are not inside; they are in the server backup.
 */
@Service
public class OrganizationExportService {
    static final List<String> COLLECTIONS = List.of("clinics", "clinic_profiles", "clinic_memberships", "roles", "doctor_schedules",
            "patient_clinic_links", "patient_consents", "appointments", "medical_visits", "visit_amendments", "history_entries",
            "exam_orders", "prescriptions", "medical_documents", "followup_plans", "cash_entries", "cash_day_closes",
            "payment_transactions", "specialty_templates");

    private final MongoTemplate mongo;
    private final AuditService audit;

    public OrganizationExportService(MongoTemplate mongo, AuditService audit) {
        this.mongo = mongo;
        this.audit = audit;
    }

    public void requireOwner(TenantContext ctx, String organizationId) {
        TenantGuard.sameOrganization(ctx, organizationId);
        if (!ctx.organizationRoles().contains(SystemRole.ORG_OWNER.name())) {
            throw new BusinessException(ErrorCode.PERMISSION_DENIED, "Only the organization owner can download all data.");
        }
        audit.record("ORGANIZATION_EXPORTED", "Organization", organizationId, AuditOutcome.SUCCESS, Map.of());
    }

    public void write(String organizationId, OutputStream out) throws IOException {
        var json = JsonWriterSettings.builder().outputMode(JsonMode.RELAXED).indent(false).build();
        try (var zip = new ZipOutputStream(out, StandardCharsets.UTF_8)) {
            zip.putNextEntry(new ZipEntry("README.txt"));
            zip.write(("Smart Clinic data export\nOrganization: " + organizationId + "\nCreated: " + Instant.now()
                    + "\nOne JSON file per data type (one record per line). Uploaded files are not included; they are in the server backup.\n")
                    .getBytes(StandardCharsets.UTF_8));
            zip.closeEntry();
            var org = mongo.findById(organizationId, Document.class, "organizations");
            zip.putNextEntry(new ZipEntry("organization.json"));
            zip.write((org == null ? "{}" : org.toJson(json)).getBytes(StandardCharsets.UTF_8));
            zip.closeEntry();
            for (String c : COLLECTIONS) {
                zip.putNextEntry(new ZipEntry(c + ".jsonl"));
                Writer w = new OutputStreamWriter(zip, StandardCharsets.UTF_8);
                try (var docs = mongo.stream(new Query(Criteria.where("organizationId").is(organizationId)), Document.class, c)) {
                    docs.forEach(d -> {
                        try {
                            w.write(d.toJson(json));
                            w.write('\n');
                        } catch (IOException e) {
                            throw new java.io.UncheckedIOException(e);
                        }
                    });
                }
                w.flush();
                zip.closeEntry();
            }
        }
    }
}
