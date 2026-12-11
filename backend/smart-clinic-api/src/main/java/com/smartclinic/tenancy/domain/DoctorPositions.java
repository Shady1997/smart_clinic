package com.smartclinic.tenancy.domain;

import com.smartclinic.common.error.BusinessException;
import com.smartclinic.common.error.ErrorCode;

import java.util.List;

/** A doctor's position in the organization, shown to patients (names: positions.CODE in the web app). */
public final class DoctorPositions {
    public static final List<String> CODES = List.of(
            "HEAD_OF_DEPARTMENT", "CONSULTANT", "SPECIALIST", "GENERAL_PRACTITIONER", "RESIDENT", "VISITING");

    private DoctorPositions() {}

    /** null/blank → null; unknown → VALIDATION_FAILED. */
    public static String requireKnown(String code) {
        if (code == null || code.isBlank()) return null;
        String c = code.trim();
        if (!CODES.contains(c)) throw new BusinessException(ErrorCode.VALIDATION_FAILED, "Choose a position from the list.");
        return c;
    }
}
