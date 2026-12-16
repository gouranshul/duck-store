package com.dh.duckstore.store.pricing;

import com.dh.duckstore.store.domain.Adjustment;
import java.util.List;

/** Brief 3c, rules 10-12: the shipping charge, delegated to the order's shipping strategy. */
public final class ShippingChargeRule implements PricingRule {

    @Override
    public List<Adjustment> apply(PricingContext context) {
        return context.shipping().charges(context.quantity());
    }
}
