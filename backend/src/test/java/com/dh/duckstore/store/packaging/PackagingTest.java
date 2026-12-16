package com.dh.duckstore.store.packaging;

import com.dh.duckstore.store.domain.PackageType;
import com.dh.duckstore.store.domain.Protection;
import com.dh.duckstore.store.domain.ShippingMode;
import com.dh.duckstore.store.domain.Adjustment;
import com.dh.duckstore.warehouse.domain.Size;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.util.Arrays;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** The full matrix from the brief: 5 sizes x 3 shipping modes = 15 cases. */
class PackagingTest {

    private final PackagingPolicy packaging = new PackagingPolicy();
    private final ShippingStrategies shipping = ShippingStrategies.standard();

    @ParameterizedTest(name = "{0} by {1} -> {2} with {3}")
    @CsvSource(delimiter = ';', value = {
            "XLARGE; AIR;  WOOD;      POLYSTYRENE_BALLS",
            "LARGE;  AIR;  WOOD;      POLYSTYRENE_BALLS",
            "MEDIUM; AIR;  CARDBOARD; POLYSTYRENE_BALLS",
            "SMALL;  AIR;  PLASTIC;   BUBBLE_WRAP_BAGS",
            "XSMALL; AIR;  PLASTIC;   BUBBLE_WRAP_BAGS",
            "XLARGE; LAND; WOOD;      POLYSTYRENE_BALLS",
            "LARGE;  LAND; WOOD;      POLYSTYRENE_BALLS",
            "MEDIUM; LAND; CARDBOARD; POLYSTYRENE_BALLS",
            "SMALL;  LAND; PLASTIC;   POLYSTYRENE_BALLS",
            "XSMALL; LAND; PLASTIC;   POLYSTYRENE_BALLS",
            "XLARGE; SEA;  WOOD;      MOISTURE_ABSORBING_BEADS,BUBBLE_WRAP_BAGS",
            "LARGE;  SEA;  WOOD;      MOISTURE_ABSORBING_BEADS,BUBBLE_WRAP_BAGS",
            "MEDIUM; SEA;  CARDBOARD; MOISTURE_ABSORBING_BEADS,BUBBLE_WRAP_BAGS",
            "SMALL;  SEA;  PLASTIC;   MOISTURE_ABSORBING_BEADS,BUBBLE_WRAP_BAGS",
            "XSMALL; SEA;  PLASTIC;   MOISTURE_ABSORBING_BEADS,BUBBLE_WRAP_BAGS"
    })
    void package_and_protection(Size size, ShippingMode mode, PackageType expectedPackage, String expectedProtections) {
        PackageType packageType = packaging.packageFor(size);
        List<Protection> expected = Arrays.stream(expectedProtections.split(",")).map(Protection::valueOf).toList();

        assertThat(packageType).isEqualTo(expectedPackage);
        assertThat(shipping.forMode(mode).protectionsFor(packageType)).containsExactlyElementsOf(expected);
    }

    @Test
    void every_size_has_a_package_and_every_mode_a_strategy() {
        for (Size size : Size.values()) {
            assertThat(packaging.packageFor(size)).isNotNull();
        }
        for (ShippingMode mode : ShippingMode.values()) {
            assertThat(shipping.forMode(mode).mode()).isEqualTo(mode);
        }
    }

    @Test
    void a_missing_or_duplicate_strategy_fails_at_start_up() {
        assertThatThrownBy(() -> new ShippingStrategies(List.of(new LandShipping(), new AirShipping())))
                .isInstanceOf(IllegalStateException.class).hasMessageContaining("SEA");
        assertThatThrownBy(() -> new ShippingStrategies(
                List.of(new LandShipping(), new AirShipping(), new SeaShipping(), new SeaShipping())))
                .isInstanceOf(IllegalStateException.class).hasMessageContaining("Two");
    }

    @Test
    void air_charge_lines() {
        List<Adjustment> at1000 = new AirShipping().charges(1000);
        assertThat(at1000).extracting(Adjustment::rule).containsExactly("SHIPPING_AIR");

        List<Adjustment> at1001 = new AirShipping().charges(1001);
        assertThat(at1001).extracting(Adjustment::rule).containsExactly("SHIPPING_AIR", "AIR_BULK_REDUCTION");
        assertThat(at1001.get(0).amount()).isEqualByComparingTo("30030.00");
        assertThat(at1001.get(1).amount()).isEqualByComparingTo("-4504.50");
    }
}
