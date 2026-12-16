package com.dh.duckstore.store.packaging;

import com.dh.duckstore.store.domain.PackageType;
import com.dh.duckstore.store.domain.Protection;
import com.dh.duckstore.store.domain.ShippingMode;
import com.dh.duckstore.store.domain.Adjustment;

import java.math.BigDecimal;
import java.util.List;

/**
 * Air: polystyrene balls for wood or cardboard, bubble-wrap bags for plastic.
 * 30 USD per unit; above 1000 units the whole air charge is reduced by 15%.
 */
public final class AirShipping implements ShippingStrategy {

    static final BigDecimal PER_UNIT = new BigDecimal("30.00");
    static final int BULK_THRESHOLD = 1000;
    static final BigDecimal BULK_REDUCTION_RATE = new BigDecimal("-0.15");

    @Override
    public ShippingMode mode() {
        return ShippingMode.AIR;
    }

    @Override
    public List<Protection> protectionsFor(PackageType packageType) {
        return packageType.isRigid()
                ? List.of(Protection.POLYSTYRENE_BALLS)
                : List.of(Protection.BUBBLE_WRAP_BAGS);
    }

    @Override
    public List<Adjustment> charges(int quantity) {
        BigDecimal charge = PER_UNIT.multiply(BigDecimal.valueOf(quantity));
        Adjustment airCharge = Adjustment.flat("SHIPPING_AIR", "Air shipping: 30.00 x " + quantity + " units", charge);
        if (quantity <= BULK_THRESHOLD) {
            return List.of(airCharge);
        }
        Adjustment reduction = Adjustment.percentage(
                "AIR_BULK_REDUCTION",
                "15% off the air charge: more than " + BULK_THRESHOLD + " units",
                charge,
                BULK_REDUCTION_RATE);
        return List.of(airCharge, reduction);
    }
}
