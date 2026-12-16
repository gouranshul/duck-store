package com.dh.duckstore.warehouse.api;

import com.dh.duckstore.shared.error.DomainException;
import com.dh.duckstore.shared.error.ErrorCode;

import java.util.Locale;
import java.util.UUID;
import java.util.regex.Pattern;

/** Parses the required Idempotency-Key header: a UUID in its canonical 8-4-4-4-12 form. */
final class IdempotencyKeys {

    static final String HEADER = "Idempotency-Key";

    private static final Pattern CANONICAL_UUID =
            Pattern.compile("^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$");

    private IdempotencyKeys() {
    }

    static UUID parse(String header) {
        if (header == null || header.isBlank()) {
            throw new DomainException(ErrorCode.IDEMPOTENCY_KEY_REQUIRED,
                    "Every add needs an Idempotency-Key header with a new UUID, for example "
                            + "Idempotency-Key: 3f2a9c1e-5b7d-4e8a-9c21-7d4e5f6a8b90");
        }
        String value = header.trim().toLowerCase(Locale.ROOT);
        if (!CANONICAL_UUID.matcher(value).matches()) {
            throw new DomainException(ErrorCode.IDEMPOTENCY_KEY_REQUIRED,
                    "Idempotency-Key must be a UUID such as 3f2a9c1e-5b7d-4e8a-9c21-7d4e5f6a8b90");
        }
        return UUID.fromString(value);
    }
}
