package com.dh.duckstore.e2e;

import tools.jackson.databind.JsonNode;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;

class WarehouseIT extends EndToEndTestBase {

    private long activeRows() {
        return jdbc.queryForObject("SELECT count(*) FROM duck WHERE NOT deleted", Long.class);
    }

    private <T> List<T> concurrently(int threads, Callable<T> task) throws Exception {
        ExecutorService pool = Executors.newFixedThreadPool(threads);
        CountDownLatch start = new CountDownLatch(1);
        try {
            List<Future<T>> futures = new ArrayList<>();
            for (int i = 0; i < threads; i++) {
                futures.add(pool.submit(() -> {
                    start.await();
                    return task.call();
                }));
            }
            start.countDown();
            List<T> results = new ArrayList<>();
            for (Future<T> future : futures) {
                results.add(future.get(60, TimeUnit.SECONDS));
            }
            return results;
        } finally {
            pool.shutdownNow();
        }
    }

    @Nested
    @DisplayName("Add duck: create or merge")
    class Add {

        @Test
        void creates_a_new_lot_with_201_location_and_etag() {
            Response response = addDuck("Red", "XLarge", "200", 10000);

            assertThat(response.status()).isEqualTo(201);
            JsonNode body = response.body();
            int id = body.get("id").asInt();
            assertThat(response.header("Location")).isEqualTo("/api/v1/ducks/" + id);
            assertThat(response.etag()).isEqualTo("\"0\"");
            assertThat(body.get("color").asString()).isEqualTo("Red");
            assertThat(body.get("size").asString()).isEqualTo("XLarge");
            assertThat(body.get("unitPrice").decimalValue()).isEqualByComparingTo("200.00");
            assertThat(body.get("unitPrice").asString()).isEqualTo("200.00");
            assertThat(body.get("quantity").asInt()).isEqualTo(10000);
            assertThat(body.get("version").asLong()).isZero();
            assertThat(body.get("merged").asBoolean()).isFalse();
        }

        @Test
        void same_color_size_and_price_merges_quantities_with_200() {
            int id = givenDuck("Red", "Large", "10.00", 100);

            Response merged = addDuck("Red", "Large", "10.00", 50);

            assertThat(merged.status()).isEqualTo(200);
            assertThat(merged.body().get("id").asInt()).isEqualTo(id);
            assertThat(merged.body().get("quantity").asInt()).isEqualTo(150);
            assertThat(merged.body().get("merged").asBoolean()).isTrue();
            assertThat(merged.etag()).isEqualTo("\"1\"");
            assertThat(activeRows()).isEqualTo(1);
        }

        @Test
        void price_is_compared_as_a_decimal_so_10_5_and_10_50_merge() {
            int id = givenDuck("Green", "Small", "10.5", 1);
            Response merged = addDuck("Green", "Small", "10.50", 2);

            assertThat(merged.body().get("id").asInt()).isEqualTo(id);
            assertThat(merged.body().get("quantity").asInt()).isEqualTo(3);
        }

        @Test
        void a_different_price_color_or_size_creates_a_separate_lot() {
            int base = givenDuck("Red", "Large", "10.00", 1);
            int otherPrice = givenDuck("Red", "Large", "10.01", 1);
            int otherColor = givenDuck("Green", "Large", "10.00", 1);
            int otherSize = givenDuck("Red", "Medium", "10.00", 1);

            assertThat(List.of(base, otherPrice, otherColor, otherSize)).doesNotHaveDuplicates();
            assertThat(activeRows()).isEqualTo(4);
        }

        @Test
        void labels_are_matched_case_insensitively_and_returned_canonically() {
            Response response = addDuck("  rEd ", "xlarge", "1", 1);

            assertThat(response.status()).isEqualTo(201);
            assertThat(response.body().get("color").asString()).isEqualTo("Red");
            assertThat(response.body().get("size").asString()).isEqualTo("XLarge");
        }

