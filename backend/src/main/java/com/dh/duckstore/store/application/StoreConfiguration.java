package com.dh.duckstore.store.application;

import com.dh.duckstore.store.lots.CheapestFirstAllocation;
import com.dh.duckstore.store.lots.LotAllocationStrategy;
import com.dh.duckstore.store.packaging.PackagingPolicy;
import com.dh.duckstore.store.packaging.ShippingStrategies;
import com.dh.duckstore.store.pricing.PricingEngine;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** Wires the framework-free store domain into Spring. Swapping a policy is a change here only. */
@Configuration(proxyBeanMethods = false)
class StoreConfiguration {

    @Bean
    PricingEngine pricingEngine(PricingProperties properties) {
        return PricingEngine.standard(properties.toDestinationRates());
    }

    @Bean
    PackagingPolicy packagingPolicy() {
        return new PackagingPolicy();
    }

    @Bean
    ShippingStrategies shippingStrategies() {
        return ShippingStrategies.standard();
    }

    @Bean
    LotAllocationStrategy lotAllocationStrategy() {
        return new CheapestFirstAllocation();
    }
}
