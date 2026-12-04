package com.smartclinic.tenancy.domain;

import com.smartclinic.common.model.BaseDocument;
import lombok.Getter;
import lombok.Setter;
import org.springframework.data.mongodb.core.index.CompoundIndex;
import org.springframework.data.mongodb.core.index.Indexed;
import org.springframework.data.mongodb.core.mapping.Document;

import java.util.List;

@Getter
@Setter
@Document("clinics")
@CompoundIndex(name = "org_code", def = "{'organizationId': 1, 'code': 1}", unique = true)
public class Clinic extends BaseDocument {
    @Indexed
    private String organizationId;
    private String name;
    private String code;
    private String countryCode;
    private Address address = new Address();
    private Contact contact = new Contact();
    private String timezone;
    private String currency;
    private List<String> languages = List.of("ar", "en");
    private String specialtyCode;
    private OrganizationStatus status = OrganizationStatus.ACTIVE;
    /** Shown in the patients' clinic directory. Null (older clinics) counts as listed. */
    private Boolean listedInDirectory;

    public boolean listed() { return !Boolean.FALSE.equals(listedInDirectory); }

    @Getter @Setter
    public static class Address {
        private String city;
        private String area;
        private String street;
        private String postalCode;
    }

    @Getter @Setter
    public static class Contact {
        private String phone;
        private String email;
    }
}
