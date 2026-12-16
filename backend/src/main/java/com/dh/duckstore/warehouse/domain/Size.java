package com.dh.duckstore.warehouse.domain;

import com.dh.duckstore.shared.enums.Labeled;

public enum Size implements Labeled {
    XLARGE("XLarge"),
    LARGE("Large"),
    MEDIUM("Medium"),
    SMALL("Small"),
    XSMALL("XSmall");

    private final String label;

    Size(String label) {
        this.label = label;
    }

    @Override
    public String label() {
        return label;
    }
}
