package com.smartclinic.patients.identity;

import com.smartclinic.common.error.BusinessException;
import com.smartclinic.common.error.ErrorCode;
import com.smartclinic.common.model.Digits;
import com.smartclinic.patients.domain.Gender;
import org.springframework.stereotype.Component;

import java.time.DateTimeException;
import java.time.LocalDate;
import java.util.Set;

/**
 * Egyptian 14-digit national ID: C YYMMDD GG SSS G K
 *  C  = century (2 → 1900s, 3 → 2000s), YYMMDD = date of birth, GG = governorate,
 *  13th digit odd = male / even = female, K = check digit.
 * The check-digit algorithm is not officially published, so it is not validated here (SC-042).
 * Structural validity does not prove identity; verification is a separate workflow.
 */
@Component
public class EgyptianNationalIdParser implements NationalIdParser {
    private static final Set<String> GOVERNORATES = Set.of(
            "01", "02", "03", "04", "11", "12", "13", "14", "15", "16", "17", "18", "19",
            "21", "22", "23", "24", "25", "26", "27", "28", "29", "31", "32", "33", "34", "35", "88");

    @Override
    public String scheme() { return "EG_NATIONAL_ID"; }

    @Override
    public ParsedNationalId parse(String raw) {
        String id = Digits.toAscii(raw == null ? "" : raw).replaceAll("[\\s-]", "");
        if (!id.matches("^[23]\\d{13}$")) throw invalid("Egyptian national IDs have 14 digits and start with 2 or 3.");
        int century = id.charAt(0) == '2' ? 1900 : 2000;
        LocalDate dob;
        try {
            dob = LocalDate.of(century + Integer.parseInt(id.substring(1, 3)),
                    Integer.parseInt(id.substring(3, 5)), Integer.parseInt(id.substring(5, 7)));
        } catch (DateTimeException e) {
            throw invalid("The birth date inside this national ID is not a real date.");
        }
        if (dob.isAfter(LocalDate.now())) throw invalid("The birth date inside this national ID is in the future.");
        if (!GOVERNORATES.contains(id.substring(7, 9))) throw invalid("The governorate code in this national ID is not recognized.");
        Gender g = (id.charAt(12) - '0') % 2 == 1 ? Gender.MALE : Gender.FEMALE;
        return new ParsedNationalId(id, dob, g);
    }

    private static BusinessException invalid(String msg) {
        return new BusinessException(ErrorCode.NATIONAL_ID_INVALID, msg);
    }
}
