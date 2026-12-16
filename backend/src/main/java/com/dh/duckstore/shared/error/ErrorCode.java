package com.dh.duckstore.shared.error;

/**
 * Stable, machine-readable error codes. Clients and tests depend on these, never on message wording.
 * The HTTP status is a plain int so that domain code stays free of Spring.
 */
public enum ErrorCode {

    VALIDATION_FAILED(400, "Validation failed"),
    MALFORMED_REQUEST(400, "Malformed request"),
    INVALID_PARAMETER(400, "Invalid parameter"),
    IDEMPOTENCY_KEY_REQUIRED(400, "Idempotency key required"),
    INVALID_PRECONDITION(400, "Invalid If-Match header"),
    DUCK_MISMATCH(400, "Duck does not match the order"),
    NOT_FOUND(404, "Not found"),
    DUCK_NOT_FOUND(404, "Duck not found"),
    NO_STOCK(404, "No stock"),
    METHOD_NOT_ALLOWED(405, "Method not allowed"),
    NOT_ACCEPTABLE(406, "Not acceptable"),
    DUPLICATE_LOT(409, "Duplicate lot"),
    INSUFFICIENT_STOCK(409, "Insufficient stock"),
    STALE_VERSION(412, "Duck was changed by someone else"),
    PAYLOAD_TOO_LARGE(413, "Payload too large"),
    UNSUPPORTED_MEDIA_TYPE(415, "Unsupported media type"),
    QUANTITY_LIMIT(422, "Quantity limit exceeded"),
    IDEMPOTENCY_KEY_REUSED(422, "Idempotency key reused with a different request"),
    PRECONDITION_REQUIRED(428, "If-Match header required"),
    INTERNAL_ERROR(500, "Internal error"),
    SERVICE_UNAVAILABLE(503, "Service unavailable");

    private final int status;
    private final String title;

    ErrorCode(int status, String title) {
        this.status = status;
        this.title = title;
    }

    public int status() {
        return status;
    }

    public String title() {
        return title;
    }
}
