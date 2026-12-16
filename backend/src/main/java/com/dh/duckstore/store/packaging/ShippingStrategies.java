package com.dh.duckstore.store.packaging;

import com.dh.duckstore.store.domain.ShippingMode;

import java.util.Collection;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

/** Picks the strategy for a shipping mode. Fails at start-up if a mode has none, or two. */
public final class ShippingStrategies {

    private final Map<ShippingMode, ShippingStrategy> byMode = new EnumMap<>(ShippingMode.class);

    public ShippingStrategies(Collection<? extends ShippingStrategy> strategies) {
        for (ShippingStrategy strategy : strategies) {
            ShippingStrategy previous = byMode.put(strategy.mode(), strategy);
            if (previous != null) {
                throw new IllegalStateException("Two shipping strategies for " + strategy.mode());
            }
        }
        for (ShippingMode mode : ShippingMode.values()) {
            if (!byMode.containsKey(mode)) {
                throw new IllegalStateException("No shipping strategy for " + mode);
            }
        }
    }

    public static ShippingStrategies standard() {
        return new ShippingStrategies(List.of(new LandShipping(), new AirShipping(), new SeaShipping()));
    }

    public ShippingStrategy forMode(ShippingMode mode) {
        return byMode.get(mode);
    }
}
