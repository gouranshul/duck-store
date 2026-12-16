package com.dh.duckstore.store.lots;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * Fills the order from the cheapest lot first, then the next cheapest (ties broken by id),
 * so every duck is charged at a real stored price and the result is always the same.
 */
public final class CheapestFirstAllocation implements LotAllocationStrategy {

    private static final Comparator<Lot> CHEAPEST_FIRST =
            Comparator.comparing(Lot::unitPrice).thenComparingInt(Lot::duckId);

    @Override
    public List<LotAllocation> allocate(List<Lot> lots, int quantity) {
        if (quantity <= 0) {
            throw new IllegalArgumentException("quantity must be > 0");
        }
        List<Lot> usable = lots.stream()
                .filter(lot -> lot.available() > 0)
                .sorted(CHEAPEST_FIRST)
                .toList();
        if (usable.isEmpty()) {
            throw new NoStockException();
        }
        long available = usable.stream().mapToLong(Lot::available).sum();
        if (available < quantity) {
            throw new InsufficientStockException(quantity, available);
        }
        List<LotAllocation> allocations = new ArrayList<>();
        int remaining = quantity;
        for (Lot lot : usable) {
            int taken = Math.min(remaining, lot.available());
            allocations.add(new LotAllocation(lot.duckId(), taken, lot.unitPrice()));
            remaining -= taken;
            if (remaining == 0) {
                break;
            }
        }
        return List.copyOf(allocations);
    }
}
