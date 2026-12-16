package com.dh.duckstore.store.application;

import com.dh.duckstore.store.domain.CountryCode;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.LinkedHashMap;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** A bad pricing configuration must stop the application at start-up, never produce wrong prices. */
class PricingPropertiesTest {

    private static PricingProperties props(Map<String, BigDecimal> rates, String defaultRate) {
        return new PricingProperties("v1", rates, defaultRate == null ? null : new BigDecimal(defaultRate));
    }

    @Test
    void the_shipped_configuration_is_valid() {
        var rates = props(Map.of("US", new BigDecimal("0.18"), "bo", new BigDecimal("0.13"), "IN", new BigDecimal("0.19")), "0.15")
                .toDestinationRates();
        assertThat(rates.rateFor(new CountryCode("US"))).isEqualByComparingTo("0.18");
        assertThat(rates.rateFor(new CountryCode("BO"))).isEqualByComparingTo("0.13");
        assertThat(rates.rateFor(new CountryCode("DE"))).isEqualByComparingTo("0.15");
    }

    @Test
    void an_unknown_country_code_fails() {
        assertThatThrownBy(() -> props(Map.of("XX", BigDecimal.ONE), "0.15").toDestinationRates())
                .hasMessageContaining("XX");
    }

    @Test
    void a_rate_outside_0_to_1_fails() {
        assertThatThrownBy(() -> props(Map.of("US", new BigDecimal("18")), "0.15").toDestinationRates())
                .hasMessageContaining("between 0 and 1");
        assertThatThrownBy(() -> props(Map.of("US", new BigDecimal("0.18")), "-0.1").toDestinationRates())
                .hasMessageContaining("between 0 and 1");
    }

    @Test
    void the_same_country_twice_fails() {
        Map<String, BigDecimal> rates = new LinkedHashMap<>();
        rates.put("US", new BigDecimal("0.18"));
        rates.put("usa", new BigDecimal("0.20"));
        assertThatThrownBy(() -> props(rates, "0.15").toDestinationRates()).hasMessageContaining("twice");
    }

    @Test
    void missing_settings_fail() {
        assertThatThrownBy(() -> new PricingProperties(" ", Map.of("US", BigDecimal.ONE), BigDecimal.ONE))
                .hasMessageContaining("policy-version");
        assertThatThrownBy(() -> props(Map.of(), "0.15")).hasMessageContaining("destination-rates");
        assertThatThrownBy(() -> props(Map.of("US", BigDecimal.ONE), null)).hasMessageContaining("default-destination-rate");
    }
}
