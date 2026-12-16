package com.dh.duckstore.store.api;

import com.dh.duckstore.shared.money.Amounts;
import com.dh.duckstore.store.application.Quote;
import com.dh.duckstore.store.application.QuoteCommand;
import com.dh.duckstore.store.domain.Adjustment;
import com.dh.duckstore.store.domain.Protection;
import com.dh.duckstore.store.pricing.BreakdownLine;
import com.fasterxml.jackson.annotation.JsonInclude;

import java.math.BigDecimal;
import java.util.List;

/**
 * The quote: package, protections, total to pay and an itemised breakdown (brief 3d).
 * Breakdown amounts are exact (up to 4 decimals); only {@code total} is rounded to the cent.
 */
public record QuoteResponse(RequestEcho request,
                            String packageType,
                            List<String> protections,
                            String currency,
                            String pricingPolicyVersion,
                            List<LotLine> lots,
                            BigDecimal baseCost,
                            List<Line> breakdown,
                            BigDecimal total) {

    /** The order as it was priced, after normalisation ("usa" becomes "US"). */
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record RequestEcho(String color, String size, int quantity, String country, String shippingMode,
                              Integer duckId) {
    }

    public record LotLine(int duckId, int quantity, BigDecimal unitPrice) {
    }

    /** {@code basis} and {@code rate} appear only on percentage lines. */
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record Line(String rule, String description, BigDecimal basis, BigDecimal rate, BigDecimal amount,
                       BigDecimal runningTotal) {
    }

    static QuoteResponse of(Quote quote) {
        QuoteCommand request = quote.request();
        return new QuoteResponse(
                new RequestEcho(request.color().label(), request.size().label(), request.quantity(),
                        request.country().value(), request.shippingMode().label(), request.duckId()),
                quote.packageType().label(),
                quote.protections().stream().map(Protection::label).toList(),
                "USD",
                quote.pricingPolicyVersion(),
                quote.lots().stream().map(lot -> new LotLine(lot.duckId(), lot.quantity(), lot.unitPrice())).toList(),
                Amounts.exact(quote.baseCost()),
                quote.price().lines().stream().map(QuoteResponse::line).toList(),
                quote.price().total());
    }

    private static Line line(BreakdownLine line) {
        Adjustment adjustment = line.adjustment();
        return new Line(
                adjustment.rule(),
                adjustment.description(),
                adjustment.basis() == null ? null : Amounts.exact(adjustment.basis()),
                adjustment.rate(),
                Amounts.exact(adjustment.amount()),
                Amounts.exact(line.runningTotal()));
    }
}
