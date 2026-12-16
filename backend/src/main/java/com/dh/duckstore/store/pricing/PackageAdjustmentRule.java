package com.dh.duckstore.store.pricing;

import com.dh.duckstore.store.domain.Adjustment;
import com.dh.duckstore.store.domain.PackageType;

import java.math.BigDecimal;
import java.util.List;

/** Brief 3c, rules 3-5: wood +5%, plastic +10%, cardboard -1%, of the base cost. */
public final class PackageAdjustmentRule implements PricingRule {

    @Override
    public List<Adjustment> apply(PricingContext context) {
        PackageType type = context.packageType();
        BigDecimal rate = type.rate();
        String sign = rate.signum() < 0 ? "-" : "+";
        String percent = rate.abs().movePointRight(2).stripTrailingZeros().toPlainString();
        return List.of(Adjustment.percentage(
                "PACKAGE_" + type.name(),
                sign + percent + "% " + type.label().toLowerCase(java.util.Locale.ROOT) + " package",
                context.baseCost(),
                rate));
    }
}
