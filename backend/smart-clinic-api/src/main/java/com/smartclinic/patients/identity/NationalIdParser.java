package com.smartclinic.patients.identity;

/** One implementation per national ID scheme (blueprint 9.1: never apply one country's parser to another). */
public interface NationalIdParser {
    String scheme();

    /** @throws com.smartclinic.common.error.BusinessException with NATIONAL_ID_INVALID */
    ParsedNationalId parse(String raw);
}