        @Test
        void adding_to_a_deleted_lot_creates_a_new_active_lot() {
            int old = givenDuck("Black", "Small", "6.00", 500);
            assertThat(delete(old).status()).isEqualTo(204);

            Response response = addDuck("Black", "Small", "6.00", 100);

            assertThat(response.status()).isEqualTo(201);
            assertThat(response.body().get("id").asInt()).isNotEqualTo(old);
            assertThat(response.body().get("quantity").asInt()).isEqualTo(100);
            assertThat(jdbc.queryForObject("SELECT quantity FROM duck WHERE id = ?", Integer.class, old)).isEqualTo(500);
        }

        @Test
        void a_merge_that_would_overflow_the_stock_limit_is_rejected_and_changes_nothing() {
            int id = givenDuck("Yellow", "Small", "1.00", 1);
            jdbc.update("UPDATE duck SET quantity = 2147483000 WHERE id = ?", id);

            Response response = addDuck("Yellow", "Small", "1.00", 1000);

            assertProblem(response, 422, "QUANTITY_LIMIT");
            assertThat(jdbc.queryForObject("SELECT quantity FROM duck WHERE id = ?", Integer.class, id)).isEqualTo(2147483000);
        }

        @Test
        void the_largest_allowed_values_are_accepted() {
            Response response = addDuck("Black", "XSmall", "99999999.99", 1_000_000);
            assertThat(response.status()).isEqualTo(201);
            assertThat(response.body().get("unitPrice").asString()).isEqualTo("99999999.99");
        }

        @Test
        void the_smallest_allowed_values_are_accepted() {
            assertThat(addDuck("Black", "XSmall", "0.01", 1).status()).isEqualTo(201);
        }
    }

    @Nested
    @DisplayName("Add duck: validation")
    class AddValidation {

        @ParameterizedTest(name = "{0}")
        @CsvSource(delimiter = '|', value = {
                "missing color      | {\"size\":\"Large\",\"unitPrice\":1,\"quantity\":1}                         | color",
                "missing size       | {\"color\":\"Red\",\"unitPrice\":1,\"quantity\":1}                          | size",
                "missing price      | {\"color\":\"Red\",\"size\":\"Large\",\"quantity\":1}                       | unitPrice",
                "missing quantity   | {\"color\":\"Red\",\"size\":\"Large\",\"unitPrice\":1}                      | quantity",
                "null color         | {\"color\":null,\"size\":\"Large\",\"unitPrice\":1,\"quantity\":1}          | color",
                "unknown color      | {\"color\":\"Blue\",\"size\":\"Large\",\"unitPrice\":1,\"quantity\":1}      | color",
                "unknown size       | {\"color\":\"Red\",\"size\":\"XXL\",\"unitPrice\":1,\"quantity\":1}         | size",
                "empty color        | {\"color\":\"\",\"size\":\"Large\",\"unitPrice\":1,\"quantity\":1}          | color",
                "zero price         | {\"color\":\"Red\",\"size\":\"Large\",\"unitPrice\":0,\"quantity\":1}       | unitPrice",
                "negative price     | {\"color\":\"Red\",\"size\":\"Large\",\"unitPrice\":-1,\"quantity\":1}      | unitPrice",
                "3 decimals         | {\"color\":\"Red\",\"size\":\"Large\",\"unitPrice\":10.005,\"quantity\":1}  | unitPrice",
                "price too large    | {\"color\":\"Red\",\"size\":\"Large\",\"unitPrice\":100000000,\"quantity\":1} | unitPrice",
                "zero quantity      | {\"color\":\"Red\",\"size\":\"Large\",\"unitPrice\":1,\"quantity\":0}       | quantity",
                "negative quantity  | {\"color\":\"Red\",\"size\":\"Large\",\"unitPrice\":1,\"quantity\":-5}      | quantity",
                "quantity too large | {\"color\":\"Red\",\"size\":\"Large\",\"unitPrice\":1,\"quantity\":1000001} | quantity",
                "decimal quantity   | {\"color\":\"Red\",\"size\":\"Large\",\"unitPrice\":1,\"quantity\":1.5}     | quantity",
                "10.0 quantity      | {\"color\":\"Red\",\"size\":\"Large\",\"unitPrice\":1,\"quantity\":10.0}    | quantity",
                "string quantity    | {\"color\":\"Red\",\"size\":\"Large\",\"unitPrice\":1,\"quantity\":\"10\"}  | quantity",
                "boolean quantity   | {\"color\":\"Red\",\"size\":\"Large\",\"unitPrice\":1,\"quantity\":true}    | quantity",
                "huge quantity      | {\"color\":\"Red\",\"size\":\"Large\",\"unitPrice\":1,\"quantity\":99999999999} | quantity",
                "string price       | {\"color\":\"Red\",\"size\":\"Large\",\"unitPrice\":\"10\",\"quantity\":1}  | unitPrice",
                "number as color    | {\"color\":5,\"size\":\"Large\",\"unitPrice\":1,\"quantity\":1}             | color",
                "object as color    | {\"color\":{},\"size\":\"Large\",\"unitPrice\":1,\"quantity\":1}            | color",
                "unknown field      | {\"color\":\"Red\",\"size\":\"Large\",\"unitPrice\":1,\"quantity\":1,\"x\":1} | x"
        })
        void rejects_invalid_input_with_a_field_error(String name, String body, String field) {
            Response response = addDuck(body);

            assertProblem(response, 400, "VALIDATION_FAILED");
            assertThat(response.body().get("errors")).extracting(error -> error.get("field").asString()).contains(field);
            assertThat(activeRows()).isZero();
        }

