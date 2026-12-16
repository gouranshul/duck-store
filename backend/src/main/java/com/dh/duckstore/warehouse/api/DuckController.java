package com.dh.duckstore.warehouse.api;

import com.dh.duckstore.shared.error.DomainException;
import com.dh.duckstore.shared.error.ErrorCode;
import com.dh.duckstore.shared.money.Amounts;
import com.dh.duckstore.warehouse.application.AddDuckResult;
import com.dh.duckstore.warehouse.application.DuckService;
import com.dh.duckstore.warehouse.application.VersionCondition;
import com.dh.duckstore.warehouse.domain.Duck;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.net.URI;
import java.util.Locale;

@RestController
@RequestMapping(path = "/api/v1/ducks", produces = MediaType.APPLICATION_JSON_VALUE)
public class DuckController {

    static final int MAX_PAGE_SIZE = 100;
    static final int MAX_PAGE = 1_000_000;

    private final DuckService service;

    public DuckController(DuckService service) {
        this.service = service;
    }

    /** Active ducks only, sorted by quantity (descending by default), then id. */
    @GetMapping
    public DuckPageResponse list(@RequestParam(defaultValue = "quantity,desc") String sort,
                                 @RequestParam(defaultValue = "0") String page,
                                 @RequestParam(defaultValue = "20") String size) {
        boolean descending = parseSort(sort);
        int pageNumber = parseInt("page", page, 0, MAX_PAGE);
        int pageSize = parseInt("size", size, 1, MAX_PAGE_SIZE);
        return DuckPageResponse.of(service.list(descending, pageNumber, pageSize));
    }

    @GetMapping("/{id}")
    public ResponseEntity<DuckResponse> get(@PathVariable int id) {
        Duck duck = service.get(id);
        return ResponseEntity.ok().eTag(ETags.of(duck.version())).body(DuckResponse.of(duck));
    }

    /** 201 when a new lot is created, 200 when the ducks were merged into an existing lot. */
    @PostMapping(consumes = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<DuckResponse> add(@RequestHeader(name = IdempotencyKeys.HEADER, required = false) String key,
                                            @Valid @RequestBody AddDuckRequest request) {
        AddDuckResult result = service.add(request.toCommand(), IdempotencyKeys.parse(key));
        Duck duck = result.duck();
        ResponseEntity.BodyBuilder response = result.merged()
                ? ResponseEntity.ok()
                : ResponseEntity.created(URI.create("/api/v1/ducks/" + duck.id()));
        if (result.replayed()) {
            response.header("Idempotent-Replayed", "true");
        }
        return response.eTag(ETags.of(duck.version())).body(DuckResponse.of(duck, result.merged()));
    }

    /** Edits unit price and quantity. Requires If-Match with the current ETag. */
    @PutMapping(path = "/{id}", consumes = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<DuckResponse> update(@PathVariable int id,
                                               @RequestHeader(name = "If-Match", required = false) String ifMatch,
                                               @Valid @RequestBody UpdateDuckRequest request) {
        VersionCondition condition = ETags.parseIfMatch(ifMatch);
        Duck duck = service.update(id, condition, Amounts.unitPrice(request.unitPrice()), request.quantity());
        return ResponseEntity.ok().eTag(ETags.of(duck.version())).body(DuckResponse.of(duck));
    }

    /** Logical delete. Repeating it is harmless (204 again). */
    @DeleteMapping("/{id}")
    public ResponseEntity<Void> delete(@PathVariable int id) {
        service.delete(id);
        return ResponseEntity.status(HttpStatus.NO_CONTENT).build();
    }

    private static boolean parseSort(String sort) {
        return switch (sort.trim().toLowerCase(Locale.ROOT)) {
            case "quantity,desc" -> true;
            case "quantity", "quantity,asc" -> false;
            default -> throw new DomainException(ErrorCode.INVALID_PARAMETER,
                    "sort must be quantity,desc or quantity,asc");
        };
    }

    private static int parseInt(String name, String value, int min, int max) {
        try {
            int parsed = Integer.parseInt(value.trim());
            if (parsed < min || parsed > max) {
                throw new NumberFormatException();
            }
            return parsed;
        } catch (NumberFormatException e) {
            throw new DomainException(ErrorCode.INVALID_PARAMETER,
                    name + " must be a whole number from " + min + " to " + max);
        }
    }
}
