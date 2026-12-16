package com.dh.duckstore.store.domain;

import com.dh.duckstore.shared.enums.Labeled;

public enum Protection implements Labeled {
    POLYSTYRENE_BALLS("Polystyrene balls"),
    BUBBLE_WRAP_BAGS("Bubble-wrap bags"),
    MOISTURE_ABSORBING_BEADS("Moisture-absorbing beads");

    private final String label;

    Protection(String label) {
        this.label = label;
    }

    @Override
    public String label() {
        return label;
    }
}
