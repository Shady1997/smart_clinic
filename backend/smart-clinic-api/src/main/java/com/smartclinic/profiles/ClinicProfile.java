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
 * The clinic's public page (its "website"): draft → preview → publish, like the doctor profile.
 * The web address (slug) takes effect immediately; hiding the clinic hides the page too.
 */
@Getter
@Setter
@Document("clinic_profiles")
public class ClinicProfile extends BaseDocument {
    @Indexed(unique = true)
    private String clinicId;
    private String organizationId;
    @Indexed(unique = true, sparse = true)
    private String slug;
    private Content draft = new Content();
    private Content published;
    private Instant publishedAt;

    @Getter
    @Setter
    public static class Content {
        private String tagline;
        private String about;
        private String logoId;
        private String coverId;
        /** Shown on the page; empty = the clinic's phone. */
        private String phone;
        /** WhatsApp number in international form, e.g. +201001234567. Adds a "Chat on WhatsApp" button. */
        private String whatsapp;
        private String email;
        /** A Google Maps (or other map) link to the clinic. */
        private String mapUrl;
        /** Directions, e.g. "2nd floor, above the pharmacy". */
        private String addressNote;
        private List<String> specialtyCodes = new ArrayList<>();
        private List<String> services = new ArrayList<>();
        private List<String> facilities = new ArrayList<>();
        private List<String> insurance = new ArrayList<>();
        private String workingHoursNote;
    }
}
