package com.dh.duckstore.store.application;

import com.dh.duckstore.store.domain.CountryCode;
import com.dh.duckstore.store.domain.ShippingMode;
import com.dh.duckstore.warehouse.domain.Color;
import com.dh.duckstore.warehouse.domain.Size;

import java.util.Objects;

/** A validated quote request. {@code duckId} is optional: when set, only that lot is used. */
public record QuoteCommand(Color color, Size size, int quantity, CountryCode country, ShippingMode shippingMode,
                           Integer duckId) {

    public QuoteCommand {
        Objects.requireNonNull(color, "color");
        Objects.requireNonNull(size, "size");
        Objects.requireNonNull(country, "country");
        Objects.requireNonNull(shippingMode, "shippingMode");
        if (quantity <= 0) {
            throw new IllegalArgumentException("quantity must be > 0");
        }
    }
}
