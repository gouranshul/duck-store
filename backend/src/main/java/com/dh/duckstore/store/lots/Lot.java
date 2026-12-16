package com.dh.duckstore.store.lots;

import java.math.BigDecimal;
import java.util.Objects;

/** Stock available for an order: one warehouse row's id, unit price and quantity. */
public record Lot(int duckId, BigDecimal unitPrice, int available) {

    public Lot {
        Objects.requireNonNull(unitPrice, "unitPrice");
        if (unitPrice.signum() <= 0) {
            throw new IllegalArgumentException("unitPrice must be > 0");
        }
        if (available < 0) {
            throw new IllegalArgumentException("available must be >= 0");
        }
    }
}
