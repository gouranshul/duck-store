package com.dh.duckstore.store.lots;

import java.math.BigDecimal;

/** Part of an order taken from one lot, charged at that lot's unit price. */
public record LotAllocation(int duckId, int quantity, BigDecimal unitPrice) {

    public BigDecimal cost() {
        return unitPrice.multiply(BigDecimal.valueOf(quantity));
    }
}
