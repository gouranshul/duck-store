package com.dh.duckstore.store.lots;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class CheapestFirstAllocationTest {

    private final LotAllocationStrategy allocation = new CheapestFirstAllocation();

    private static Lot lot(int id, String price, int available) {
        return new Lot(id, new BigDecimal(price), available);
    }

    @Test
    void fills_from_the_cheapest_lot_then_the_next() {
        List<LotAllocation> result = allocation.allocate(List.of(lot(9, "12.00", 200), lot(7, "10.00", 100)), 150);

        assertThat(result).containsExactly(
                new LotAllocation(7, 100, new BigDecimal("10.00")),
                new LotAllocation(9, 50, new BigDecimal("12.00")));
        assertThat(result.stream().map(LotAllocation::cost).reduce(BigDecimal.ZERO, BigDecimal::add))
                .isEqualByComparingTo("1600.00");
    }

    @Test
    void uses_one_lot_when_the_cheapest_is_enough() {
        assertThat(allocation.allocate(List.of(lot(9, "12.00", 200), lot(7, "10.00", 100)), 80))
                .containsExactly(new LotAllocation(7, 80, new BigDecimal("10.00")));
    }

    @Test
    void takes_exactly_all_stock() {
        assertThat(allocation.allocate(List.of(lot(1, "1.00", 3), lot(2, "2.00", 4)), 7))
                .extracting(LotAllocation::quantity).containsExactly(3, 4);
    }

    @Test
    void ties_on_price_are_broken_by_id() {
        assertThat(allocation.allocate(List.of(lot(5, "1.00", 10), lot(3, "1.00", 10)), 15))
                .extracting(LotAllocation::duckId).containsExactly(3, 5);
    }

    @Test
    void empty_lots_are_skipped() {
        assertThat(allocation.allocate(List.of(lot(1, "1.00", 0), lot(2, "5.00", 10)), 5))
                .extracting(LotAllocation::duckId).containsExactly(2);
    }

    @Test
    void no_lots_or_only_empty_lots_is_no_stock() {
        assertThatThrownBy(() -> allocation.allocate(List.of(), 1)).isInstanceOf(NoStockException.class);
        assertThatThrownBy(() -> allocation.allocate(List.of(lot(1, "1.00", 0)), 1)).isInstanceOf(NoStockException.class);
    }

    @Test
    void more_than_all_stock_is_insufficient() {
        assertThatThrownBy(() -> allocation.allocate(List.of(lot(1, "1.00", 100), lot(2, "2.00", 200)), 301))
                .isInstanceOf(InsufficientStockException.class)
                .hasMessageContaining("301").hasMessageContaining("300");
    }

    @Test
    void sums_large_stock_without_overflow() {
        List<Lot> lots = List.of(lot(1, "1.00", Integer.MAX_VALUE), lot(2, "2.00", Integer.MAX_VALUE));
        assertThat(allocation.allocate(lots, 5)).extracting(LotAllocation::quantity).containsExactly(5);
    }
}