        @Test
        void reports_every_invalid_field_at_once() {
            Response response = addDuck("{\"color\":\"Blue\",\"size\":\"XXL\",\"unitPrice\":0,\"quantity\":0}");

            assertProblem(response, 400, "VALIDATION_FAILED");
            assertThat(response.body().get("errors")).extracting(error -> error.get("field").asString())
                    .containsExactlyInAnyOrder("color", "size", "unitPrice", "quantity");
            assertThat(response.raw().body()).contains("Red, Green, Yellow, Black");
        }

        @ParameterizedTest(name = "body: {0}")
        @ValueSource(strings = {"{", "not json", "[]", "null", "{\"color\":\"Red\"} {}", "\"text\""})
        void rejects_malformed_json(String body) {
            Response response = addDuck(body);
            assertThat(response.status()).as(response.raw().body()).isEqualTo(400);
            assertThat(response.code()).isIn("MALFORMED_REQUEST", "VALIDATION_FAILED");
            assertThat(activeRows()).isZero();
        }

        @Test
        void rejects_an_empty_body() {
            Response response = send("POST", "/api/v1/ducks", "", "Idempotency-Key", UUID.randomUUID().toString());
            assertProblem(response, 400, "MALFORMED_REQUEST");
        }

        @Test
        void rejects_a_non_json_content_type() {
            Response response = send("POST", "/api/v1/ducks", duckJson("Red", "Large", "1", 1),
                    "Content-Type", "text/plain", "Idempotency-Key", UUID.randomUUID().toString());
            assertProblem(response, 415, "UNSUPPORTED_MEDIA_TYPE");
        }

        @Test
        void rejects_duplicate_keys_instead_of_guessing_which_one_counts() {
            Response response = addDuck("{\"color\":\"Red\",\"color\":\"Green\",\"size\":\"Large\",\"unitPrice\":1,\"quantity\":1}");
            assertThat(response.status()).isEqualTo(400);
            assertThat(activeRows()).isZero();
        }

        @Test
        void rejects_a_chunked_body_over_16_kb_with_413() {
            String padding = "x".repeat(40_000);
            String body = "{\"color\":\"" + padding + "\",\"size\":\"Large\",\"unitPrice\":1,\"quantity\":1}";
            Response response = sendStreamed("/api/v1/ducks", body, "Idempotency-Key", UUID.randomUUID().toString());
            assertProblem(response, 413, "PAYLOAD_TOO_LARGE");
        }

