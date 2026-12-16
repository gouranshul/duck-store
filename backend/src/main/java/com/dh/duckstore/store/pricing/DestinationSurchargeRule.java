package com.dh.duckstore.store.pricing;

import com.dh.duckstore.store.domain.Adjustment;
import com.dh.duckstore.store.domain.CountryCode;

import java.math.BigDecimal;
import java.util.List;
import java.util.Objects;

/** Brief 3c, rules 6-9: a surcharge by destination country, as a share of the base cost. */
public final class DestinationSurchargeRule implements PricingRule {

    private final DestinationRates rates;

    public DestinationSurchargeRule(DestinationRates rates) {
        this.rates = Objects.requireNonNull(rates, "rates");
    }

    @Override
    public List<Adjustment> apply(PricingContext context) {
        CountryCode country = context.destination();
        BigDecimal rate = rates.rateFor(country);
        String percent = rate.movePointRight(2).stripTrailingZeros().toPlainString();
        String rule = rates.hasSpecificRate(country) ? "DESTINATION_" + country.value() : "DESTINATION_OTHER";
        return List.of(Adjustment.percentage(
                rule,
                "+" + percent + "% destination " + country.value(),
                context.baseCost(),
                rate));
    }
}
