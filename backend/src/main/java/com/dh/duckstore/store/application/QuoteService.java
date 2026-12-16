package com.dh.duckstore.store.application;

import com.dh.duckstore.shared.error.DomainException;
import com.dh.duckstore.shared.error.ErrorCode;
import com.dh.duckstore.shared.error.FieldErrorItem;
import com.dh.duckstore.store.domain.PackageType;
import com.dh.duckstore.store.lots.Lot;
import com.dh.duckstore.store.lots.LotAllocation;
import com.dh.duckstore.store.lots.LotAllocationStrategy;
import com.dh.duckstore.store.packaging.PackagingPolicy;
import com.dh.duckstore.store.packaging.ShippingStrategies;
import com.dh.duckstore.store.packaging.ShippingStrategy;
import com.dh.duckstore.store.pricing.PriceBreakdown;
import com.dh.duckstore.store.pricing.PricingContext;
import com.dh.duckstore.store.pricing.PricingEngine;
import com.dh.duckstore.warehouse.DuckCatalog;
import com.dh.duckstore.warehouse.domain.Duck;
import io.micrometer.core.instrument.MeterRegistry;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.util.List;
import java.util.stream.Collectors;

/**
 * Prices an order from warehouse data. A quote reads stock but never changes it
 * (see docs/adr/0005): it is safe to call any number of times.
 */
@Service
public class QuoteService {

    private final DuckCatalog catalog;
    private final LotAllocationStrategy allocation;
    private final PackagingPolicy packaging;
    private final ShippingStrategies shipping;
    private final PricingEngine engine;
    private final PricingProperties properties;
    private final MeterRegistry metrics;

    public QuoteService(DuckCatalog catalog, LotAllocationStrategy allocation, PackagingPolicy packaging,
                        ShippingStrategies shipping, PricingEngine engine, PricingProperties properties,
                        MeterRegistry metrics) {
        this.catalog = catalog;
        this.allocation = allocation;
        this.packaging = packaging;
        this.shipping = shipping;
        this.engine = engine;
        this.properties = properties;
        this.metrics = metrics;
    }

    public Quote quote(QuoteCommand command) {
        List<LotAllocation> lots = allocation.allocate(lotsFor(command), command.quantity());
        BigDecimal baseCost = lots.stream().map(LotAllocation::cost).reduce(BigDecimal.ZERO, BigDecimal::add);

        PackageType packageType = packaging.packageFor(command.size());
        ShippingStrategy strategy = shipping.forMode(command.shippingMode());
        PricingContext context = new PricingContext(baseCost, command.quantity(), packageType, command.country(), strategy);
        PriceBreakdown price = engine.price(context, describe(lots));

        metrics.counter("duckstore.quote.computed", "mode", command.shippingMode().label()).increment();
        return new Quote(command, packageType, strategy.protectionsFor(packageType), lots, baseCost, price,
                properties.policyVersion());
    }

    private List<Lot> lotsFor(QuoteCommand command) {
        if (command.duckId() == null) {
            return catalog.activeLots(command.color(), command.size()).stream().map(QuoteService::toLot).toList();
        }
        Duck duck = catalog.activeDuck(command.duckId()).orElseThrow(() -> new DomainException(
                ErrorCode.DUCK_NOT_FOUND, "Duck " + command.duckId() + " does not exist"));
        if (duck.color() != command.color() || duck.size() != command.size()) {
            throw new DomainException(ErrorCode.DUCK_MISMATCH,
                    "Duck " + duck.id() + " is " + duck.color().label() + " " + duck.size().label()
                            + ", not " + command.color().label() + " " + command.size().label(),
                    List.of(new FieldErrorItem("duckId", "must refer to a duck of the requested color and size")));
        }
        return List.of(toLot(duck));
    }

    private static Lot toLot(Duck duck) {
        return new Lot(duck.id(), duck.unitPrice(), duck.quantity());
    }

    private static String describe(List<LotAllocation> lots) {
        return lots.stream()
                .map(lot -> lot.quantity() + " x " + lot.unitPrice().toPlainString())
                .collect(Collectors.joining(" + "));
    }
}