        @Test
        void rejects_a_body_over_16_kb_with_413() {
            String padding = "x".repeat(20_000);
            Response response = addDuck("{\"color\":\"" + padding + "\",\"size\":\"Large\",\"unitPrice\":1,\"quantity\":1}");
            assertProblem(response, 413, "PAYLOAD_TOO_LARGE");
        }
    }

    @Nested
    @DisplayName("Add duck: Idempotency-Key")
    class Idempotency {

        @Test
        void is_required() {
            Response response = send("POST", "/api/v1/ducks", duckJson("Red", "Large", "1", 1));
            assertProblem(response, 400, "IDEMPOTENCY_KEY_REQUIRED");
            assertThat(activeRows()).isZero();
        }

        @ParameterizedTest(name = "key ''{0}''")
        @ValueSource(strings = {"abc", "12345", "3f2a9c1e5b7d4e8a9c217d4e5f6a8b90", "1-1-1-1-1", "3f2a9c1e-5b7d-4e8a-9c21-7d4e5f6a8b9g"})
        void must_be_a_uuid(String key) {
            Response response = send("POST", "/api/v1/ducks", duckJson("Red", "Large", "1", 1), "Idempotency-Key", key);
            assertProblem(response, 400, "IDEMPOTENCY_KEY_REQUIRED");
        }

        @Test
        void a_retry_with_the_same_key_returns_the_first_response_and_adds_nothing() {
            String key = UUID.randomUUID().toString();
            String body = duckJson("Red", "Large", "10.00", 100);

            Response first = send("POST", "/api/v1/ducks", body, "Idempotency-Key", key);
            Response retry = send("POST", "/api/v1/ducks", body, "Idempotency-Key", key);

            assertThat(first.status()).isEqualTo(201);
            assertThat(retry.status()).isEqualTo(201);
            assertThat(retry.header("Idempotent-Replayed")).isEqualTo("true");
            assertThat(retry.body()).isEqualTo(first.body());
            assertThat(jdbc.queryForObject("SELECT quantity FROM duck", Integer.class)).isEqualTo(100);
        }

        @Test
        void an_uppercase_key_is_the_same_key() {
            String key = UUID.randomUUID().toString();
            String body = duckJson("Red", "Large", "10.00", 100);
            send("POST", "/api/v1/ducks", body, "Idempotency-Key", key);
            Response retry = send("POST", "/api/v1/ducks", body, "Idempotency-Key", key.toUpperCase());

            assertThat(retry.header("Idempotent-Replayed")).isEqualTo("true");
            assertThat(jdbc.queryForObject("SELECT quantity FROM duck", Integer.class)).isEqualTo(100);
        }

        @Test
        void the_same_key_with_a_different_body_is_rejected() {
            String key = UUID.randomUUID().toString();
            send("POST", "/api/v1/ducks", duckJson("Red", "Large", "10.00", 100), "Idempotency-Key", key);

            Response reused = send("POST", "/api/v1/ducks", duckJson("Red", "Large", "10.00", 999), "Idempotency-Key", key);

            assertProblem(reused, 422, "IDEMPOTENCY_KEY_REUSED");
            assertThat(jdbc.queryForObject("SELECT quantity FROM duck", Integer.class)).isEqualTo(100);
        }

        @Test
        void equivalent_bodies_count_as_the_same_request() {
            String key = UUID.randomUUID().toString();
            send("POST", "/api/v1/ducks", duckJson("Red", "Large", "10.5", 1), "Idempotency-Key", key);
            Response retry = send("POST", "/api/v1/ducks", duckJson("red", "LARGE", "10.50", 1), "Idempotency-Key", key);

            assertThat(retry.status()).isEqualTo(201);
            assertThat(retry.header("Idempotent-Replayed")).isEqualTo("true");
        }

