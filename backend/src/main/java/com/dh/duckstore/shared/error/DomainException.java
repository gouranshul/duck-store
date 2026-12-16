package com.dh.duckstore.shared.error;

import java.util.List;
import java.util.Objects;

/** A business-rule failure with a stable {@link ErrorCode}. Mapped to Problem Details at the API edge. */
public class DomainException extends RuntimeException {

    private static final long serialVersionUID = 1L;

    private final ErrorCode code;
    private final transient List<FieldErrorItem> errors;

    public DomainException(ErrorCode code, String detail) {
        this(code, detail, List.of());
    }

    public DomainException(ErrorCode code, String detail, List<FieldErrorItem> errors) {
        super(detail);
        this.code = Objects.requireNonNull(code);
        this.errors = List.copyOf(errors);
    }

    public ErrorCode code() {
        return code;
    }

    public List<FieldErrorItem> errors() {
        return errors;
    }
}
