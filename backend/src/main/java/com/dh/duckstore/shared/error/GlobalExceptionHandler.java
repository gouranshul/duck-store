package com.dh.duckstore.shared.error;

import com.dh.duckstore.shared.web.BodySizeLimitFilter;
import com.dh.duckstore.shared.web.RequestIdFilter;
import jakarta.servlet.http.HttpServletRequest;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.dao.QueryTimeoutException;
import org.springframework.dao.TransientDataAccessException;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.jdbc.CannotGetJdbcConnectionException;
import org.springframework.transaction.CannotCreateTransactionException;
import org.springframework.validation.FieldError;
import org.springframework.web.HttpMediaTypeNotAcceptableException;
import org.springframework.web.HttpMediaTypeNotSupportedException;
import org.springframework.web.HttpRequestMethodNotSupportedException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.MissingRequestHeaderException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.servlet.resource.NoResourceFoundException;
import tools.jackson.core.JacksonException;
import tools.jackson.core.exc.InputCoercionException;
import tools.jackson.databind.DatabindException;
import tools.jackson.databind.exc.InvalidFormatException;
import tools.jackson.databind.exc.MismatchedInputException;
import tools.jackson.databind.exc.UnrecognizedPropertyException;

import java.net.URI;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.stream.Collectors;

/**
 * Turns every failure into RFC 9457 (formerly 7807) Problem Details with a stable {@code code}.
 * No stack trace, SQL or class name ever reaches a client; unexpected errors are logged with the
 * request's traceId so they can be found.
 */