        @Test
        void a_failed_add_does_not_use_up_the_key() {
            String key = UUID.randomUUID().toString();
            int id = givenDuck("Yellow", "Small", "1.00", 1);
            jdbc.update("UPDATE duck SET quantity = 2147483000 WHERE id = ?", id);
            Response failed = send("POST", "/api/v1/ducks", duckJson("Yellow", "Small", "1.00", 1000), "Idempotency-Key", key);
            assertProblem(failed, 422, "QUANTITY_LIMIT");

            jdbc.update("UPDATE duck SET quantity = 0 WHERE id = ?", id);
            Response retried = send("POST", "/api/v1/ducks", duckJson("Yellow", "Small", "1.00", 1000), "Idempotency-Key", key);
            assertThat(retried.status()).isEqualTo(200);
            assertThat(retried.header("Idempotent-Replayed")).isNull();
            assertThat(retried.body().get("quantity").asInt()).isEqualTo(1000);
        }

        @Test
        void twenty_concurrent_requests_with_one_key_add_the_ducks_once() throws Exception {
            String key = UUID.randomUUID().toString();
            String body = duckJson("Green", "Medium", "18.50", 7);

            List<Response> responses = concurrently(20, () -> send("POST", "/api/v1/ducks", body, "Idempotency-Key", key));

            assertThat(responses).extracting(Response::status).containsOnly(201);
            assertThat(responses.stream().filter(r -> r.header("Idempotent-Replayed") == null)).hasSize(1);
            assertThat(jdbc.queryForObject("SELECT count(*) FROM duck", Long.class)).isEqualTo(1);
            assertThat(jdbc.queryForObject("SELECT quantity FROM duck", Integer.class)).isEqualTo(7);
        }
    }

    @Nested
    @DisplayName("Concurrency: the merge rule holds under parallel requests")
    class Concurrency {

        @Test
        void fifty_concurrent_adds_of_one_new_lot_end_as_one_row_with_the_sum() throws Exception {
            List<Response> responses = concurrently(50, () -> addDuck("Black", "Small", "7.77", 3));

            assertThat(responses).extracting(Response::status).allMatch(s -> s == 200 || s == 201);
            assertThat(responses.stream().filter(r -> r.status() == 201)).hasSize(1);
            assertThat(activeRows()).isEqualTo(1);
            assertThat(jdbc.queryForObject("SELECT quantity FROM duck", Integer.class)).isEqualTo(150);
            assertThat(jdbc.queryForObject("SELECT version FROM duck", Long.class)).isEqualTo(49);
        }

        @Test
        void concurrent_adds_of_two_prices_end_as_exactly_two_lots() throws Exception {
            List<Response> responses = concurrently(40, () -> {
                String price = Thread.currentThread().threadId() % 2 == 0 ? "1.00" : "2.00";
                return addDuck("Red", "Small", price, 1);
            });

            assertThat(responses).extracting(Response::status).allMatch(s -> s == 200 || s == 201);
            assertThat(jdbc.queryForObject("SELECT sum(quantity) FROM duck", Long.class)).isEqualTo(40);
            assertThat(jdbc.queryForObject("SELECT count(*) FROM duck", Long.class)).isBetween(1L, 2L);
            assertThat(jdbc.queryForObject(
                    "SELECT count(*) FROM (SELECT price FROM duck GROUP BY price HAVING count(*) > 1) d", Long.class)).isZero();
        }

        @Test
        void concurrent_edits_with_the_same_etag_let_exactly_one_win() throws Exception {
            int id = givenDuck("Red", "Large", "10.00", 100);
            String etag = get("/api/v1/ducks/" + id).etag();

            List<Response> responses = concurrently(20, () ->
                    update(id, etag, "{\"unitPrice\":11.00,\"quantity\":" + (int) (Math.random() * 1000) + "}"));

            assertThat(responses.stream().filter(r -> r.status() == 200)).hasSize(1);
            assertThat(responses.stream().filter(r -> r.status() == 412)).hasSize(19);
            assertThat(jdbc.queryForObject("SELECT version FROM duck WHERE id = ?", Long.class, id)).isEqualTo(1);
        }

