package com.smartclinic.patients.identity;

import com.smartclinic.patients.domain.Gender;

import java.time.LocalDate;

/** Result of country-specific parsing. dateOfBirth/gender are null when the scheme does not encode them. */
public record ParsedNationalId(String normalized, LocalDate dateOfBirth, Gender gender) {}
