package com.smartclinic.ops.checks;

import lombok.Getter;
import lombok.Setter;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.mapping.Document;

import java.time.Instant;
import java.util.Map;

/**
 * Result of an automatic operations check, e.g. the nightly backup restore test (written by the restore-test job
 * in deploy/k8s or infrastructure/backup/restore-test.sh). Shown in the platform admin console.
 */
@Getter
@Setter
@Document("ops_checks")
public class OpsCheck {
    @Id
    private String id;
    /** RESTORE_TEST, … */
    private String type;
    private boolean ok;
    private Instant at;
    /** Plain-language summary, e.g. "Restored db-2026-12-13.archive.gz: 41 collections, 12,345 documents". */
    private String summary;
    private Map<String, Object> details;
}