        @Test
        void an_edit_based_on_a_version_from_before_a_merge_is_rejected() {
            int id = givenDuck("Red", "Large", "10.00", 100);
            String etag = get("/api/v1/ducks/" + id).etag();
            addDuck("Red", "Large", "10.00", 50);

            Response stale = update(id, etag, "{\"unitPrice\":10.00,\"quantity\":100}");

            assertProblem(stale, 412, "STALE_VERSION");
            assertThat(jdbc.queryForObject("SELECT quantity FROM duck WHERE id = ?", Integer.class, id)).isEqualTo(150);
        }
    }

    @Nested
    @DisplayName("List ducks")
    class ListDucks {

        @Test
        void lists_active_ducks_sorted_by_quantity_descending_by_default() {
            givenDuck("Red", "Large", "1.00", 5);
            givenDuck("Red", "Large", "2.00", 50);
            int deleted = givenDuck("Red", "Large", "3.00", 500);
            givenDuck("Red", "Large", "4.00", 20);
            delete(deleted);

            Response response = get("/api/v1/ducks");

            assertThat(response.status()).isEqualTo(200);
            assertThat(response.body().get("items")).extracting(item -> item.get("quantity").asInt()).containsExactly(50, 20, 5);
            assertThat(response.body().get("totalItems").asLong()).isEqualTo(3);
            assertThat(response.body().get("sort").asString()).isEqualTo("quantity,desc");
            assertThat(response.body().get("items").get(0).has("version")).isTrue();
        }

        @Test
        void sorts_ascending_and_breaks_ties_by_id() {
            int a = givenDuck("Red", "Large", "1.00", 10);
            int b = givenDuck("Red", "Large", "2.00", 10);
            int c = givenDuck("Red", "Large", "3.00", 5);

            Response asc = get("/api/v1/ducks?sort=quantity,asc");
            assertThat(asc.body().get("items")).extracting(item -> item.get("id").asInt()).containsExactly(c, a, b);

            Response desc = get("/api/v1/ducks?sort=quantity,desc");
            assertThat(desc.body().get("items")).extracting(item -> item.get("id").asInt()).containsExactly(a, b, c);
        }

        @Test
        void pages_through_results() {
            for (int i = 1; i <= 5; i++) {
                givenDuck("Green", "Small", i + ".00", i);
            }

            Response page0 = get("/api/v1/ducks?size=2&page=0");
            Response page2 = get("/api/v1/ducks?size=2&page=2");
            Response beyond = get("/api/v1/ducks?size=2&page=9");

            assertThat(page0.body().get("items")).extracting(item -> item.get("quantity").asInt()).containsExactly(5, 4);
            assertThat(page0.body().get("totalPages").asLong()).isEqualTo(3);
            assertThat(page2.body().get("items")).extracting(item -> item.get("quantity").asInt()).containsExactly(1);
            assertThat(beyond.body().get("items")).isEmpty();
        }

        @Test
        void an_empty_warehouse_is_an_empty_page() {
            Response response = get("/api/v1/ducks");
            assertThat(response.body().get("items")).isEmpty();
            assertThat(response.body().get("totalItems").asLong()).isZero();
            assertThat(response.body().get("totalPages").asLong()).isZero();
        }

        @ParameterizedTest(name = "{0}")
        @ValueSource(strings = {"sort=price", "sort=quantity,up", "page=-1", "page=x", "size=0", "size=101", "size=1.5", "page=99999999999"})
        void rejects_invalid_parameters(String query) {
            assertProblem(get("/api/v1/ducks?" + query), 400, "INVALID_PARAMETER");
        }
    }

    @Nested
    @DisplayName("Get one duck")
    class GetDuck {

        @Test
        void returns_the_duck_with_its_etag() {
            int id = givenDuck("Yellow", "Medium", "15.00", 1200);
            Response response = get("/api/v1/ducks/" + id);

            assertThat(response.status()).isEqualTo(200);
            assertThat(response.etag()).isEqualTo("\"0\"");
            assertThat(response.body().get("quantity").asInt()).isEqualTo(1200);
            assertThat(response.body().has("merged")).isFalse();
        }

