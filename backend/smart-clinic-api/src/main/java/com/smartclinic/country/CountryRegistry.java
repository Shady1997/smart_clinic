package com.smartclinic.country;

import com.smartclinic.common.error.BusinessException;
import com.smartclinic.common.error.ErrorCode;
import org.springframework.stereotype.Component;

import java.util.*;

@Component
public class CountryRegistry {
    private final Map<String, CountryProfile> profiles = new LinkedHashMap<>();

    public CountryRegistry() {
        List<String> arEn = List.of("ar", "en");
        add(new CountryProfile("EG", "EGP", 2, "Africa/Cairo", "+20", "EG_NATIONAL_ID", arEn, false, List.of("PAYMOB", "STRIPE"), "123"));
        add(new CountryProfile("SA", "SAR", 2, "Asia/Riyadh", "+966", "SA_NATIONAL_ID", arEn, false, List.of("STRIPE"), "997"));
        add(new CountryProfile("AE", "AED", 2, "Asia/Dubai", "+971", "AE_EMIRATES_ID", arEn, false, List.of("STRIPE"), "998"));
        add(new CountryProfile("JO", "JOD", 3, "Asia/Amman", "+962", "GENERIC", arEn, false, List.of("STRIPE"), "911"));
        add(new CountryProfile("KW", "KWD", 3, "Asia/Kuwait", "+965", "GENERIC", arEn, false, List.of("STRIPE"), "112"));
        add(new CountryProfile("BH", "BHD", 3, "Asia/Bahrain", "+973", "GENERIC", arEn, false, List.of("STRIPE"), "999"));
        add(new CountryProfile("QA", "QAR", 2, "Asia/Qatar", "+974", "GENERIC", arEn, false, List.of("STRIPE"), "999"));
        add(new CountryProfile("OM", "OMR", 3, "Asia/Muscat", "+968", "GENERIC", arEn, false, List.of("STRIPE"), "9999"));
    }

    private void add(CountryProfile p) { profiles.put(p.code(), p); }

    public CountryProfile require(String code) {
        var p = code == null ? null : profiles.get(code.toUpperCase(Locale.ROOT));
        if (p == null) throw new BusinessException(ErrorCode.VALIDATION_FAILED, "This country is not supported yet.");
        return p;
    }

    public Collection<CountryProfile> all() { return profiles.values(); }
}
