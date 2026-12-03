package com.smartclinic.patients.identity;

import com.smartclinic.common.error.BusinessException;
import com.smartclinic.common.error.ErrorCode;
import com.smartclinic.common.model.Digits;
import org.springframework.stereotype.Component;

/**
 * Fallback for countries without a dedicated parser yet (SC-043). Normalizes only;
 * add SA_NATIONAL_ID, AE_EMIRATES_ID, etc. as proper implementations before launch there.
 */
@Component
public class GenericNationalIdParser implements NationalIdParser {
    @Override
    public String scheme() { return "GENERIC"; }

    @Override
    public ParsedNationalId parse(String raw) {
        String id = Digits.toAscii(raw == null ? "" : raw).replaceAll("[\\s-]", "").toUpperCase();
        if (!id.matches("^[A-Z0-9]{5,20}$")) {
            throw new BusinessException(ErrorCode.NATIONAL_ID_INVALID, "Enter the ID using letters and digits only.");
        }
        return new ParsedNationalId(id, null, null);
    }
}