        @Test
        void a_deleted_or_missing_duck_is_404() {
            int id = givenDuck("Yellow", "Medium", "15.00", 1);
            delete(id);
            assertProblem(get("/api/v1/ducks/" + id), 404, "DUCK_NOT_FOUND");
            assertProblem(get("/api/v1/ducks/999999"), 404, "DUCK_NOT_FOUND");
        }

        @ParameterizedTest(name = "id {0}")
        @ValueSource(strings = {"abc", "1.5", "99999999999"})
        void a_non_numeric_id_is_400(String id) {
            assertProblem(get("/api/v1/ducks/" + id), 400, "INVALID_PARAMETER");
        }
    }

    @Nested
    @DisplayName("Edit duck")
    class Edit {

        @Test
        void changes_price_and_quantity_and_returns_a_new_etag() {
            int id = givenDuck("Red", "Large", "10.00", 100);

            Response response = update(id, "\"0\"", "{\"unitPrice\":12.5,\"quantity\":0}");

            assertThat(response.status()).isEqualTo(200);
            assertThat(response.etag()).isEqualTo("\"1\"");
            assertThat(response.body().get("unitPrice").asString()).isEqualTo("12.50");
            assertThat(response.body().get("quantity").asInt()).isZero();
            assertThat(response.body().get("color").asString()).isEqualTo("Red");
        }

        @Test
        void keeping_the_same_price_is_allowed() {
            int id = givenDuck("Red", "Large", "10.00", 100);
            assertThat(update(id, "\"0\"", "{\"unitPrice\":10.00,\"quantity\":7}").status()).isEqualTo(200);
        }

        @Test
        void wildcard_if_match_edits_any_current_version() {
            int id = givenDuck("Red", "Large", "10.00", 100);
            addDuck("Red", "Large", "10.00", 1);
            assertThat(update(id, "*", "{\"unitPrice\":10.00,\"quantity\":7}").status()).isEqualTo(200);
        }

        @Test
        void without_if_match_is_428() {
            int id = givenDuck("Red", "Large", "10.00", 100);
            assertProblem(update(id, null, "{\"unitPrice\":11,\"quantity\":1}"), 428, "PRECONDITION_REQUIRED");
        }

        @ParameterizedTest(name = "If-Match: {0}")
        @ValueSource(strings = {"0", "abc", "\"a\"", "\"0\", \"1\"", "\"-1\""})
        void a_malformed_if_match_is_400(String ifMatch) {
            int id = givenDuck("Red", "Large", "10.00", 100);
            assertProblem(update(id, ifMatch, "{\"unitPrice\":11,\"quantity\":1}"), 400, "INVALID_PRECONDITION");
        }

        @Test
        void a_stale_or_weak_etag_is_412_and_changes_nothing() {
            int id = givenDuck("Red", "Large", "10.00", 100);
            update(id, "\"0\"", "{\"unitPrice\":11,\"quantity\":1}");

            assertProblem(update(id, "\"0\"", "{\"unitPrice\":99,\"quantity\":99}"), 412, "STALE_VERSION");
            assertProblem(update(id, "W/\"1\"", "{\"unitPrice\":99,\"quantity\":99}"), 412, "STALE_VERSION");
            assertThat(get("/api/v1/ducks/" + id).body().get("quantity").asInt()).isEqualTo(1);
        }

        @Test
        void color_and_size_are_read_only() {
            int id = givenDuck("Red", "Large", "10.00", 100);

            Response response = update(id, "\"0\"", "{\"unitPrice\":11,\"quantity\":1,\"color\":\"Green\"}");

            assertProblem(response, 400, "VALIDATION_FAILED");
            assertThat(response.raw().body()).contains("read-only");
            assertThat(get("/api/v1/ducks/" + id).body().get("color").asString()).isEqualTo("Red");
        }

        @Test
        void a_price_held_by_another_active_lot_is_409() {
            givenDuck("Red", "Large", "12.00", 1);
            int id = givenDuck("Red", "Large", "10.00", 100);

            assertProblem(update(id, "\"0\"", "{\"unitPrice\":12,\"quantity\":1}"), 409, "DUPLICATE_LOT");
            assertThat(get("/api/v1/ducks/" + id).body().get("unitPrice").asString()).isEqualTo("10.00");
        }

