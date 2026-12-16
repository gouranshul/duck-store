package com.dh.duckstore.store.pricing;

import java.math.BigDecimal;
import java.util.List;

/**
 * @param lines      every discount and increment, starting with the base cost
 * @param exactTotal sum of all line amounts, unrounded
 * @param total      exactTotal rounded once to the cent (HALF_UP)
 */
public record PriceBreakdown(List<BreakdownLine> lines, BigDecimal exactTotal, BigDecimal total) {

    public PriceBreakdown {
        lines = List.copyOf(lines);
    }
}
