package com.dh.duckstore.shared.money;

import java.math.BigDecimal;
import java.math.RoundingMode;

/**
 * Money rules in one place.
 * <ul>
 *   <li>All amounts are {@link BigDecimal}; nothing passes through {@code double}.</li>
 *   <li>Nothing is rounded during a calculation. Only the final total is rounded,
 *       once, to 2 decimals with HALF_UP.</li>
 * </ul>
 */
public final class Amounts {

    public static final int CENTS = 2;

    private Amounts() {
    }

    /** The only rounding step: the final total to the cent. */
    public static BigDecimal roundTotal(BigDecimal exact) {
        return exact.setScale(CENTS, RoundingMode.HALF_UP);
    }

    /**
     * An exact amount for display: trailing zeros removed, but never fewer than 2 decimals.
     * 285.0000 becomes 285.00, 1.2450 becomes 1.245, 2.3655 stays 2.3655. The value is unchanged.
     */
    public static BigDecimal exact(BigDecimal value) {
        BigDecimal stripped = value.stripTrailingZeros();
        return stripped.scale() < CENTS ? stripped.setScale(CENTS, RoundingMode.UNNECESSARY) : stripped;
    }

    /** A unit price as stored: exactly 2 decimals. Throws if more precision was given. */
    public static BigDecimal unitPrice(BigDecimal value) {
        return value.setScale(CENTS, RoundingMode.UNNECESSARY);
    }
}