        @Test
        void a_price_held_only_by_a_deleted_lot_is_allowed() {
            int old = givenDuck("Red", "Large", "12.00", 1);
            delete(old);
            int id = givenDuck("Red", "Large", "10.00", 100);
            assertThat(update(id, "\"0\"", "{\"unitPrice\":12,\"quantity\":1}").status()).isEqualTo(200);
        }

        @Test
        void editing_a_deleted_or_missing_duck_is_404() {
            int id = givenDuck("Red", "Large", "10.00", 100);
            delete(id);
            assertProblem(update(id, "\"1\"", "{\"unitPrice\":11,\"quantity\":1}"), 404, "DUCK_NOT_FOUND");
            assertProblem(update(424242, "\"0\"", "{\"unitPrice\":11,\"quantity\":1}"), 404, "DUCK_NOT_FOUND");
        }

        @ParameterizedTest(name = "{0}")
        @CsvSource(delimiter = '|', value = {
                "negative quantity | {\"unitPrice\":11,\"quantity\":-1}",
                "zero price        | {\"unitPrice\":0,\"quantity\":1}",
                "3 decimals        | {\"unitPrice\":1.001,\"quantity\":1}",
                "missing price     | {\"quantity\":1}",
                "missing quantity  | {\"unitPrice\":11}",
                "string quantity   | {\"unitPrice\":11,\"quantity\":\"1\"}"
        })
        void rejects_invalid_values(String name, String body) {
            int id = givenDuck("Red", "Large", "10.00", 100);
            assertProblem(update(id, "\"0\"", body), 400, "VALIDATION_FAILED");
            assertThat(get("/api/v1/ducks/" + id).body().get("version").asLong()).isZero();
        }
    }

    @Nested
    @DisplayName("Delete duck")
    class Delete {

        @Test
        void is_logical_and_repeatable() {
            int id = givenDuck("Red", "Large", "10.00", 100);

            assertThat(delete(id).status()).isEqualTo(204);
            assertThat(delete(id).status()).isEqualTo(204);

            assertThat(jdbc.queryForObject("SELECT deleted FROM duck WHERE id = ?", Boolean.class, id)).isTrue();
            assertThat(jdbc.queryForObject("SELECT deleted_at IS NOT NULL FROM duck WHERE id = ?", Boolean.class, id)).isTrue();
            assertThat(get("/api/v1/ducks").body().get("items")).isEmpty();
        }

        @Test
        void an_id_that_never_existed_is_404() {
            assertProblem(delete(31337), 404, "DUCK_NOT_FOUND");
        }
    }

    @Nested
    @DisplayName("HTTP edge cases")
    class Http {

        @Test
        void unknown_paths_are_404_problems() {
            assertProblem(get("/api/v1/nothing-here"), 404, "NOT_FOUND");
        }

        @Test
        void unsupported_methods_are_405_with_allow_header() {
            Response response = send("PATCH", "/api/v1/ducks/1", "{}");
            assertProblem(response, 405, "METHOD_NOT_ALLOWED");
            assertThat(response.header("Allow")).isNotBlank();
        }

        @Test
        void a_safe_request_id_is_echoed_and_used_as_trace_id() {
            Response response = get("/api/v1/ducks/999", "X-Request-Id", "my-trace-123");
            assertThat(response.header("X-Request-Id")).isEqualTo("my-trace-123");
            assertThat(response.body().get("traceId").asString()).isEqualTo("my-trace-123");
        }

        @Test
        void an_unsafe_request_id_is_replaced() {
            Response response = get("/api/v1/ducks/999", "X-Request-Id", "<script>");
            assertThat(response.header("X-Request-Id")).isNotEqualTo("<script>").matches("[a-f0-9]{16}");
        }

        @Test
        void health_is_up() {
            Response response = get("/actuator/health/readiness");
            assertThat(response.status()).isEqualTo(200);
            assertThat(response.body().get("status").asString()).isEqualTo("UP");
        }
    }
}
