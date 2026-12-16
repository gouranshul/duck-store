package com.dh.duckstore.warehouse.application;

import com.dh.duckstore.warehouse.domain.Duck;

/**
 * @param merged   true when the ducks were added to an existing lot, false when a new lot was created
 * @param replayed true when this is the stored result of an earlier request with the same Idempotency-Key
 */
public record AddDuckResult(Duck duck, boolean merged, boolean replayed) {
}
