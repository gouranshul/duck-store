package com.dh.duckstore.store.domain;

import com.dh.duckstore.shared.enums.Labeled;

import java.math.BigDecimal;

/** Package types and their pricing adjustment, as a share of the base cost (brief 3c, rules 3-5). */
public enum PackageType implements Labeled {
    WOOD("Wood", new BigDecimal("0.05")),
    CARDBOARD("Cardboard", new BigDecimal("-0.01")),
    PLASTIC("Plastic", new BigDecimal("0.10"));

    private final String label;
    private final BigDecimal rate;

    PackageType(String label, BigDecimal rate) {
        this.label = label;
        this.rate = rate;
    }

    @Override
    public String label() {
        return label;
    }

    public BigDecimal rate() {
        return rate;
    }

    /** Wood and cardboard count as rigid packages for the air protection rule (brief 3b, rule 4). */
    public boolean isRigid() {
        return this == WOOD || this == CARDBOARD;
    }
}
