package com.smartclinic.website;

import lombok.Getter;
import lombok.Setter;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.index.Indexed;
import org.springframework.data.mongodb.core.mapping.Document;

import java.time.Instant;

/**
 * The clinic's website on top of its public page (/c/{slug}): colours, search-engine text, which sections show
 * (prices from the service catalog, reviews, the assistant) and an optional own domain (www.myclinic.com).
 */
@Getter
@Setter
@Document("clinic_websites")
public class ClinicWebsite {
    @Id
    private String clinicId;
    private String organizationId;
    /** Brand colour, e.g. #0B6E99. */
    private String primaryColor;
    private String heroTitle;
    private String seoTitle;
    private String seoDescription;
    private boolean showPrices;
    private boolean showReviews = true;
    private boolean showAssistant = true;
    @Indexed(unique = true, sparse = true)
    private String customDomain;
    /** Put this in a DNS TXT record at _smartclinic.<domain> to prove the domain is yours. */
    private String domainToken;
    private boolean domainVerified;
    private Instant domainVerifiedAt;
    private Instant updatedAt;
}
