package com.dh.duckstore.warehouse.application;

import com.dh.duckstore.shared.error.DomainException;
import com.dh.duckstore.shared.error.ErrorCode;
import com.dh.duckstore.warehouse.domain.Duck;
import com.dh.duckstore.warehouse.infra.DuckRepository;
import com.dh.duckstore.warehouse.infra.DuckRepository.UpsertResult;
import com.dh.duckstore.warehouse.infra.IdempotencyRepository;
import com.dh.duckstore.warehouse.infra.IdempotencyRepository.StoredKey;
import io.micrometer.core.instrument.MeterRegistry;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.ObjectMapper;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.UUID;

@Service
public class DuckService {

    private final DuckRepository ducks;
    private final IdempotencyRepository idempotency;
    private final ObjectMapper json;
    private final MeterRegistry metrics;

    public DuckService(DuckRepository ducks, IdempotencyRepository idempotency, ObjectMapper json, MeterRegistry metrics) {
        this.ducks = ducks;
        this.idempotency = idempotency;
        this.json = json;
        this.metrics = metrics;
    }

    /**
     * Adds ducks: merges into the active lot with the same color, size and unit price, or creates one.
     * The idempotency key is claimed in the same transaction, so a retry with the same key returns the
     * first result and changes nothing, and a failed add releases the key for a retry.
     */
    @Transactional
    public AddDuckResult add(AddDuckCommand command, UUID idempotencyKey) {
        String hash = sha256(command.fingerprint());
        if (!idempotency.claim(idempotencyKey, hash)) {
            return replay(idempotencyKey, hash);
        }
        UpsertResult upsert = ducks.mergeOrCreate(command.color(), command.size(), command.unitPrice(), command.quantity())
                .orElseThrow(() -> new DomainException(ErrorCode.QUANTITY_LIMIT,
                        "Adding " + command.quantity() + " units would exceed the maximum stock of "
                                + Integer.MAX_VALUE + " for this lot"));
        AddDuckResult result = new AddDuckResult(upsert.duck(), !upsert.created(), false);
        idempotency.saveResponse(idempotencyKey, upsert.created() ? 201 : 200, toJson(new StoredResult(result.duck(), result.merged())));
        metrics.counter("duckstore.duck.added", "result", result.merged() ? "merged" : "created").increment();
        return result;
    }

    @Transactional(readOnly = true)
    public Duck get(int id) {
        return ducks.findActive(id).orElseThrow(() -> notFound(id));
    }

    @Transactional(readOnly = true)
    public DuckPage list(boolean descending, int page, int size) {
        long offset = (long) page * size;
        return new DuckPage(ducks.listActive(descending, size, offset), page, size, ducks.countActive(), descending);
    }

    /** Edits price and quantity. Color and size are read-only. */
    @Transactional
    public Duck update(int id, VersionCondition condition, BigDecimal unitPrice, int quantity) {
        try {
            return switch (condition) {
                case VersionCondition.Exactly exactly -> ducks.updateIfVersion(id, exactly.version(), unitPrice, quantity)
                        .orElseThrow(() -> ducks.findActive(id).isPresent()
                                ? new DomainException(ErrorCode.STALE_VERSION,
                                "Duck " + id + " is no longer at version " + exactly.version() + "; reload it and retry")
                                : notFound(id));
                case VersionCondition.Any any -> ducks.update(id, unitPrice, quantity).orElseThrow(() -> notFound(id));
            };
        } catch (DuplicateKeyException e) {
            throw new DomainException(ErrorCode.DUPLICATE_LOT,
                    "Another active duck already has this color, size and unit price " + unitPrice.toPlainString());
        }
    }

    /** Logical delete. Deleting an already deleted duck succeeds; an id that never existed is 404. */
    @Transactional
    public void delete(int id) {
        if (!ducks.softDelete(id) && !ducks.existsIncludingDeleted(id)) {
            throw notFound(id);
        }
    }

    private AddDuckResult replay(UUID key, String hash) {
        StoredKey stored = idempotency.find(key)
                .orElseThrow(() -> new IllegalStateException("Idempotency key " + key + " vanished"));
        if (!stored.requestHash().equals(hash)) {
            throw new DomainException(ErrorCode.IDEMPOTENCY_KEY_REUSED,
                    "Idempotency-Key " + key + " was already used for a different request");
        }
        if (stored.responseBody() == null) {
            throw new IllegalStateException("Idempotency key " + key + " has no stored response");
        }
        StoredResult previous = fromJson(stored.responseBody());
        return new AddDuckResult(previous.duck(), previous.merged(), true);
    }

    /** What is kept for a replay: the duck as it was right after the first request, and whether it merged. */
    record StoredResult(Duck duck, boolean merged) {
    }

    private String toJson(StoredResult result) {
        try {
            return json.writeValueAsString(result);
        } catch (JacksonException e) {
            throw new IllegalStateException("Cannot serialise idempotent response", e);
        }
    }

    private StoredResult fromJson(String body) {
        try {
            return json.readValue(body, StoredResult.class);
        } catch (JacksonException e) {
            throw new IllegalStateException("Cannot read stored idempotent response", e);
        }
    }

    private static DomainException notFound(int id) {
        return new DomainException(ErrorCode.DUCK_NOT_FOUND, "Duck " + id + " does not exist");
    }

    private static String sha256(String text) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(text.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
