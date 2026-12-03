package com.smartclinic.specialty;

import org.springframework.data.annotation.CreatedBy;
import org.springframework.data.annotation.CreatedDate;
import org.springframework.data.annotation.Id;
import org.springframework.data.annotation.LastModifiedDate;
import lombok.Getter;
import lombok.Setter;
import org.springframework.data.mongodb.core.index.CompoundIndex;
import org.springframework.data.mongodb.core.index.CompoundIndexes;
import org.springframework.data.mongodb.core.mapping.Document;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

/**
 * A versioned set of structured fields for one specialty (blueprint 6.6). Platform templates have no
 * organizationId; organizations can publish their own. A PUBLISHED version is never edited again —
 * changes become a new version — and every visit stores the code+version it was recorded with, so
 * template changes can't alter historical visits (SC-076).
 */
@Getter
@Setter
@Document("specialty_templates")
@CompoundIndexes({
        @CompoundIndex(name = "owner_code_version", def = "{'ownerKey': 1, 'code': 1, 'version': 1}", unique = true),
        @CompoundIndex(name = "owner_status", def = "{'ownerKey': 1, 'status': 1}")
})
public class SpecialtyTemplate {
    public enum Status { DRAFT, PUBLISHED, RETIRED }

    // Not a BaseDocument: "version" here is the template's own version number (part of the unique key and the API),
    // so optimistic locking uses a separately named field.
    @Id
    private String id;
    @CreatedDate
    private Instant createdAt;
    @LastModifiedDate
    private Instant updatedAt;
    @CreatedBy
    private String createdBy;
    @org.springframework.data.annotation.Version
    private Long revision;

    /** "PLATFORM" or the organization id; part of the unique key so codes can repeat across owners. */
    private String ownerKey;
    private String organizationId;
    private String code;
    private int version;
    private Status status = Status.DRAFT;
    private Text name = new Text();
    private String specialtyCode;
    private List<Section> sections = new ArrayList<>();
    /** Specialty guidance for AI assistance (Epic 09, SC-075). Reviewed clinical text, not instructions to users. */
    private String aiGuidance;
    private String basedOn;
    private Instant publishedAt;
    private String publishedBy;

    @Getter @Setter
    public static class Text {
        private String en;
        private String ar;
    }

    @Getter @Setter
    public static class Section {
        private String key;
        private Text title = new Text();
        private List<Field> fields = new ArrayList<>();
    }

    @Getter @Setter
    public static class Field {
        public enum Type { TEXT, TEXTAREA, NUMBER, SELECT, MULTISELECT, BOOLEAN, DATE, SCALE }

        private String key;
        private Type type;
        private Text label = new Text();
        private Text help;
        private String unit;
        private Double min;
        private Double max;
        private Double step;
        private boolean required;
        private List<Option> options = new ArrayList<>();
    }

    @Getter @Setter
    public static class Option {
        private String value;
        private Text label = new Text();
    }
}
