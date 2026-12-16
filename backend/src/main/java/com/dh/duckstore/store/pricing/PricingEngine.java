package com.dh.duckstore.store.pricing;

import com.dh.duckstore.store.domain.Adjustment;
import com.dh.duckstore.shared.money.Amounts;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * Prices an order: total = base cost + every rule's adjustments, rounded once at the end.
 * Each rule works from the fixed base cost in the context, so adding or reordering rules
 * never changes what another rule charges.
 */
public final class PricingEngine {

    private final List<PricingRule> rules;

    public PricingEngine(List<PricingRule> rules) {
        Objects.requireNonNull(rules, "rules");
        if (rules.isEmpty()) {
            throw new IllegalArgumentException("At least one pricing rule is required");
        }
        this.rules = List.copyOf(rules);
    }

    /** The rules from the brief, in the order the brief lists them. */
    public static PricingEngine standard(DestinationRates destinationRates) {
        return new PricingEngine(List.of(
                new VolumeDiscountRule(),
                new PackageAdjustmentRule(),
                new DestinationSurchargeRule(destinationRates),
                new ShippingChargeRule()));
    }

    public PriceBreakdown price(PricingContext context, String baseCostDescription) {
        Objects.requireNonNull(context, "context");
        List<BreakdownLine> lines = new ArrayList<>();
        BigDecimal running = context.baseCost();
        lines.add(new BreakdownLine(Adjustment.flat("BASE_COST", baseCostDescription, context.baseCost()), running));
        for (PricingRule rule : rules) {
            for (Adjustment adjustment : rule.apply(context)) {
                running = running.add(adjustment.amount());
                lines.add(new BreakdownLine(adjustment, running));
            }
        }
        return new PriceBreakdown(lines, running, Amounts.roundTotal(running));
    }
}
