package com.dh.duckstore.store.pricing;

import com.dh.duckstore.store.domain.Adjustment;
import java.math.BigDecimal;
import java.util.List;

/** Brief 3c, rule 2: more than 100 units, 20% off the base cost. 100 units exactly gets no discount. */
public final class VolumeDiscountRule implements PricingRule {

    static final int THRESHOLD = 100;
    static final BigDecimal RATE = new BigDecimal("-0.20");

    @Override
    public List<Adjustment> apply(PricingContext context) {
        if (context.quantity() <= THRESHOLD) {
            return List.of();
        }
        return List.of(Adjustment.percentage(
                "VOLUME_DISCOUNT",
                "20% discount: more than " + THRESHOLD + " units",
                context.baseCost(),
                RATE));
    }
}
