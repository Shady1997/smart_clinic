package com.smartclinic.profiles;

import com.smartclinic.common.model.BaseDocument;
import lombok.Getter;
import lombok.Setter;
import org.springframework.data.mongodb.core.index.Indexed;
import org.springframework.data.mongodb.core.mapping.Document;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

/**
 * What patients see about a doctor, the same at every clinic the doctor works in. The doctor edits a draft,
 * previews it exactly as patients will see it, then publishes; patients only ever see the published copy.
 */
@Getter
@Setter
@Document("doctor_profiles")
public class DoctorProfile extends BaseDocument {
    @Indexed(unique = true)
    private String userId;
    private Content draft = new Content();
    private Content published;
    private Instant publishedAt;

    @Getter
    @Setter
    public static class Content {
        /** e.g. "Dr.", "Prof. Dr.", "Consultant", "د.", "أ.د." */
        private String title;
        /** Name as shown to patients; empty = the account name. */
        private String displayName;
        private String specialtyCode;
        /** One line under the name, e.g. "Consultant cardiologist — Ain Shams University". */
        private String headline;
        private String bio;
        private List<String> education = new ArrayList<>();
        private Integer experienceYears;
        private List<String> languages = new ArrayList<>();
        private List<String> services = new ArrayList<>();
        /** Optional photo (ProfileImage id). */
        private String photoId;
    }
}