@RestControllerAdvice
public class GlobalExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);
    private static final MediaType PROBLEM_JSON = MediaType.APPLICATION_PROBLEM_JSON;

    @ExceptionHandler(DomainException.class)
    ResponseEntity<ProblemDetail> domain(DomainException e, HttpServletRequest request) {
        return problem(e.code(), e.getMessage(), e.errors(), request);
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    ResponseEntity<ProblemDetail> invalidBody(MethodArgumentNotValidException e, HttpServletRequest request) {
        List<FieldErrorItem> errors = e.getBindingResult().getFieldErrors().stream()
                .map(error -> new FieldErrorItem(error.getField(), message(error)))
                .sorted(Comparator.comparing(FieldErrorItem::field).thenComparing(FieldErrorItem::message))
                .toList();
        String detail = errors.size() == 1 ? "1 field is invalid" : errors.size() + " fields are invalid";
        return problem(ErrorCode.VALIDATION_FAILED, detail, errors, request);
    }

    @ExceptionHandler(HttpMessageNotReadableException.class)
    ResponseEntity<ProblemDetail> unreadable(HttpMessageNotReadableException e, HttpServletRequest request) {
        Throwable cause = e.getCause();
        for (Throwable t = cause; t != null; t = t.getCause()) {
            // Jackson wraps the stream's IOException, so look through the whole cause chain.
            if (t instanceof BodySizeLimitFilter.BodyTooLargeException tooLarge) {
                return tooLarge(tooLarge, request);
            }
        }
        if (cause instanceof UnrecognizedPropertyException unknown) {
            String field = unknown.getPropertyName();
            return problem(ErrorCode.VALIDATION_FAILED, "Unknown field '" + field + "'",
                    List.of(new FieldErrorItem(field, "is not a field of this request"
                            + (field.equals("color") || field.equals("size") ? " (color and size are read-only)" : ""))),
                    request);
        }
        if (cause instanceof MismatchedInputException mismatch && !mismatch.getPath().isEmpty()) {
            String field = path(mismatch);
            String expected = mismatch.getTargetType() == null ? "a different type" : describe(mismatch.getTargetType());
            String message = cause instanceof InvalidFormatException invalid
                    ? "'" + invalid.getValue() + "' is not " + expected
                    : "must be " + expected;
            return problem(ErrorCode.VALIDATION_FAILED, "Field '" + field + "' has the wrong type",
                    List.of(new FieldErrorItem(field, message)), request);
        }
        if (cause instanceof InputCoercionException coercion) {
            // A number too large for its type, e.g. a quantity of 99999999999. Jackson 3 does not attach
            // the property path here, so take the field name from the parser's position.
            String field = !coercion.getPath().isEmpty() ? path(coercion) : currentField(coercion);
            String expected = coercion.getTargetType() == null ? "a smaller number" : describe(coercion.getTargetType());
            return problem(ErrorCode.VALIDATION_FAILED, "Field '" + field + "' is out of range",
                    List.of(new FieldErrorItem(field, "is out of range for " + expected)), request);
        }
        if (cause instanceof DatabindException mapping && !mapping.getPath().isEmpty()) {
            String field = path(mapping);
            return problem(ErrorCode.VALIDATION_FAILED, "Field '" + field + "' is invalid",
                    List.of(new FieldErrorItem(field, "has an invalid value")), request);
        }
        if (cause instanceof JacksonException) {
            return problem(ErrorCode.MALFORMED_REQUEST, "The request body is not valid JSON", List.of(), request);
        }
        return problem(ErrorCode.MALFORMED_REQUEST, "The request body is missing or unreadable", List.of(), request);
    }

    @ExceptionHandler(BodySizeLimitFilter.BodyTooLargeException.class)
    ResponseEntity<ProblemDetail> tooLarge(BodySizeLimitFilter.BodyTooLargeException e, HttpServletRequest request) {
        return problem(ErrorCode.PAYLOAD_TOO_LARGE, e.getMessage(), List.of(), request);
    }

    @ExceptionHandler(MethodArgumentTypeMismatchException.class)
    ResponseEntity<ProblemDetail> typeMismatch(MethodArgumentTypeMismatchException e, HttpServletRequest request) {
        return problem(ErrorCode.INVALID_PARAMETER, "'" + e.getName() + "' must be a whole number", List.of(), request);
    }

    @ExceptionHandler(MissingServletRequestParameterException.class)
    ResponseEntity<ProblemDetail> missingParameter(MissingServletRequestParameterException e, HttpServletRequest request) {
        return problem(ErrorCode.INVALID_PARAMETER, "Parameter '" + e.getParameterName() + "' is required", List.of(), request);
    }

    @ExceptionHandler(MissingRequestHeaderException.class)
    ResponseEntity<ProblemDetail> missingHeader(MissingRequestHeaderException e, HttpServletRequest request) {
        return problem(ErrorCode.INVALID_PARAMETER, "Header '" + e.getHeaderName() + "' is required", List.of(), request);
    }

    @ExceptionHandler(HttpRequestMethodNotSupportedException.class)
    ResponseEntity<ProblemDetail> methodNotAllowed(HttpRequestMethodNotSupportedException e, HttpServletRequest request) {
        ResponseEntity<ProblemDetail> response = problem(ErrorCode.METHOD_NOT_ALLOWED,
                "Method " + e.getMethod() + " is not allowed here", List.of(), request);
        return e.getSupportedHttpMethods() == null
                ? response
                : ResponseEntity.status(response.getStatusCode())
                .allow(e.getSupportedHttpMethods().toArray(org.springframework.http.HttpMethod[]::new))
                .contentType(PROBLEM_JSON)
                .body(response.getBody());
    }

    @ExceptionHandler(HttpMediaTypeNotSupportedException.class)
    ResponseEntity<ProblemDetail> unsupportedMediaType(HttpMediaTypeNotSupportedException e, HttpServletRequest request) {
        return problem(ErrorCode.UNSUPPORTED_MEDIA_TYPE, "Send the body as application/json", List.of(), request);
    }

    @ExceptionHandler(HttpMediaTypeNotAcceptableException.class)
    ResponseEntity<ProblemDetail> notAcceptable(HttpMediaTypeNotAcceptableException e, HttpServletRequest request) {
        return problem(ErrorCode.NOT_ACCEPTABLE, "This API only produces application/json", List.of(), request);
    }

    @ExceptionHandler(NoResourceFoundException.class)
    ResponseEntity<ProblemDetail> noResource(NoResourceFoundException e, HttpServletRequest request) {
        return problem(ErrorCode.NOT_FOUND, "No endpoint " + request.getMethod() + " " + request.getRequestURI(),
                List.of(), request);
    }

    @ExceptionHandler({CannotGetJdbcConnectionException.class, CannotCreateTransactionException.class,
            DataAccessResourceFailureException.class, QueryTimeoutException.class, TransientDataAccessException.class})
    ResponseEntity<ProblemDetail> databaseUnavailable(Exception e, HttpServletRequest request) {
        log.error("Database unavailable [traceId={}]", MDC.get(RequestIdFilter.MDC_KEY), e);
        return problem(ErrorCode.SERVICE_UNAVAILABLE, "The database is unavailable; retry shortly", List.of(), request);
    }

    @ExceptionHandler(Exception.class)
    ResponseEntity<ProblemDetail> unexpected(Exception e, HttpServletRequest request) {
        log.error("Unexpected error [traceId={}]", MDC.get(RequestIdFilter.MDC_KEY), e);
        return problem(ErrorCode.INTERNAL_ERROR, "Something went wrong; quote the traceId when reporting it",
                List.of(), request);
    }

    static ResponseEntity<ProblemDetail> problem(ErrorCode code, String detail, List<FieldErrorItem> errors,
                                                 HttpServletRequest request) {
        ProblemDetail body = build(code, detail, errors, request.getRequestURI());
        return ResponseEntity.status(code.status()).contentType(PROBLEM_JSON).body(body);
    }

    /** Also used by servlet filters, which run before Spring MVC. */
    public static ProblemDetail build(ErrorCode code, String detail, List<FieldErrorItem> errors, String path) {
        ProblemDetail body = ProblemDetail.forStatusAndDetail(HttpStatus.valueOf(code.status()), detail);
        body.setType(URI.create("https://duckstore.dev/errors/" + code.name().toLowerCase(Locale.ROOT).replace('_', '-')));
        body.setTitle(code.title());
        body.setInstance(URI.create(path));
        body.setProperty("code", code.name());
        if (!errors.isEmpty()) {
            body.setProperty("errors", errors);
        }
        String traceId = MDC.get(RequestIdFilter.MDC_KEY);
        if (traceId != null) {
            body.setProperty("traceId", traceId);
        }
        return body;
    }

    private static String message(FieldError error) {
        return error.getDefaultMessage() == null ? "is invalid" : error.getDefaultMessage();
    }

    private static String path(JacksonException e) {
        return e.getPath().stream()
                .map(ref -> ref.getPropertyName() != null ? ref.getPropertyName() : "[" + ref.getIndex() + "]")
                .collect(Collectors.joining("."));
    }

    private static String currentField(InputCoercionException e) {
        try {
            String name = e.processor() == null ? null : e.processor().currentName();
            return name == null ? "body" : name;
        } catch (RuntimeException ignored) {
            return "body";
        }
    }

    private static String describe(Class<?> type) {
        if (type == Integer.class || type == int.class || type == Long.class || type == long.class) {
            return "a whole number";
        }
        if (Number.class.isAssignableFrom(type)) {
            return "a number";
        }
        if (type == String.class) {
            return "a string";
        }
        return "a " + type.getSimpleName();
    }
}
