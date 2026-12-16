package com.dh.duckstore.warehouse.domain;

import java.math.BigDecimal;
import java.util.Objects;

/**
 * One active warehouse row: the stock of one color and size at one unit price.
 *
 * @param unitPrice price of a single duck in USD, exactly 2 decimals
 * @param version   incremented on every change; exposed as the ETag
 */
public record Duck(int id, Color color, Size size, BigDecimal unitPrice, int quantity, long version) {

    public Duck {
        Objects.requireNonNull(color, "color");
        Objects.requireNonNull(size, "size");
        Objects.requireNonNull(unitPrice, "unitPrice");
        if (unitPrice.signum() <= 0) {
            throw new IllegalArgumentException("unitPrice must be > 0");
        }
        if (quantity < 0) {
            throw new IllegalArgumentException("quantity must be >= 0");
        }
    }
}
