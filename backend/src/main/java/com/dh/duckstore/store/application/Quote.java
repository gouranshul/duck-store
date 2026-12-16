package com.dh.duckstore.store.application;

import com.dh.duckstore.store.domain.PackageType;
import com.dh.duckstore.store.domain.Protection;
import com.dh.duckstore.store.lots.LotAllocation;
import com.dh.duckstore.store.pricing.PriceBreakdown;

import java.math.BigDecimal;
import java.util.List;

public record Quote(QuoteCommand request,
                    PackageType packageType,
                    List<Protection> protections,
                    List<LotAllocation> lots,
                    BigDecimal baseCost,
                    PriceBreakdown price,
                    String pricingPolicyVersion) {

    public Quote {
        protections = List.copyOf(protections);
        lots = List.copyOf(lots);
    }
}
