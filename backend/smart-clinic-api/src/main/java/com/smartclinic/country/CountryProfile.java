package com.smartclinic.country;

import java.util.List;

/**
 * Per-country configuration (blueprint 9.1). Seeded in code for the starter;
 * move to the country_configs collection + super-admin UI (SC-161).
 * Compliance profiles are placeholders until legal review signs off each market.
 */
public record CountryProfile(
        String code,
        String currency,
        int currencyMinorDigits,
        String defaultTimezone,
        String phonePrefix,
        String nationalIdScheme,
        List<String> languages,
        boolean launchApproved,
        /** Payment providers to try for this country, in order of preference. */
        List<String> paymentProviders,
        /** Ambulance / medical emergency number shown in urgent chat. */
        String emergencyNumber) {}
