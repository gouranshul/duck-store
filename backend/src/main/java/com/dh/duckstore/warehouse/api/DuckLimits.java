package com.dh.duckstore.warehouse.api;

/** Input limits, kept together so the README, validation and tests agree. */
final class DuckLimits {

    /** NUMERIC(10,2) holds at most 99,999,999.99. */
    static final String MAX_UNIT_PRICE = "99999999.99";

    /** Most ducks one add request may bring in; the stored total is capped at Integer.MAX_VALUE. */
    static final long MAX_ADD_QUANTITY = 1_000_000;

    /** Stored quantity is an INTEGER. */
    static final long MAX_STOCK_QUANTITY = Integer.MAX_VALUE;

    private DuckLimits() {
    }
}
