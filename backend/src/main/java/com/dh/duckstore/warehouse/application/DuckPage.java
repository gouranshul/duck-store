package com.dh.duckstore.warehouse.application;

import com.dh.duckstore.warehouse.domain.Duck;

import java.util.List;

public record DuckPage(List<Duck> items, int page, int size, long totalItems, boolean descending) {

    public DuckPage {
        items = List.copyOf(items);
    }

    public long totalPages() {
        return totalItems == 0 ? 0 : (totalItems + size - 1) / size;
    }
}
