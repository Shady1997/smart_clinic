package com.smartclinic.patients.domain;

import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
public class Demographics {
    private String fullName;
    private String phone;
    private String email;
    private String city;
    private String addressDetails;
    private String preferredLanguage;
    private String emergencyContactName;
    private String emergencyContactPhone;
    /** The patient agreed to booking confirmations and reminders on WhatsApp. */
    private Boolean whatsappOptIn;
}
