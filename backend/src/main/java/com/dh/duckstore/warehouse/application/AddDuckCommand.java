package com.dh.duckstore.warehouse.application;

import com.dh.duckstore.warehouse.domain.Color;
import com.dh.duckstore.warehouse.domain.Size;

import java.math.BigDecimal;
import java.util.Objects;

/** A validated "add duck" request. {@code unitPrice} has exactly 2 decimals. */
public record AddDuckCommand(Color color, Size size, BigDecimal unitPrice, int quantity) {

    public AddDuckCommand {
        Objects.requireNonNull(color, "color");
        Objects.requireNonNull(size, "size");
        Objects.requireNonNull(unitPrice, "unitPrice");
    }

    /** Canonical form used to detect a reused Idempotency-Key with a different body. */
    String fingerprint() {
        return color.name() + "|" + size.name() + "|" + unitPrice.toPlainString() + "|" + quantity;
    }
}
