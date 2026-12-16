package com.dh.duckstore.warehouse.api;

import com.dh.duckstore.warehouse.domain.Duck;
import com.fasterxml.jackson.annotation.JsonInclude;

import java.math.BigDecimal;

/**
 * A duck as the API shows it. {@code merged} appears only in the response to an add.
 *
 * @param version current version; send it back as {@code If-Match: "<version>"} to edit
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record DuckResponse(int id, String color, String size, BigDecimal unitPrice, int quantity, long version,
                           Boolean merged) {

    static DuckResponse of(Duck duck) {
        return of(duck, null);
    }

    static DuckResponse of(Duck duck, Boolean merged) {
        return new DuckResponse(duck.id(), duck.color().label(), duck.size().label(), duck.unitPrice(),
                duck.quantity(), duck.version(), merged);
    }
}
