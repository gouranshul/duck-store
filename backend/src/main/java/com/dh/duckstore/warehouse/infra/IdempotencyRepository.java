package com.dh.duckstore.warehouse.infra;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import java.time.Duration;
import java.util.Optional;
import java.util.UUID;

/** Storage for Idempotency-Key records. Must be called inside the same transaction as the add. */
@Repository
public class IdempotencyRepository {

    private final JdbcClient jdbc;

    public IdempotencyRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    /** A key seen before: the hash of its first request and, once that finished, its response. */
    public record StoredKey(String requestHash, Integer responseStatus, String responseBody) {
    }

    /**
     * Claims the key for this transaction. Returns false if the key already exists.
     * A concurrent transaction holding the same key makes this call wait until it commits or rolls
     * back, so two requests with one key can never both do the work.
     */
    public boolean claim(UUID key, String requestHash) {
        return jdbc.sql("""
                        INSERT INTO idempotency_key (idem_key, request_hash)
                        VALUES (:key, :hash)
                        ON CONFLICT (idem_key) DO NOTHING
                        """)
                .param("key", key)
                .param("hash", requestHash)
                .update() == 1;
    }

    public Optional<StoredKey> find(UUID key) {
        return jdbc.sql("SELECT request_hash, response_status, response_body FROM idempotency_key WHERE idem_key = :key")
                .param("key", key)
                .query((rs, rowNum) -> new StoredKey(
                        rs.getString("request_hash"),
                        (Integer) rs.getObject("response_status", Integer.class),
                        rs.getString("response_body")))
                .optional();
    }

    public void saveResponse(UUID key, int status, String body) {
        jdbc.sql("UPDATE idempotency_key SET response_status = :status, response_body = :body WHERE idem_key = :key")
                .param("key", key)
                .param("status", status)
                .param("body", body)
                .update();
    }

    public int deleteOlderThan(Duration age) {
        return jdbc.sql("DELETE FROM idempotency_key WHERE created_at < now() - make_interval(secs => :seconds)")
                .param("seconds", (double) age.toSeconds())
                .update();
    }
}
