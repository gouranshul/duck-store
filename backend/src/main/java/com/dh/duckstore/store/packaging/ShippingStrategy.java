package com.dh.duckstore.store.packaging;

import com.dh.duckstore.store.domain.PackageType;
import com.dh.duckstore.store.domain.Protection;
import com.dh.duckstore.store.domain.ShippingMode;
import com.dh.duckstore.store.domain.Adjustment;

import java.util.List;

/**
 * Everything that depends on the shipping mode: the protection added to the package
 * (brief 3b, rules 4-7) and the shipping charge (brief 3c, rules 10-12).
 * A new mode is one new implementation.
 */
public interface ShippingStrategy {

    ShippingMode mode();

    /** Protections in a fixed order, so responses are stable. */
    List<Protection> protectionsFor(PackageType packageType);

    /** The shipping charge lines for an order of this many units. Flat amounts, never a percentage of the goods. */
    List<Adjustment> charges(int quantity);
}
