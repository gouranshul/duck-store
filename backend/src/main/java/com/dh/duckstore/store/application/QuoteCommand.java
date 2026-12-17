package com.dh.duckstore.store.application;

import com.dh.duckstore.store.domain.CountryCode;
import com.dh.duckstore.store.domain.ShippingMode;
import com.dh.duckstore.warehouse.domain.Color;
import com.dh.duckstore.warehouse.domain.Size;

import java.util.Objects;

/** A validated quote request. It carries no price: prices come from the warehouse lots. */
public record QuoteCommand(Color color, Size size, int quantity, CountryCode country, ShippingMode shippingMode) {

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
