package com.dh.duckstore.store.pricing;

import com.dh.duckstore.store.domain.CountryCode;
import com.dh.duckstore.store.domain.PackageType;
import com.dh.duckstore.store.domain.ShippingMode;
import com.dh.duckstore.store.packaging.PackagingPolicy;
import com.dh.duckstore.store.packaging.ShippingStrategies;
import com.dh.duckstore.warehouse.domain.Size;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.math.BigDecimal;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class PricingEngineTest {

    private static final PricingEngine ENGINE = PricingEngine.standard(DestinationRates.standard());
    private static final PackagingPolicy PACKAGING = new PackagingPolicy();
    private static final ShippingStrategies SHIPPING = ShippingStrategies.standard();

    static PriceBreakdown price(int quantity, String unitPrice, Size size, String country, ShippingMode mode) {
        BigDecimal base = new BigDecimal(unitPrice).multiply(BigDecimal.valueOf(quantity));
        PackageType packageType = PACKAGING.packageFor(size);
        PricingContext context = new PricingContext(base, quantity, packageType,
                CountryCode.parse(country).orElseThrow(), SHIPPING.forMode(mode));
        return ENGINE.price(context, quantity + " x " + unitPrice);
    }

    static List<String> rules(PriceBreakdown breakdown) {
        return breakdown.lines().stream().map(line -> line.adjustment().rule()).toList();
    }

    static BigDecimal amount(PriceBreakdown breakdown, String rule) {
        return breakdown.lines().stream()
                .filter(line -> line.adjustment().rule().equals(rule))
                .findFirst().orElseThrow().adjustment().amount();
    }

    @Nested
    @DisplayName("Golden quotes from the README, to the cent")
    class Golden {

        @ParameterizedTest(name = "{0} x {1} {2}, {3}, {4} = {5}")
        @CsvSource({
                "150,  10.00, LARGE,  IN, AIR,  6060.00",
                "1200, 5.00,  SMALL,  US, AIR,  37080.00",
                "50,   20.00, MEDIUM, BO, SEA,  1520.00",
                "100,  3.33,  MEDIUM, DE, LAND, 1379.62",
                "5,    2.49,  SMALL,  IN, LAND, 66.06"
        })
        void totals(int quantity, String unitPrice, Size size, String country, ShippingMode mode, String total) {
            PriceBreakdown breakdown = price(quantity, unitPrice, size, country, mode);
            assertThat(breakdown.total()).isEqualByComparingTo(total);
            assertThat(breakdown.total().scale()).isEqualTo(2);
        }

        @Test
        void every_line_of_the_first_example() {
            PriceBreakdown b = price(150, "10.00", Size.LARGE, "IN", ShippingMode.AIR);
            assertThat(rules(b)).containsExactly("BASE_COST", "VOLUME_DISCOUNT", "PACKAGE_WOOD", "DESTINATION_IN", "SHIPPING_AIR");
            assertThat(amount(b, "BASE_COST")).isEqualByComparingTo("1500.00");
            assertThat(amount(b, "VOLUME_DISCOUNT")).isEqualByComparingTo("-300.00");
            assertThat(amount(b, "PACKAGE_WOOD")).isEqualByComparingTo("75.00");
            assertThat(amount(b, "DESTINATION_IN")).isEqualByComparingTo("285.00");
            assertThat(amount(b, "SHIPPING_AIR")).isEqualByComparingTo("4500.00");
            assertThat(b.lines().getLast().runningTotal()).isEqualByComparingTo("6060.00");
        }

        @Test
        void every_percentage_is_taken_from_the_base_cost() {
            PriceBreakdown b = price(150, "10.00", Size.LARGE, "IN", ShippingMode.AIR);
            b.lines().stream()
                    .filter(line -> line.adjustment().basis() != null)
                    .forEach(line -> assertThat(line.adjustment().basis()).isEqualByComparingTo("1500.00"));
        }
    }

    @Nested
    @DisplayName("Rounding: exact lines, one rounding of the total")
    class Rounding {

        @Test
        void lines_stay_exact_and_only_the_total_is_rounded() {
            PriceBreakdown b = price(5, "2.49", Size.SMALL, "IN", ShippingMode.LAND);
            assertThat(amount(b, "PACKAGE_PLASTIC")).isEqualByComparingTo("1.245");
            assertThat(amount(b, "DESTINATION_IN")).isEqualByComparingTo("2.3655");
            assertThat(b.exactTotal()).isEqualByComparingTo("66.0605");
            assertThat(b.total()).isEqualByComparingTo("66.06");
        }

        @Test
        void half_cent_rounds_up() {
            // 1 x 0.05 Small to DE by sea: 0.05 + 0.005 (10%) + 0.0075 (15%) + 400 = 400.0625 -> 400.06
            PriceBreakdown b = price(1, "0.05", Size.SMALL, "DE", ShippingMode.SEA);
            assertThat(b.exactTotal()).isEqualByComparingTo("400.0625");
            assertThat(b.total()).isEqualByComparingTo("400.06");
            // 1 x 0.10 Small to DE by sea: 0.10 + 0.01 + 0.015 + 400 = 400.125 -> 400.13 (HALF_UP)
            assertThat(price(1, "0.10", Size.SMALL, "DE", ShippingMode.SEA).total()).isEqualByComparingTo("400.13");
        }
    }

    @Nested
    @DisplayName("Thresholds are strict: more than 100, more than 1000")
    class Thresholds {

        @ParameterizedTest(name = "{0} units -> volume discount {1}")
        @CsvSource({"99, false", "100, false", "101, true", "1000, true"})
        void volume_discount(int quantity, boolean applies) {
            assertThat(rules(price(quantity, "1.00", Size.MEDIUM, "DE", ShippingMode.LAND)).contains("VOLUME_DISCOUNT"))
                    .isEqualTo(applies);
        }

        @ParameterizedTest(name = "{0} units -> air reduction {1}")
        @CsvSource({"999, false", "1000, false", "1001, true"})
        void air_reduction(int quantity, boolean applies) {
            assertThat(rules(price(quantity, "1.00", Size.MEDIUM, "DE", ShippingMode.AIR)).contains("AIR_BULK_REDUCTION"))
                    .isEqualTo(applies);
        }

        @Test
        void air_reduction_applies_to_the_whole_air_charge() {
            PriceBreakdown b = price(1200, "5.00", Size.SMALL, "US", ShippingMode.AIR);
            assertThat(amount(b, "SHIPPING_AIR")).isEqualByComparingTo("36000.00");
            assertThat(amount(b, "AIR_BULK_REDUCTION")).isEqualByComparingTo("-5400.00");
        }

        @Test
        void price_cliff_at_101_is_implemented_as_specified() {
            BigDecimal goods100 = price(100, "10.00", Size.MEDIUM, "DE", ShippingMode.SEA).total();
            BigDecimal goods101 = price(101, "10.00", Size.MEDIUM, "DE", ShippingMode.SEA).total();
            assertThat(goods101).isLessThan(goods100);
        }
    }

    @Nested
    @DisplayName("Package, destination and shipping rules")
    class Rules {

        @ParameterizedTest(name = "{0} -> {1} {2}")
        @CsvSource({
                "XLARGE, PACKAGE_WOOD,      50.00",
                "LARGE,  PACKAGE_WOOD,      50.00",
                "MEDIUM, PACKAGE_CARDBOARD, -10.00",
                "SMALL,  PACKAGE_PLASTIC,   100.00",
                "XSMALL, PACKAGE_PLASTIC,   100.00"
        })
        void package_adjustment(Size size, String rule, String expected) {
            assertThat(amount(price(10, "100.00", size, "DE", ShippingMode.SEA), rule)).isEqualByComparingTo(expected);
        }

        @ParameterizedTest(name = "{0} -> {1} {2}")
        @CsvSource({
                "US,  DESTINATION_US,    180.00",
                "usa, DESTINATION_US,    180.00",
                "BO,  DESTINATION_BO,    130.00",
                "IN,  DESTINATION_IN,    190.00",
                "in,  DESTINATION_IN,    190.00",
                "DE,  DESTINATION_OTHER, 150.00",
                "JP,  DESTINATION_OTHER, 150.00"
        })
        void destination_surcharge(String country, String rule, String expected) {
            assertThat(amount(price(10, "100.00", Size.MEDIUM, country, ShippingMode.SEA), rule)).isEqualByComparingTo(expected);
        }

        @ParameterizedTest(name = "{0} x {1}")
        @CsvSource({
                "LAND, 7,    SHIPPING_LAND, 70.00",
                "AIR,  7,    SHIPPING_AIR,  210.00",
                "SEA,  7,    SHIPPING_SEA,  400.00",
                "SEA,  5000, SHIPPING_SEA,  400.00"
        })
        void shipping_charge(ShippingMode mode, int quantity, String rule, String expected) {
            assertThat(amount(price(quantity, "1.00", Size.MEDIUM, "DE", mode), rule)).isEqualByComparingTo(expected);
        }

        @Test
        void shipping_is_never_surcharged_by_destination() {
            PriceBreakdown b = price(10, "1.00", Size.MEDIUM, "IN", ShippingMode.AIR);
            assertThat(amount(b, "DESTINATION_IN")).isEqualByComparingTo("1.90");
        }
    }
}
