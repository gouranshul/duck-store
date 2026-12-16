package com.dh.duckstore.store.pricing;

import com.dh.duckstore.store.domain.CountryCode;

import java.math.BigDecimal;
import java.util.Map;
import java.util.Objects;

/**
 * Destination surcharge per country (brief 3c, rules 6-9), with a default for every other country.
 * Rates are validated when created, so a bad configuration stops the application from starting.
 */
public final class DestinationRates {

    private static final BigDecimal MIN = BigDecimal.ZERO;
    private static final BigDecimal MAX = BigDecimal.ONE;

    private final Map<CountryCode, BigDecimal> byCountry;
    private final BigDecimal defaultRate;

    public DestinationRates(Map<CountryCode, BigDecimal> byCountry, BigDecimal defaultRate) {
        Objects.requireNonNull(byCountry, "byCountry");
        this.defaultRate = checked("default", defaultRate);
        byCountry.forEach((country, rate) -> checked(String.valueOf(country), rate));
        this.byCountry = Map.copyOf(byCountry);
    }

    /** The rates stated in the brief. */
    public static DestinationRates standard() {
        return new DestinationRates(Map.of(
                new CountryCode("US"), new BigDecimal("0.18"),
                new CountryCode("BO"), new BigDecimal("0.13"),
                new CountryCode("IN"), new BigDecimal("0.19")),
                new BigDecimal("0.15"));
    }

    public BigDecimal rateFor(CountryCode country) {
        return byCountry.getOrDefault(country, defaultRate);
    }

    public boolean hasSpecificRate(CountryCode country) {
        return byCountry.containsKey(country);
    }

    private static BigDecimal checked(String name, BigDecimal rate) {
        if (rate == null || rate.compareTo(MIN) < 0 || rate.compareTo(MAX) > 0) {
            throw new IllegalArgumentException("Destination rate for " + name + " must be between 0 and 1, was " + rate);
        }
        return rate;
    }
}
