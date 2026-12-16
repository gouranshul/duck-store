package com.dh.duckstore.store.domain;

import com.dh.duckstore.shared.enums.Labeled;

public enum ShippingMode implements Labeled {
    LAND("Land"),
    AIR("Air"),
    SEA("Sea");

    private final String label;

    ShippingMode(String label) {
        this.label = label;
    }

    @Override
    public String label() {
        return label;
    }
}
