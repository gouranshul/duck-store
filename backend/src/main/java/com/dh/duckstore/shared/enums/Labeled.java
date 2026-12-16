package com.dh.duckstore.shared.enums;

import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

/**
 * An enum whose values have a public label, the spelling used by the brief and the API
 * ("Red", "XLarge", "Air"). Input is matched case-insensitively against the label.
 */
public interface Labeled {

    String label();

    static <E extends Enum<E> & Labeled> Optional<E> parse(Class<E> type, String text) {
        if (text == null) {
            return Optional.empty();
        }
        String wanted = text.trim().toLowerCase(Locale.ROOT);
        return Arrays.stream(type.getEnumConstants())
                .filter(value -> value.label().toLowerCase(Locale.ROOT).equals(wanted))
                .findFirst();
    }

    static <E extends Enum<E> & Labeled> E parseOrThrow(Class<E> type, String text) {
        return parse(type, text).orElseThrow(() -> new IllegalArgumentException(
                "'" + text + "' is not one of " + String.join(", ", labels(type))));
    }

    static <E extends Enum<E> & Labeled> List<String> labels(Class<E> type) {
        return Arrays.stream(type.getEnumConstants()).map(Labeled::label).toList();
    }
}
