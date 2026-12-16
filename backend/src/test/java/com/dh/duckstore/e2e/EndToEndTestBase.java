package com.dh.duckstore.e2e;

import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.postgresql.PostgreSQLContainer;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.cfg.JsonNodeFeature;
import tools.jackson.databind.json.JsonMapper;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Starts the whole application on a random port against a real PostgreSQL 16 and calls it over HTTP.
 * By default PostgreSQL runs in Docker (Testcontainers). To use an existing database instead,
 * set DUCKSTORE_IT_DB_URL (plus DUCKSTORE_IT_DB_USER and DUCKSTORE_IT_DB_PASSWORD).
 * One database is shared by all test classes and emptied before every test.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
abstract class EndToEndTestBase {

    private static final String EXTERNAL_URL = System.getenv("DUCKSTORE_IT_DB_URL");
    private static final PostgreSQLContainer POSTGRES = EXTERNAL_URL == null ? startPostgres() : null;

    /** Reads decimals exactly, so "12.50" stays 12.50 and not the double 12.5. */
    protected static final ObjectMapper JSON = JsonMapper.builder()
            .enable(JsonNodeFeature.USE_BIG_DECIMAL_FOR_FLOATS)
            .disable(JsonNodeFeature.STRIP_TRAILING_BIGDECIMAL_ZEROES)
            .build();

    private static final HttpClient HTTP = HttpClient.newBuilder()
            .version(HttpClient.Version.HTTP_1_1)
            .connectTimeout(Duration.ofSeconds(5))
            .build();

    @LocalServerPort
    int port;

    @Autowired
    protected JdbcTemplate jdbc;

    @SuppressWarnings("resource")
    private static PostgreSQLContainer startPostgres() {
        PostgreSQLContainer container = new PostgreSQLContainer("postgres:16-alpine")
                .withDatabaseName("duckstore")
                .withUsername("duckstore")
                .withPassword("duckstore")
                .withCommand("postgres", "-c", "max_connections=200");
        container.start();
        return container;
    }

    @DynamicPropertySource
    static void database(DynamicPropertyRegistry registry) {
        if (POSTGRES != null) {
            registry.add("spring.datasource.url", POSTGRES::getJdbcUrl);
            registry.add("spring.datasource.username", POSTGRES::getUsername);
            registry.add("spring.datasource.password", POSTGRES::getPassword);
        } else {
            registry.add("spring.datasource.url", () -> EXTERNAL_URL);
            registry.add("spring.datasource.username", () -> envOr("DUCKSTORE_IT_DB_USER", "duckstore"));
            registry.add("spring.datasource.password", () -> envOr("DUCKSTORE_IT_DB_PASSWORD", "duckstore"));
        }
        registry.add("spring.datasource.hikari.maximum-pool-size", () -> "30");
    }

    private static String envOr(String name, String fallback) {
        String value = System.getenv(name);
        return value == null ? fallback : value;
    }

    @BeforeEach
    void emptyDatabase() {
        jdbc.execute("TRUNCATE duck, idempotency_key RESTART IDENTITY");
    }

    // ---------------------------------------------------------------- HTTP helpers

    protected record Response(int status, HttpResponse<String> raw, JsonNode body) {

        String header(String name) {
            return raw.headers().firstValue(name).orElse(null);
        }

        String code() {
            return body.path("code").asString(null);
        }

        String etag() {
            return header("ETag");
        }
    }

