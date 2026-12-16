package com.dh.duckstore.warehouse.api;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;

import java.math.BigDecimal;

/**
 * Body of PUT /api/v1/ducks/{id}. Only unit price and quantity can change; sending color or size
 * is rejected as an unknown field.
 */
public record UpdateDuckRequest(
        @NotNull
        @DecimalMin(value = "0.00", inclusive = false)
        @DecimalMax(DuckLimits.MAX_UNIT_PRICE)
        @Digits(integer = 8, fraction = 2)
        BigDecimal unitPrice,
        @NotNull @Min(0) @Max(DuckLimits.MAX_STOCK_QUANTITY) Integer quantity) {
}
