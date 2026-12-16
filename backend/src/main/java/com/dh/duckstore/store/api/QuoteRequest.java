package com.dh.duckstore.store.api;

import com.dh.duckstore.shared.enums.Labeled;
import com.dh.duckstore.shared.web.OneOf;
import com.dh.duckstore.store.application.QuoteCommand;
import com.dh.duckstore.store.domain.CountryCode;
import com.dh.duckstore.store.domain.ShippingMode;
import com.dh.duckstore.warehouse.domain.Color;
import com.dh.duckstore.warehouse.domain.Size;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;

/**
 * Body of POST /api/v1/store/quotes. The order carries no price: prices come from the warehouse.
 *
 * @param country ISO 3166-1 alpha-2 code, case-insensitive ("US", "BO", "IN"); "USA" also accepted
 * @param duckId  optional: price from this one lot only
 */
public record QuoteRequest(
        @NotNull @OneOf(Color.class) String color,
        @NotNull @OneOf(Size.class) String size,
        @NotNull @Min(1) @Max(QuoteRequest.MAX_QUANTITY) Integer quantity,
        @NotBlank @IsoCountry String country,
        @NotNull @OneOf(ShippingMode.class) String shippingMode,
        @Positive Integer duckId) {

    static final long MAX_QUANTITY = 1_000_000;

    QuoteCommand toCommand() {
        return new QuoteCommand(
                Labeled.parseOrThrow(Color.class, color),
                Labeled.parseOrThrow(Size.class, size),
                quantity,
                CountryCode.parse(country).orElseThrow(),
                Labeled.parseOrThrow(ShippingMode.class, shippingMode),
                duckId);
    }
}