    protected Response send(String method, String path, String body, String... headers) {
        HttpRequest.Builder builder = HttpRequest.newBuilder(URI.create("http://localhost:" + port + path))
                .timeout(Duration.ofSeconds(30));
        boolean hasContentType = false;
        for (int i = 0; i < headers.length; i += 2) {
            builder.header(headers[i], headers[i + 1]);
            hasContentType |= headers[i].equalsIgnoreCase("Content-Type");
        }
        if (body != null && !hasContentType) {
            builder.header("Content-Type", "application/json");
        }
        builder.method(method, body == null
                ? HttpRequest.BodyPublishers.noBody()
                : HttpRequest.BodyPublishers.ofString(body));
        try {
            HttpResponse<String> response = HTTP.send(builder.build(), HttpResponse.BodyHandlers.ofString());
            JsonNode json = response.body() == null || response.body().isBlank()
                    ? JSON.missingNode()
                    : JSON.readTree(response.body());
            return new Response(response.statusCode(), response, json);
        } catch (IOException e) {
            throw new IllegalStateException(e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException(e);
        }
    }

    /** POSTs a body without Content-Length (chunked transfer encoding). */
    protected Response sendStreamed(String path, String body, String... headers) {
        HttpRequest.Builder builder = HttpRequest.newBuilder(URI.create("http://localhost:" + port + path))
                .timeout(Duration.ofSeconds(30))
                .header("Content-Type", "application/json");
        for (int i = 0; i < headers.length; i += 2) {
            builder.header(headers[i], headers[i + 1]);
        }
        byte[] bytes = body.getBytes(java.nio.charset.StandardCharsets.UTF_8);
        builder.POST(HttpRequest.BodyPublishers.ofInputStream(() -> new java.io.ByteArrayInputStream(bytes)));
        try {
            HttpResponse<String> response = HTTP.send(builder.build(), HttpResponse.BodyHandlers.ofString());
            JsonNode json = response.body() == null || response.body().isBlank()
                    ? JSON.missingNode()
                    : JSON.readTree(response.body());
            return new Response(response.statusCode(), response, json);
        } catch (IOException e) {
            throw new IllegalStateException(e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException(e);
        }
    }

    protected Response get(String path, String... headers) {
        return send("GET", path, null, headers);
    }

    protected Response addDuck(String json) {
        return send("POST", "/api/v1/ducks", json, "Idempotency-Key", UUID.randomUUID().toString());
    }

    protected Response addDuck(String color, String size, String unitPrice, int quantity) {
        return addDuck(duckJson(color, size, unitPrice, quantity));
    }

    /** Adds a duck and returns its id, failing the test if it was not accepted. */
    protected int givenDuck(String color, String size, String unitPrice, int quantity) {
        Response response = addDuck(color, size, unitPrice, quantity);
        assertThat(response.status()).as(response.raw().body()).isIn(200, 201);
        return response.body().get("id").asInt();
    }

    protected Response update(int id, String ifMatch, String json) {
        return ifMatch == null
                ? send("PUT", "/api/v1/ducks/" + id, json)
                : send("PUT", "/api/v1/ducks/" + id, json, "If-Match", ifMatch);
    }

    protected Response delete(int id) {
        return send("DELETE", "/api/v1/ducks/" + id, null);
    }

    protected Response quote(String json) {
        return send("POST", "/api/v1/store/quotes", json);
    }

    protected static String duckJson(String color, String size, String unitPrice, int quantity) {
        return """
                {"color":"%s","size":"%s","unitPrice":%s,"quantity":%d}""".formatted(color, size, unitPrice, quantity);
    }

    protected static String quoteJson(String color, String size, int quantity, String country, String mode) {
        return """
                {"color":"%s","size":"%s","quantity":%d,"country":"%s","shippingMode":"%s"}"""
                .formatted(color, size, quantity, country, mode);
    }

    /** Asserts a Problem Details error with the given status and code. */
    protected static void assertProblem(Response response, int status, String code) {
        assertThat(response.status()).as(response.raw().body()).isEqualTo(status);
        assertThat(response.header("Content-Type")).startsWith("application/problem+json");
        assertThat(response.code()).isEqualTo(code);
        assertThat(response.body().path("status").asInt()).isEqualTo(status);
        assertThat(response.body().path("traceId").asString()).isNotBlank();
        assertThat(response.raw().body()).doesNotContain("Exception", "at com.", "SQL", "org.postgresql");
    }
}
