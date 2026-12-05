package com.smartclinic.specialty;

import com.smartclinic.common.error.BusinessException;
import com.smartclinic.common.error.ErrorCode;

import java.util.*;

/**
 * Specialty codes clinics and doctors can choose. Names are translated in the web app (specialties.CODE).
 * The first six have built-in visit templates; the others use the general-practice template.
 */
public final class Specialties {
    public static final List<String> CODES = List.of(
            "ALLERGY_IMMUNOLOGY", "ANDROLOGY", "CARDIOLOGY", "CARDIOTHORACIC_SURGERY", "CHEST_RESPIRATORY", "DENTISTRY",
            "DERMATOLOGY", "ENDOCRINOLOGY", "ENT", "FAMILY_MEDICINE", "GASTROENTEROLOGY", "GENERAL_PRACTICE",
            "GENERAL_SURGERY", "GERIATRICS", "GYNECOLOGY", "HEMATOLOGY", "HEPATOLOGY", "INTERNAL_MEDICINE",
            "IVF_INFERTILITY", "NEPHROLOGY", "NEUROLOGY", "NUTRITION", "ONCOLOGY", "OPHTHALMOLOGY", "ORTHOPEDICS",
            "PEDIATRICS", "SPEECH_THERAPY", "PLASTIC_SURGERY", "PSYCHIATRY", "RHEUMATOLOGY", "UROLOGY",
            "PHYSIOTHERAPY", "LABORATORY", "RADIOLOGY", "LASER", "HOME_CARE", "MEDICAL_CENTER", "EMERGENCY");

    private static final Set<String> SET = Set.copyOf(CODES);

    private Specialties() {}

    public static boolean isKnown(String code) { return code != null && SET.contains(code); }

    /** null/blank → null; unknown → VALIDATION_FAILED. */
    public static String requireKnown(String code) {
        if (code == null || code.isBlank()) return null;
        if (!SET.contains(code.trim())) throw new BusinessException(ErrorCode.VALIDATION_FAILED, "Choose a specialty from the list.");
        return code.trim();
    }

    /** Distinct known codes, in the order given; unknown codes are rejected. At most 10. */
    public static List<String> requireKnown(Collection<String> codes) {
        if (codes == null) return List.of();
        LinkedHashSet<String> out = new LinkedHashSet<>();
        for (String c : codes) {
            String k = requireKnown(c);
            if (k != null) out.add(k);
        }
        if (out.size() > 10) throw new BusinessException(ErrorCode.VALIDATION_FAILED, "Choose up to 10 specialties.");
        return List.copyOf(out);
    }
}
