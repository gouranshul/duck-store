package com.dh.duckstore.store.pricing;

import com.dh.duckstore.store.domain.CountryCode;
import com.dh.duckstore.store.domain.PackageType;
import com.dh.duckstore.store.packaging.ShippingStrategy;

import java.math.BigDecimal;
import java.util.Objects;

/**
 * Everything a pricing rule may look at.
 *
 * @param baseCost sum of (lot quantity x lot unit price). Every percentage rule is taken from this
 *                 fixed figure, never from a running total (see docs/adr/0003).
 */
public record PricingContext(BigDecimal baseCost,
                             int quantity,
                             PackageType packageType,
                             CountryCode destination,
                             ShippingStrategy shipping) {

    public PricingContext {
        Objects.requireNonNull(baseCost, "baseCost");
        Objects.requireNonNull(packageType, "packageType");
        Objects.requireNonNull(destination, "destination");
        Objects.requireNonNull(shipping, "shipping");
        if (baseCost.signum() <= 0) {
            throw new IllegalArgumentException("baseCost must be > 0");
        }
        if (quantity <= 0) {
            throw new IllegalArgumentException("quantity must be > 0");
        }
    }
}
