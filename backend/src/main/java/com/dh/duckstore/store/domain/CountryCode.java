package com.dh.duckstore.store.domain;

import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * A destination country as an ISO 3166-1 alpha-2 code ("US", "BO", "IN").
 * Input is case-insensitive; "USA" is accepted as an alias of "US" because the brief uses it.
 */
public record CountryCode(String value) {

    private static final Set<String> ISO_CODES = Set.of(Locale.getISOCountries());
    private static final Map<String, String> ALIASES = Map.of("USA", "US");

    public CountryCode {
        if (value == null || !ISO_CODES.contains(value)) {
            throw new IllegalArgumentException("'" + value + "' is not an ISO 3166-1 alpha-2 country code");
        }
    }

    public static Optional<CountryCode> parse(String text) {
        if (text == null) {
            return Optional.empty();
        }
        String upper = text.trim().toUpperCase(Locale.ROOT);
        String code = ALIASES.getOrDefault(upper, upper);
        return ISO_CODES.contains(code) ? Optional.of(new CountryCode(code)) : Optional.empty();
    }

    public static boolean isValid(String text) {
        return parse(text).isPresent();
    }

    @Override
    public String toString() {
        return value;
    }
}
