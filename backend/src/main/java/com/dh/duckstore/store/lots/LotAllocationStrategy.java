package com.dh.duckstore.store.lots;

import java.util.List;

/**
 * Decides which lots an order is taken from when one color and size is stocked at several
 * unit prices. Replaceable: a different policy (oldest first, best fit) is one new class.
 */
public interface LotAllocationStrategy {

    /**
     * @throws NoStockException           when no lot has any ducks
     * @throws InsufficientStockException when all lots together hold fewer than {@code quantity}
     */
    List<LotAllocation> allocate(List<Lot> lots, int quantity);
}
