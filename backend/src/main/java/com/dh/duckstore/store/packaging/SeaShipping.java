package com.dh.duckstore.store.packaging;

import com.dh.duckstore.store.domain.PackageType;
import com.dh.duckstore.store.domain.Protection;
import com.dh.duckstore.store.domain.ShippingMode;
import com.dh.duckstore.store.domain.Adjustment;

import java.math.BigDecimal;
import java.util.List;

/** Sea: moisture-absorbing beads and bubble-wrap bags for any package; 400 USD per order. */
public final class SeaShipping implements ShippingStrategy {

    static final BigDecimal FLAT_CHARGE = new BigDecimal("400.00");

    @Override
    public ShippingMode mode() {
        return ShippingMode.SEA;
    }

    @Override
    public List<Protection> protectionsFor(PackageType packageType) {
        return List.of(Protection.MOISTURE_ABSORBING_BEADS, Protection.BUBBLE_WRAP_BAGS);
    }

    @Override
    public List<Adjustment> charges(int quantity) {
        return List.of(Adjustment.flat("SHIPPING_SEA", "Sea shipping: flat 400.00 per order", FLAT_CHARGE));
    }
}
