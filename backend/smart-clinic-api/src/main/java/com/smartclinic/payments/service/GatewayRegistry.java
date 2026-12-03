package com.smartclinic.payments.service;

import com.smartclinic.common.error.BusinessException;
import com.smartclinic.common.error.ErrorCode;
import com.smartclinic.country.CountryRegistry;
import com.smartclinic.payments.gateway.PaymentGateway;
import com.smartclinic.payments.gateway.SandboxGateway;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;
import java.util.stream.Collectors;

/** Picks a provider per country and currency from the enabled adapters (blueprint 9.3). */
@Component
public class GatewayRegistry {
    private final Map<String, PaymentGateway> byCode;
    private final CountryRegistry countries;

    public GatewayRegistry(List<PaymentGateway> gateways, CountryRegistry countries) {
        this.byCode = gateways.stream().collect(Collectors.toMap(PaymentGateway::code, Function.identity()));
        this.countries = countries;
    }

    public PaymentGateway select(String countryCode, String currency) {
        for (String code : countries.require(countryCode).paymentProviders()) {
            var g = byCode.get(code);
            if (g != null && g.supportsCurrency(currency)) return g;
        }
        var sandbox = byCode.get(SandboxGateway.CODE);
        if (sandbox != null) return sandbox;
        throw new BusinessException(ErrorCode.NO_PAYMENT_PROVIDER, "Online payment isn't set up for this clinic yet.");
    }

    public Optional<PaymentGateway> byCode(String code) {
        return Optional.ofNullable(byCode.get(code == null ? "" : code.toUpperCase()));
    }

    public boolean anyEnabled() { return !byCode.isEmpty(); }
}
