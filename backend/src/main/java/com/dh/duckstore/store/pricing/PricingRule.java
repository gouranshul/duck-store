package com.dh.duckstore.store.pricing;

import com.dh.duckstore.store.domain.Adjustment;
import java.util.List;

/**
 * One pricing rule from the brief. Rules are independent: each reads only the context
 * (never another rule's result), so their order cannot change the total. The engine's
 * rule order only decides the order of lines in the breakdown.
 */
public interface PricingRule {

    /** Zero or more lines; empty when the rule does not apply to this order. */
    List<Adjustment> apply(PricingContext context);
}
