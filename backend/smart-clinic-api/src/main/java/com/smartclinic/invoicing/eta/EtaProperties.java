package com.smartclinic.invoicing.eta;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Egyptian Tax Authority e-receipts (paid/official service, off by default).
 * provider: log (write the receipt to the API log — for testing) | api (send to ETA).
 * environment: preprod (ETA's test system) | production.
 */
@ConfigurationProperties(prefix = "app.eta")
public record EtaProperties(boolean enabled, String provider, String environment) {
    public boolean on() { return enabled; }
    public boolean live() { return "api".equalsIgnoreCase(provider); }
    public String apiBase() { return "production".equalsIgnoreCase(environment) ? "https://api.invoicing.eta.gov.eg" : "https://api.preprod.invoicing.eta.gov.eg"; }
    public String idBase() { return "production".equalsIgnoreCase(environment) ? "https://id.eta.gov.eg" : "https://id.preprod.eta.gov.eg"; }
}
