package com.dh.duckstore.store.domain;

import java.math.BigDecimal;
import java.util.Objects;

/**
 * One priced line: a discount (negative) or an increment (positive).
 *
 * @param rule        stable identifier, e.g. VOLUME_DISCOUNT
 * @param basis       what a percentage was taken from; null for flat charges
 * @param rate        the percentage as a signed decimal (-0.20 = 20% off); null for flat charges
 * @param amount      exact amount, never rounded
 */
public record Adjustment(String rule, String description, BigDecimal basis, BigDecimal rate, BigDecimal amount) {

    public Adjustment {
        Objects.requireNonNull(rule, "rule");
        Objects.requireNonNull(description, "description");
        Objects.requireNonNull(amount, "amount");
        if ((basis == null) != (rate == null)) {
            throw new IllegalArgumentException("basis and rate are both set or both null");
        }
    }

    public static Adjustment percentage(String rule, String description, BigDecimal basis, BigDecimal rate) {
        return new Adjustment(rule, description, basis, rate, basis.multiply(rate));
    }

    public static Adjustment flat(String rule, String description, BigDecimal amount) {
        return new Adjustment(rule, description, null, null, amount);
    }
}
