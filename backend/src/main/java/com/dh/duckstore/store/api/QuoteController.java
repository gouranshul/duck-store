package com.dh.duckstore.store.api;

import com.dh.duckstore.store.application.QuoteService;
import jakarta.validation.Valid;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** The store's single endpoint: an order quote. Reads stock, never changes it. */
@RestController
@RequestMapping(path = "/api/v1/store/quotes", produces = MediaType.APPLICATION_JSON_VALUE)
public class QuoteController {

    private final QuoteService service;

    public QuoteController(QuoteService service) {
        this.service = service;
    }

    @PostMapping(consumes = MediaType.APPLICATION_JSON_VALUE)
    public QuoteResponse quote(@Valid @RequestBody QuoteRequest request) {
        return QuoteResponse.of(service.quote(request.toCommand()));
    }
}
