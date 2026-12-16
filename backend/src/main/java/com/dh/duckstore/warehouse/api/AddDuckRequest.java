package com.dh.duckstore.warehouse.api;

import com.dh.duckstore.shared.enums.Labeled;
import com.dh.duckstore.shared.money.Amounts;
import com.dh.duckstore.shared.web.OneOf;
import com.dh.duckstore.warehouse.application.AddDuckCommand;
import com.dh.duckstore.warehouse.domain.Color;
import com.dh.duckstore.warehouse.domain.Size;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;

import java.math.BigDecimal;

/**
 * Body of POST /api/v1/ducks.
 *
 * @param unitPrice price of ONE duck in USD: greater than 0, at most 2 decimals
 */
public record AddDuckRequest(
        @NotNull @OneOf(Color.class) String color,
        @NotNull @OneOf(Size.class) String size,
        @NotNull
        @DecimalMin(value = "0.00", inclusive = false)
        @DecimalMax(DuckLimits.MAX_UNIT_PRICE)
        @Digits(integer = 8, fraction = 2)
        BigDecimal unitPrice,
        @NotNull @Min(1) @Max(DuckLimits.MAX_ADD_QUANTITY) Integer quantity) {

    AddDuckCommand toCommand() {
        return new AddDuckCommand(
                Labeled.parseOrThrow(Color.class, color),
                Labeled.parseOrThrow(Size.class, size),
                Amounts.unitPrice(unitPrice),
                quantity);
    }
}
