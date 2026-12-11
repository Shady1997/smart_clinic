package com.smartclinic.profiles;

import java.time.Instant;
import java.util.List;

/** What patients see. Business details only — never patients or clinical data. */
public final class PublicViews {
    private PublicViews() {}

    public record Hours(String day, String start, String end) {}

    public record PublicDoctor(String userId, String title, String name, String specialtyCode, String headline, String bio,
                               List<String> education, Integer experienceYears, List<String> languages, List<String> services,
                               String photoUrl, boolean bookable, long feeMinor, long onlinePriceMinor, int onlineDiscountPercent,
                               boolean requirePrepayment, int slotMinutes, List<Hours> hours, String position) {}

    public record PublicClinicPage(String clinicId, String slug, String name, String organizationName,
                                   String city, String area, String street, String addressNote, String mapUrl,
                                   String phone, String whatsapp, String email,
                                   String tagline, String about, String logoUrl, String coverUrl,
                                   String specialtyCode, List<String> specialtyCodes, List<String> services, List<String> facilities,
                                   List<String> insurance, String workingHoursNote, String currency, String timezone,
                                   List<PublicDoctor> doctors, boolean listed, boolean preview) {}

    /** Letterhead for printed prescriptions and receipts. */
    public record PrintHeader(String clinicName, String logoUrl, String address, String phone, String doctorTitle, String doctorName,
                              String doctorSpecialtyCode, String doctorHeadline, List<String> doctorEducation) {}

    /** Editor view: the draft being edited, what patients see now, and whether they differ. */
    public record DoctorProfileView(DoctorProfile.Content draft, DoctorProfile.Content published, Instant publishedAt,
                                    boolean unpublishedChanges, String draftPhotoUrl, String accountName) {}

    public record ClinicProfileView(String clinicId, String slug, ClinicProfile.Content draft, ClinicProfile.Content published,
                                    Instant publishedAt, boolean unpublishedChanges, String draftLogoUrl, String draftCoverUrl,
                                    boolean listed, String clinicName) {}
}
