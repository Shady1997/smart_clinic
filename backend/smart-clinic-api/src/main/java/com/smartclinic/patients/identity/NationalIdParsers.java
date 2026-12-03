package com.smartclinic.patients.identity;

import com.smartclinic.country.CountryRegistry;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

@Component
public class NationalIdParsers {
    private final Map<String, NationalIdParser> byScheme;
    private final CountryRegistry countries;

    public NationalIdParsers(List<NationalIdParser> parsers, CountryRegistry countries) {
        this.byScheme = parsers.stream().collect(Collectors.toMap(NationalIdParser::scheme, Function.identity()));
        this.countries = countries;
    }

    public ParsedNationalId parse(String countryCode, String raw) {
        String scheme = countries.require(countryCode).nationalIdScheme();
        return byScheme.getOrDefault(scheme, byScheme.get("GENERIC")).parse(raw);
    }
}
