package com.dh.duckstore.e2e;

import tools.jackson.databind.JsonNode;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class StoreIT extends EndToEndTestBase {

    private static List<String> rules(Response response) {
        return response.body().get("breakdown").findValuesAsString("rule");
    }

    private static JsonNode line(Response response, String rule) {
        for (JsonNode line : response.body().get("breakdown")) {
            if (line.get("rule").asString().equals(rule)) {
                return line;
            }
        }
        throw new AssertionError("No breakdown line " + rule + " in " + response.raw().body());
    }

    @Nested
    @DisplayName("Golden quotes, end to end, to the cent")
    class Golden {

        @ParameterizedTest(name = "{0} {1} x {2} @ {3}, {4}, {5} = {6}")
        @CsvSource({
                "Red,    Large,  150,  10.00, IN, Air,  6060.00,  Wood,      Polystyrene balls",
                "Yellow, Small,  1200, 5.00,  US, Air,  37080.00, Plastic,   Bubble-wrap bags",
                "Green,  Medium, 50,   20.00, BO, Sea,  1520.00,  Cardboard, Moisture-absorbing beads|Bubble-wrap bags",
                "Black,  Medium, 100,  3.33,  DE, Land, 1379.62,  Cardboard, Polystyrene balls",
                "Red,    Small,  5,    2.49,  IN, Land, 66.06,    Plastic,   Polystyrene balls"
        })
        void quote_totals(String color, String size, int quantity, String unitPrice, String country, String mode,
                          String total, String packageType, String protections) {
            givenDuck(color, size, unitPrice, quantity);

            Response response = quote(quoteJson(color, size, quantity, country, mode));

            assertThat(response.status()).as(response.raw().body()).isEqualTo(200);
            assertThat(response.body().get("total").asString()).isEqualTo(total);
            assertThat(response.body().get("packageType").asString()).isEqualTo(packageType);
            assertThat(response.body().get("protections")).extracting(JsonNode::asString)
                    .containsExactly(protections.split("\\|"));
            assertThat(response.body().get("currency").asString()).isEqualTo("USD");
        }

        @Test
        void the_breakdown_itemises_every_discount_and_increment() {
            int id = givenDuck("Red", "Large", "10.00", 150);

            Response response = quote(quoteJson("Red", "Large", 150, "IN", "Air"));

            assertThat(rules(response)).containsExactly("BASE_COST", "VOLUME_DISCOUNT", "PACKAGE_WOOD", "DESTINATION_IN", "SHIPPING_AIR");
            assertThat(line(response, "VOLUME_DISCOUNT").get("basis").asString()).isEqualTo("1500.00");
            assertThat(line(response, "VOLUME_DISCOUNT").get("rate").asString()).isEqualTo("-0.20");
            assertThat(line(response, "VOLUME_DISCOUNT").get("amount").asString()).isEqualTo("-300.00");
            assertThat(line(response, "PACKAGE_WOOD").get("amount").asString()).isEqualTo("75.00");
            assertThat(line(response, "DESTINATION_IN").get("amount").asString()).isEqualTo("285.00");
            assertThat(line(response, "SHIPPING_AIR").get("amount").asString()).isEqualTo("4500.00");
            assertThat(line(response, "SHIPPING_AIR").has("rate")).isFalse();
            assertThat(line(response, "SHIPPING_AIR").get("runningTotal").asString()).isEqualTo("6060.00");
            assertThat(response.body().get("baseCost").asString()).isEqualTo("1500.00");
            assertThat(response.body().get("lots").get(0).get("duckId").asInt()).isEqualTo(id);
            assertThat(response.body().get("pricingPolicyVersion").asString()).isNotBlank();
        }

        @Test
        void exact_lines_are_not_rounded_but_the_total_is() {
            givenDuck("Red", "Small", "2.49", 5);

            Response response = quote(quoteJson("Red", "Small", 5, "IN", "Land"));

            assertThat(line(response, "PACKAGE_PLASTIC").get("amount").asString()).isEqualTo("1.245");
            assertThat(line(response, "DESTINATION_IN").get("amount").asString()).isEqualTo("2.3655");
            assertThat(line(response, "SHIPPING_LAND").get("runningTotal").asString()).isEqualTo("66.0605");
            assertThat(response.body().get("total").asString()).isEqualTo("66.06");
        }

        @Test
        void air_orders_over_1000_units_itemise_the_bulk_reduction() {
            givenDuck("Yellow", "Small", "5.00", 1200);

            Response response = quote(quoteJson("Yellow", "Small", 1200, "US", "Air"));

            assertThat(line(response, "SHIPPING_AIR").get("amount").asString()).isEqualTo("36000.00");
            assertThat(line(response, "AIR_BULK_REDUCTION").get("amount").asString()).isEqualTo("-5400.00");
        }
    }

    @Nested
    @DisplayName("Price comes from the warehouse: cheapest lot first")
    class Lots {

        @Test
        void fills_from_the_cheapest_lot_then_the_next() {
            int expensive = givenDuck("Red", "Large", "12.00", 200);
            int cheap = givenDuck("Red", "Large", "10.00", 100);

            Response response = quote(quoteJson("Red", "Large", 150, "DE", "Sea"));

            JsonNode lots = response.body().get("lots");
            assertThat(lots).hasSize(2);
            assertThat(lots.get(0).get("duckId").asInt()).isEqualTo(cheap);
            assertThat(lots.get(0).get("quantity").asInt()).isEqualTo(100);
            assertThat(lots.get(1).get("duckId").asInt()).isEqualTo(expensive);
            assertThat(lots.get(1).get("quantity").asInt()).isEqualTo(50);
            assertThat(response.body().get("baseCost").asString()).isEqualTo("1600.00");
            assertThat(line(response, "BASE_COST").get("description").asString()).isEqualTo("100 x 10.00 + 50 x 12.00");
        }

        @Test
        void a_duck_id_pins_the_quote_to_one_lot() {
            int expensive = givenDuck("Red", "Large", "12.00", 200);
            givenDuck("Red", "Large", "10.00", 100);

            Response response = quote("""
                    {"color":"Red","size":"Large","quantity":150,"country":"DE","shippingMode":"Sea","duckId":%d}"""
                    .formatted(expensive));

            assertThat(response.body().get("lots")).hasSize(1);
            assertThat(response.body().get("baseCost").asString()).isEqualTo("1800.00");
            assertThat(response.body().get("request").get("duckId").asInt()).isEqualTo(expensive);
        }

        @Test
        void a_pinned_lot_must_hold_enough_on_its_own() {
            givenDuck("Red", "Large", "12.00", 200);
            int cheap = givenDuck("Red", "Large", "10.00", 100);

            Response response = quote("""
                    {"color":"Red","size":"Large","quantity":150,"country":"DE","shippingMode":"Sea","duckId":%d}"""
                    .formatted(cheap));

            assertProblem(response, 409, "INSUFFICIENT_STOCK");
        }

        @Test
        void a_pinned_duck_of_another_color_or_size_is_400() {
            int green = givenDuck("Green", "Large", "10.00", 100);
            Response response = quote("""
                    {"color":"Red","size":"Large","quantity":1,"country":"DE","shippingMode":"Sea","duckId":%d}"""
                    .formatted(green));
            assertProblem(response, 400, "DUCK_MISMATCH");
        }

        @Test
        void a_pinned_duck_that_is_deleted_or_missing_is_404() {
            int id = givenDuck("Red", "Large", "10.00", 100);
            delete(id);
            String body = """
                    {"color":"Red","size":"Large","quantity":1,"country":"DE","shippingMode":"Sea","duckId":%d}""";
            assertProblem(quote(body.formatted(id)), 404, "DUCK_NOT_FOUND");
            assertProblem(quote(body.formatted(777777)), 404, "DUCK_NOT_FOUND");
        }

        @Test
        void deleted_and_empty_lots_are_never_used() {
            int deleted = givenDuck("Red", "Large", "1.00", 1000);
            delete(deleted);
            int empty = givenDuck("Red", "Large", "2.00", 5);
            update(empty, "\"0\"", "{\"unitPrice\":2.00,\"quantity\":0}");
            int real = givenDuck("Red", "Large", "9.00", 10);

            Response response = quote(quoteJson("Red", "Large", 10, "DE", "Sea"));

            assertThat(response.body().get("lots")).hasSize(1);
            assertThat(response.body().get("lots").get(0).get("duckId").asInt()).isEqualTo(real);
        }

        @Test
        void no_stock_for_the_color_and_size_is_404() {
            givenDuck("Red", "Large", "1.00", 10);
            assertProblem(quote(quoteJson("Red", "Small", 1, "DE", "Sea")), 404, "NO_STOCK");
        }

        @Test
        void more_than_the_stock_is_409_and_says_how_many_are_available() {
            givenDuck("Red", "Large", "1.00", 100);
            givenDuck("Red", "Large", "2.00", 200);

            Response response = quote(quoteJson("Red", "Large", 301, "DE", "Sea"));

            assertProblem(response, 409, "INSUFFICIENT_STOCK");
            assertThat(response.body().get("detail").asString()).contains("300");
        }

        @Test
        void exactly_all_the_stock_can_be_quoted() {
            givenDuck("Red", "Large", "1.00", 100);
            givenDuck("Red", "Large", "2.00", 200);
            assertThat(quote(quoteJson("Red", "Large", 300, "DE", "Sea")).status()).isEqualTo(200);
        }

        @Test
        void a_quote_never_changes_the_stock() {
            int id = givenDuck("Red", "Large", "10.00", 100);
            for (int i = 0; i < 5; i++) {
                assertThat(quote(quoteJson("Red", "Large", 100, "US", "Air")).status()).isEqualTo(200);
            }
            Response duck = get("/api/v1/ducks/" + id);
            assertThat(duck.body().get("quantity").asInt()).isEqualTo(100);
            assertThat(duck.etag()).isEqualTo("\"0\"");
        }
    }

    @Nested
    @DisplayName("Input handling")
    class Input {

        @ParameterizedTest(name = "country ''{0}'' -> {1}")
        @CsvSource({"US, US", "us, US", "USA, US", "usa, US", "' in ', IN", "Bo, BO", "jp, JP"})
        void normalises_the_country(String country, String expected) {
            givenDuck("Red", "Large", "1.00", 10);
            Response response = quote(quoteJson("Red", "Large", 1, country, "Sea"));
            assertThat(response.status()).as(response.raw().body()).isEqualTo(200);
            assertThat(response.body().get("request").get("country").asString()).isEqualTo(expected);
        }

        @Test
        void labels_are_case_insensitive() {
            givenDuck("Red", "XLarge", "1.00", 10);
            Response response = quote(quoteJson("RED", "xlarge", 1, "DE", "aIr"));
            assertThat(response.status()).isEqualTo(200);
            assertThat(response.body().get("request").get("shippingMode").asString()).isEqualTo("Air");
        }

        @ParameterizedTest(name = "{0}")
        @CsvSource(delimiter = '|', value = {
                "unknown country    | {\"color\":\"Red\",\"size\":\"Large\",\"quantity\":1,\"country\":\"XX\",\"shippingMode\":\"Sea\"}       | country",
                "country name       | {\"color\":\"Red\",\"size\":\"Large\",\"quantity\":1,\"country\":\"India\",\"shippingMode\":\"Sea\"}    | country",
                "blank country      | {\"color\":\"Red\",\"size\":\"Large\",\"quantity\":1,\"country\":\" \",\"shippingMode\":\"Sea\"}        | country",
                "missing country    | {\"color\":\"Red\",\"size\":\"Large\",\"quantity\":1,\"shippingMode\":\"Sea\"}                         | country",
                "unknown mode       | {\"color\":\"Red\",\"size\":\"Large\",\"quantity\":1,\"country\":\"US\",\"shippingMode\":\"Rail\"}      | shippingMode",
                "missing mode       | {\"color\":\"Red\",\"size\":\"Large\",\"quantity\":1,\"country\":\"US\"}                               | shippingMode",
                "zero quantity      | {\"color\":\"Red\",\"size\":\"Large\",\"quantity\":0,\"country\":\"US\",\"shippingMode\":\"Sea\"}       | quantity",
                "too many           | {\"color\":\"Red\",\"size\":\"Large\",\"quantity\":1000001,\"country\":\"US\",\"shippingMode\":\"Sea\"} | quantity",
                "decimal quantity   | {\"color\":\"Red\",\"size\":\"Large\",\"quantity\":2.5,\"country\":\"US\",\"shippingMode\":\"Sea\"}     | quantity",
                "unknown color      | {\"color\":\"Pink\",\"size\":\"Large\",\"quantity\":1,\"country\":\"US\",\"shippingMode\":\"Sea\"}      | color",
                "unknown size       | {\"color\":\"Red\",\"size\":\"Huge\",\"quantity\":1,\"country\":\"US\",\"shippingMode\":\"Sea\"}        | size",
                "negative duckId    | {\"color\":\"Red\",\"size\":\"Large\",\"quantity\":1,\"country\":\"US\",\"shippingMode\":\"Sea\",\"duckId\":-1} | duckId",
                "price is not input | {\"color\":\"Red\",\"size\":\"Large\",\"quantity\":1,\"country\":\"US\",\"shippingMode\":\"Sea\",\"price\":1} | price"
        })
        void rejects_invalid_orders(String name, String body, String field) {
            givenDuck("Red", "Large", "1.00", 10);
            Response response = quote(body);
            assertProblem(response, 400, "VALIDATION_FAILED");
            assertThat(response.body().get("errors")).extracting(error -> error.get("field").asString()).contains(field);
        }

        @Test
        void a_get_on_the_quote_endpoint_is_405() {
            assertProblem(get("/api/v1/store/quotes"), 405, "METHOD_NOT_ALLOWED");
        }
    }
}
