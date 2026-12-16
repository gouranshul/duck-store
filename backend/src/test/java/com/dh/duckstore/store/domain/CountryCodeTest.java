package com.dh.duckstore.store.domain;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;

class CountryCodeTest {

    @ParameterizedTest(name = "''{0}'' -> {1}")
    @CsvSource({"US, US", "us, US", "USA, US", "usa, US", "' in ', IN", "Bo, BO", "DE, DE"})
    void accepts_iso_codes_case_insensitively(String input, String expected) {
        assertThat(CountryCode.parse(input)).map(CountryCode::value).contains(expected);
    }

    @ParameterizedTest(name = "''{0}'' is rejected")
    @NullAndEmptySource
    @ValueSource(strings = {" ", "XX", "U", "USAA", "India", "United States", "IND", "U S", "1N"})
    void rejects_anything_else(String input) {
        assertThat(CountryCode.parse(input)).isEmpty();
        assertThat(CountryCode.isValid(input)).isFalse();
    }
}
