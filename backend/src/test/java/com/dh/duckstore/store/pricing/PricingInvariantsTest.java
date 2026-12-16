package com.dh.duckstore.store.pricing;

import com.dh.duckstore.store.domain.Adjustment;
import com.dh.duckstore.store.domain.CountryCode;
import com.dh.duckstore.store.domain.ShippingMode;
import com.dh.duckstore.store.packaging.PackagingPolicy;
import com.dh.duckstore.store.packaging.ShippingStrategies;
import com.dh.duckstore.warehouse.domain.Size;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Random;
import java.util.function.Consumer;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Property-based checks: invariants that must hold for every order, each checked against
 * 5,000 random orders. The seed is fixed, so a failure is reproducible; the failing order is
 * printed in the assertion message.
 */
class PricingInvariantsTest {

    private static final int TRIES = 5_000;
    private static final long SEED = 20261216L;
    private static final String[] COUNTRIES = {"US", "BO", "IN", "DE", "FR", "JP", "BR", "usa", "in"};

    private static final PackagingPolicy PACKAGING = new PackagingPolicy();
    private static final ShippingStrategies SHIPPING = ShippingStrategies.standard();
    private static final DestinationRates RATES = DestinationRates.standard();
    private static final PricingEngine ENGINE = PricingEngine.standard(RATES);

    private record Order(int quantity, BigDecimal unitPrice, Size size, String country, ShippingMode mode) {

        PricingContext context() {
            return new PricingContext(unitPrice.multiply(BigDecimal.valueOf(quantity)), quantity,
                    PACKAGING.packageFor(size), CountryCode.parse(country).orElseThrow(), SHIPPING.forMode(mode));
        }
    }

    private static void forRandomOrders(Consumer<Order> check) {
        Random random = new Random(SEED);
        for (int i = 0; i < TRIES; i++) {
            // Quantities 1..1,000,000 with the thresholds (100/101, 1000/1001) drawn often.
            int quantity = switch (random.nextInt(4)) {
                case 0 -> 1 + random.nextInt(1_000_000);
                case 1 -> 95 + random.nextInt(12);
                case 2 -> 995 + random.nextInt(12);
                default -> 1 + random.nextInt(2_000);
            };
            BigDecimal unitPrice = BigDecimal.valueOf(1 + (long) (random.nextDouble() * 9_999_999_998L), 2);
            Size size = Size.values()[random.nextInt(Size.values().length)];
            ShippingMode mode = ShippingMode.values()[random.nextInt(ShippingMode.values().length)];
            String country = COUNTRIES[random.nextInt(COUNTRIES.length)];
            check.accept(new Order(quantity, unitPrice, size, country, mode));
        }
    }

    @Test
    void total_is_the_sum_of_all_lines_rounded_once_half_up() {
        forRandomOrders(order -> {
            PriceBreakdown b = ENGINE.price(order.context(), "base");
            BigDecimal sum = b.lines().stream().map(l -> l.adjustment().amount()).reduce(BigDecimal.ZERO, BigDecimal::add);

            assertThat(b.exactTotal()).as(order.toString()).isEqualByComparingTo(sum);
            assertThat(b.total()).as(order.toString()).isEqualByComparingTo(sum.setScale(2, RoundingMode.HALF_UP));
            assertThat(b.total().scale()).as(order.toString()).isEqualTo(2);
            assertThat(b.lines().getLast().runningTotal()).as(order.toString()).isEqualByComparingTo(b.exactTotal());
        });
    }

    @Test
    void exact_amounts_never_need_more_than_4_decimals() {
        forRandomOrders(order -> {
            for (BreakdownLine line : ENGINE.price(order.context(), "base").lines()) {
                assertThat(line.adjustment().amount().stripTrailingZeros().scale()).as(order.toString()).isLessThanOrEqualTo(4);
            }
        });
    }

    @Test
    void rule_order_never_changes_the_total() {
        Random shuffle = new Random(SEED + 1);
        forRandomOrders(order -> {
            List<PricingRule> rules = new ArrayList<>(List.of(new VolumeDiscountRule(), new PackageAdjustmentRule(),
                    new DestinationSurchargeRule(RATES), new ShippingChargeRule()));
            BigDecimal standard = new PricingEngine(rules).price(order.context(), "base").total();
            Collections.shuffle(rules, shuffle);
            assertThat(new PricingEngine(rules).price(order.context(), "base").total()).as(order.toString())
                    .isEqualByComparingTo(standard);
        });
    }

    @Test
    void every_percentage_of_the_goods_is_taken_from_the_base_cost() {
        forRandomOrders(order -> {
            PricingContext ctx = order.context();
            for (BreakdownLine line : ENGINE.price(ctx, "base").lines()) {
                Adjustment a = line.adjustment();
                if (a.basis() != null && !a.rule().equals("AIR_BULK_REDUCTION")) {
                    assertThat(a.basis()).as(order.toString()).isEqualByComparingTo(ctx.baseCost());
                    assertThat(a.amount()).as(order.toString()).isEqualByComparingTo(ctx.baseCost().multiply(a.rate()));
                }
            }
        });
    }

    @Test
    void the_total_is_always_positive() {
        forRandomOrders(order ->
                assertThat(ENGINE.price(order.context(), "base").total()).as(order.toString()).isPositive());
    }

    @Test
    void discounts_apply_exactly_above_their_thresholds() {
        forRandomOrders(order -> {
            List<String> rules = ENGINE.price(order.context(), "base").lines().stream()
                    .map(l -> l.adjustment().rule()).toList();
            assertThat(rules.contains("VOLUME_DISCOUNT")).as(order.toString()).isEqualTo(order.quantity() > 100);
            assertThat(rules.contains("AIR_BULK_REDUCTION")).as(order.toString())
                    .isEqualTo(order.mode() == ShippingMode.AIR && order.quantity() > 1000);
        });
    }
}
