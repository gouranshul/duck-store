package com.dh.duckstore.store.pricing;

import com.dh.duckstore.store.domain.Adjustment;
import java.math.BigDecimal;

/** An adjustment as it appears in the breakdown, with the exact running total after it. */
public record BreakdownLine(Adjustment adjustment, BigDecimal runningTotal) {
}
