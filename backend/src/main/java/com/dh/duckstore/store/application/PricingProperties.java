package com.dh.duckstore.store.application;

import com.dh.duckstore.store.domain.CountryCode;
import com.dh.duckstore.store.pricing.DestinationRates;
import org.springframework.boot.context.properties.ConfigurationProperties;

import java.math.BigDecimal;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Destination rates from application.yml (duckstore.pricing.*). Converted and checked by
 * {@link #toDestinationRates()} at start-up: an unknown country code or a rate outside 0..1
 * stops the application instead of producing wrong prices.
 */
@ConfigurationProperties(prefix = "duckstore.pricing")
public record PricingProperties(String policyVersion, Map<String, BigDecimal> destinationRates, BigDecimal defaultDestinationRate) {

    public PricingProperties {
        if (policyVersion == null || policyVersion.isBlank()) {
            throw new IllegalArgumentException("duckstore.pricing.policy-version is required");
        }
        if (destinationRates == null || destinationRates.isEmpty()) {
            throw new IllegalArgumentException("duckstore.pricing.destination-rates is required");
        }
        if (defaultDestinationRate == null) {
            throw new IllegalArgumentException("duckstore.pricing.default-destination-rate is required");
        }
    }

    public DestinationRates toDestinationRates() {
        Map<CountryCode, BigDecimal> rates = new LinkedHashMap<>();
        destinationRates.forEach((code, rate) -> {
            CountryCode country = CountryCode.parse(code).orElseThrow(() ->
                    new IllegalArgumentException("duckstore.pricing.destination-rates: '" + code + "' is not an ISO country code"));
            if (rates.put(country, rate) != null) {
                throw new IllegalArgumentException("duckstore.pricing.destination-rates: " + country + " is listed twice");
            }
        });
        return new DestinationRates(rates, defaultDestinationRate);
    }
}
