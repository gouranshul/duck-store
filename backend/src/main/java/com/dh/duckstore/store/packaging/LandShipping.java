package com.dh.duckstore.store.packaging;

import com.dh.duckstore.store.domain.PackageType;
import com.dh.duckstore.store.domain.Protection;
import com.dh.duckstore.store.domain.ShippingMode;
import com.dh.duckstore.store.domain.Adjustment;

import java.math.BigDecimal;
import java.util.List;

/** Land: polystyrene balls for any package; 10 USD per unit. */
public final class LandShipping implements ShippingStrategy {

    static final BigDecimal PER_UNIT = new BigDecimal("10.00");

    @Override
    public ShippingMode mode() {
        return ShippingMode.LAND;
    }

    @Override
    public List<Protection> protectionsFor(PackageType packageType) {
        return List.of(Protection.POLYSTYRENE_BALLS);
    }

    @Override
    public List<Adjustment> charges(int quantity) {
        BigDecimal amount = PER_UNIT.multiply(BigDecimal.valueOf(quantity));
        return List.of(Adjustment.flat("SHIPPING_LAND", "Land shipping: 10.00 x " + quantity + " units", amount));
    }
}
