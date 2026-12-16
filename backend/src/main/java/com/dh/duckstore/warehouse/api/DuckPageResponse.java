package com.dh.duckstore.warehouse.api;

import com.dh.duckstore.warehouse.application.DuckPage;

import java.util.List;

public record DuckPageResponse(List<DuckResponse> items, int page, int size, long totalItems, long totalPages,
                               String sort) {

    static DuckPageResponse of(DuckPage page) {
        return new DuckPageResponse(
                page.items().stream().map(DuckResponse::of).toList(),
                page.page(),
                page.size(),
                page.totalItems(),
                page.totalPages(),
                page.descending() ? "quantity,desc" : "quantity,asc");
    }
}
